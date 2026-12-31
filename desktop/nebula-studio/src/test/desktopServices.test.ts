import test from 'node:test'
import assert from 'node:assert/strict'
import { DualLaneTaskQueue } from '../main/services/taskQueue'
import { buildComposeArgs } from '../main/services/ffmpegService'
import {
  buildBlenderRenderArgs,
  parseBlenderProgressLine,
  resolveBlenderExportScript,
} from '../main/services/blenderService'

test('DualLaneTaskQueue enforces GPU concurrency = 1 and propagates remoteJobId', async () => {
  const queue = new DualLaneTaskQueue(1, 2)
  let gpuActive = 0
  let maxGpuActive = 0

  const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

  const p1 = new Promise<void>((resolve) => {
    const j1 = queue.enqueue(
      'gpu-1',
      'gpu',
      async () => {
        gpuActive += 1
        maxGpuActive = Math.max(maxGpuActive, gpuActive)
        await sleep(30)
        gpuActive -= 1
        resolve()
      },
      { remoteJobId: '301' },
    )
    assert.equal(j1.remoteJobId, '301')
  })

  const p2 = new Promise<void>((resolve) => {
    queue.enqueue('gpu-2', 'gpu', async () => {
      gpuActive += 1
      maxGpuActive = Math.max(maxGpuActive, gpuActive)
      await sleep(20)
      gpuActive -= 1
      resolve()
    })
  })

  await Promise.all([p1, p2])
  assert.equal(maxGpuActive, 1)
  assert.equal(queue.listJobs().length, 2)
})

test('buildComposeArgs builds 9:16 vertical NVENC command with audio and subtitles', () => {
  const args = buildComposeArgs(
    {
      inputFiles: ['C:/clips/s01.mp4'],
      outputPath: 'C:/out/final.mp4',
      aspectRatio: '9:16',
      audioPath: 'C:/audio/vo.mp3',
      subtitlePath: 'C:/subs/cap.srt',
      useGpuEncode: true,
    },
    'C:/tmp/list.txt',
    true,
  )

  assert.ok(args.includes('h264_nvenc'))
  assert.ok(args.includes('C:/audio/vo.mp3'))
  const vfIndex = args.indexOf('-vf')
  assert.ok(vfIndex >= 0)
  assert.ok(args[vfIndex + 1].includes('scale=1080:1920'))
  assert.ok(args[vfIndex + 1].includes("subtitles='C\\:/subs/cap.srt'"))
  assert.equal(args[args.length - 1], 'C:/out/final.mp4')
})

test('buildBlenderRenderArgs builds safe CLI without leaking auth tokens', () => {
  const args = buildBlenderRenderArgs(
    {
      mode: 'previs_depth',
      resolution: '720×1280',
      fps: 16,
      samples: 16,
      startFrame: 1,
      endFrame: 80,
      shotNo: 'S01',
      apiBase: 'https://scribe.orccode.com/api/scribe',
      remoteJobId: '42',
      apiKey: 'sk-secret-must-not-appear',
      authToken: 'jwt-secret-must-not-appear',
    },
    'D:/scenes/chase.blend',
    'D:/project/nebula/script/blender/export_nebula_previs.py',
    'D:/exports',
  )

  assert.equal(args[0], '-b')
  assert.equal(args[1], 'D:/scenes/chase.blend')
  assert.ok(args.includes('--mode'))
  assert.ok(args.includes('previs_depth'))
  assert.ok(args.includes('720x1280'))
  assert.ok(args.includes('--job-id'))
  assert.ok(args.includes('42'))
  // 确认密钥不会出现在命令行参数中
  assert.ok(!args.some((a) => a.includes('sk-secret') || a.includes('jwt-secret')))
})

test('parseBlenderProgressLine parses structured NEBULA_PROGRESS and native Fra: fallback', () => {
  assert.equal(parseBlenderProgressLine('[NEBULA_PROGRESS] 68% phase=depth_video frame=44/80', 1, 80), 68)
  assert.equal(parseBlenderProgressLine('Fra:40 Mem:210.42M (Peak 250.10M) | Time:00:01.12', 1, 80), 48)
  assert.equal(parseBlenderProgressLine('Blender 4.2.3 LTS', 1, 80), null)
})

test('resolveBlenderExportScript finds monorepo script/blender/export_nebula_previs.py', () => {
  const found = resolveBlenderExportScript()
  assert.ok(found && found.endsWith('export_nebula_previs.py'))
})
