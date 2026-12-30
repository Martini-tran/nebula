import test from 'node:test'
import assert from 'node:assert/strict'
import { DualLaneTaskQueue } from '../main/services/taskQueue'
import { buildComposeArgs } from '../main/services/ffmpegService'

test('DualLaneTaskQueue enforces GPU concurrency = 1 while IO lane runs concurrently', async () => {
  const queue = new DualLaneTaskQueue(1, 2)
  let gpuActive = 0
  let maxGpuActive = 0

  const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

  const p1 = new Promise<void>((resolve) => {
    queue.enqueue('gpu-1', 'gpu', async () => {
      gpuActive += 1
      maxGpuActive = Math.max(maxGpuActive, gpuActive)
      await sleep(30)
      gpuActive -= 1
      resolve()
    })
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
