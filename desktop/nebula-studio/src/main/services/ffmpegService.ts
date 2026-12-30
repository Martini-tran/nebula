import { execFile, spawn } from 'node:child_process'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import type { ComposeVideoRequest } from '../../shared/types'
import type { TaskContext } from './taskQueue'

const IMAGE_EXTS = new Set(['.png', '.jpg', '.jpeg', '.webp', '.bmp'])

export interface RuntimeProbeResult {
  ffmpegAvailable: boolean
  ffmpegPath: string
  hasNvidiaGpu: boolean
  gpuName?: string
}

export function probeLocalMediaRuntime(customFfmpegPath?: string): Promise<RuntimeProbeResult> {
  const ffmpegBin = customFfmpegPath && customFfmpegPath.trim() ? customFfmpegPath.trim() : 'ffmpeg'
  return new Promise((resolve) => {
    execFile(ffmpegBin, ['-version'], { timeout: 5000 }, (ffErr) => {
      const ffmpegAvailable = !ffErr
      execFile('nvidia-smi', ['--query-gpu=name', '--format=csv,noheader'], { timeout: 5000 }, (gpuErr, stdout) => {
        const gpuName = !gpuErr && stdout ? stdout.trim().split(/\r?\n/)[0]?.trim() : undefined
        resolve({
          ffmpegAvailable,
          ffmpegPath: ffmpegBin,
          hasNvidiaGpu: Boolean(gpuName),
          gpuName,
        })
      })
    })
  })
}

/**
 * 为分镜图片/视频拼接生成标准 ffmpeg concat 参数（支持 9:16 1080x1920 竖屏规范与 NVENC 硬编）
 */
export function buildComposeArgs(
  req: ComposeVideoRequest,
  concatListFile: string,
  useNvenc: boolean,
): string[] {
  const isHorizontal = req.aspectRatio === '16:9'
  const width = isHorizontal ? 1920 : 1080
  const height = isHorizontal ? 1080 : 1920

  const args: string[] = [
    '-y',
    '-f', 'concat',
    '-safe', '0',
    '-i', concatListFile,
  ]

  if (req.audioPath && req.audioPath.trim()) {
    args.push('-i', req.audioPath.trim())
  }

  const vfParts: string[] = [
    `scale=${width}:${height}:force_original_aspect_ratio=decrease`,
    `pad=${width}:${height}:(ow-iw)/2:(oh-ih)/2:black`,
    'fps=30',
    'format=yuv420p',
  ]

  if (req.subtitlePath && req.subtitlePath.trim()) {
    const escapedSrt = req.subtitlePath.trim().replace(/\\/g, '/').replace(/:/g, '\\:')
    vfParts.push(`subtitles='${escapedSrt}'`)
  }

  args.push('-vf', vfParts.join(','))
  args.push('-c:v', useNvenc ? 'h264_nvenc' : 'libx264')
  if (!useNvenc) {
    args.push('-preset', 'medium', '-crf', '20')
  } else {
    args.push('-preset', 'p4', '-cq', '21')
  }

  if (req.audioPath && req.audioPath.trim()) {
    args.push('-c:a', 'aac', '-b:a', '192k', '-shortest')
  } else {
    args.push('-c:a', 'aac', '-b:a', '128k')
  }

  args.push('-movflags', '+faststart', req.outputPath)
  return args
}

export async function runFfmpegCompose(
  req: ComposeVideoRequest,
  ctx: TaskContext,
): Promise<{ outputPath: string }> {
  if (!req.inputFiles || req.inputFiles.length === 0) {
    throw new Error('请至少选择 1 个本地图片或视频分镜文件')
  }
  const probe = await probeLocalMediaRuntime(req.ffmpegPath)
  if (!probe.ffmpegAvailable) {
    throw new Error(`未检测到可用的 ffmpeg（尝试路径: ${probe.ffmpegPath}），请先安装 ffmpeg 并加入系统 PATH`)
  }

  fs.mkdirSync(path.dirname(req.outputPath), { recursive: true })

  const durationSec = req.imageDurationSec && req.imageDurationSec > 0 ? req.imageDurationSec : 3.5
  const lines: string[] = []
  for (const file of req.inputFiles) {
    const escaped = file.replace(/\\/g, '/').replace(/'/g, "'\\''")
    lines.push(`file '${escaped}'`)
    if (IMAGE_EXTS.has(path.extname(file).toLowerCase())) {
      lines.push(`duration ${durationSec}`)
    }
  }
  // ffmpeg concat demuxer 要求最后一张静图再重复一次 file 行以保留持续时长
  const lastFile = req.inputFiles[req.inputFiles.length - 1]
  if (lastFile && IMAGE_EXTS.has(path.extname(lastFile).toLowerCase())) {
    lines.push(`file '${lastFile.replace(/\\/g, '/').replace(/'/g, "'\\''")}'`)
  }

  const listFile = path.join(os.tmpdir(), `nebula-concat-${ctx.jobId}.txt`)
  fs.writeFileSync(listFile, lines.join('\n'), 'utf8')

  const useNvenc = Boolean(req.useGpuEncode && probe.hasNvidiaGpu)
  const args = buildComposeArgs(req, listFile, useNvenc)
  ctx.log(`编码器: ${useNvenc ? 'NVIDIA h264_nvenc' : 'CPU libx264'}，输入分镜数: ${req.inputFiles.length}`)
  ctx.setProgress(10)

  try {
    await new Promise<void>((resolve, reject) => {
      const child = spawn(probe.ffmpegPath, args, { windowsHide: true })
      let progressTick = 15

      child.stderr.on('data', (chunk: Buffer) => {
        const text = chunk.toString('utf8').trim()
        if (!text) return
        if (text.includes('frame=') || text.includes('time=')) {
          progressTick = Math.min(92, progressTick + 5)
          ctx.setProgress(progressTick)
        }
        ctx.log(text.split(/\r?\n/).slice(-1)[0] || text)
      })

      child.on('error', (err) => reject(err))
      child.on('close', (code) => {
        if (code === 0) {
          resolve()
        } else {
          reject(new Error(`ffmpeg 退出码异常: ${code}`))
        }
      })
    })
  } finally {
    if (fs.existsSync(listFile)) {
      fs.unlinkSync(listFile)
    }
  }

  return { outputPath: req.outputPath }
}
