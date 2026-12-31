import { execFile, spawn } from 'node:child_process'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import type { BlenderProbeResult, RunBlenderRenderRequest } from '../../shared/types'
import type { TaskContext } from './taskQueue'

const PROGRESS_RE = /\[NEBULA_PROGRESS\]\s*(\d{1,3})%/
const BLENDER_FRAME_RE = /Fra:(\d+)/

/**
 * 枚举当前操作系统的常见 Blender 安装路径（按版本号倒序优先探测新版 Blender 4.x）
 */
export function collectBlenderCandidates(customPath?: string): string[] {
  const candidates: string[] = []
  const add = (p?: string) => {
    const trimmed = p?.trim()
    if (trimmed && !candidates.includes(trimmed)) {
      candidates.push(trimmed)
    }
  }

  add(customPath)
  add(process.env.BLENDER_BIN)
  add(process.env.NEBULA_BLENDER_PATH)
  add('blender')

  if (process.platform === 'win32') {
    const roots = [
      'C:\\Program Files\\Blender Foundation',
      'D:\\Program Files\\Blender Foundation',
      'E:\\Program Files\\Blender Foundation',
      path.join(os.homedir(), 'AppData', 'Local', 'Programs', 'Blender Foundation'),
    ]
    for (const root of roots) {
      if (!fs.existsSync(root)) continue
      try {
        const dirs = fs
          .readdirSync(root, { withFileTypes: true })
          .filter((d) => d.isDirectory() && d.name.toLowerCase().startsWith('blender'))
          .map((d) => d.name)
          .sort((a, b) => b.localeCompare(a, undefined, { numeric: true }))
        for (const dir of dirs) {
          const exe = path.join(root, dir, 'blender.exe')
          if (fs.existsSync(exe)) add(exe)
        }
      } catch {
        // 忽略无权限目录
      }
    }
    const steamExe = 'C:\\Program Files (x86)\\Steam\\steamapps\\common\\Blender\\blender.exe'
    if (fs.existsSync(steamExe)) add(steamExe)
  } else if (process.platform === 'darwin') {
    const macApp = '/Applications/Blender.app/Contents/MacOS/Blender'
    if (fs.existsSync(macApp)) add(macApp)
  } else {
    for (const linuxBin of ['/usr/bin/blender', '/usr/local/bin/blender', '/snap/bin/blender']) {
      if (fs.existsSync(linuxBin)) add(linuxBin)
    }
  }

  return candidates
}

/**
 * 解析打包态或开发态的 export_nebula_previs.py 路径
 */
export function resolveBlenderExportScript(customScriptPath?: string): string | undefined {
  const candidates: string[] = []
  if (customScriptPath?.trim()) {
    candidates.push(customScriptPath.trim())
  }
  const resourcesPath = (process as NodeJS.Process & { resourcesPath?: string }).resourcesPath
  if (resourcesPath) {
    candidates.push(path.join(resourcesPath, 'scripts', 'export_nebula_previs.py'))
  }
  // 开发态（dist/main/services -> repo root）
  candidates.push(path.resolve(__dirname, '../../../../../script/blender/export_nebula_previs.py'))
  candidates.push(path.resolve(process.cwd(), '../../script/blender/export_nebula_previs.py'))
  candidates.push(path.resolve(process.cwd(), 'script/blender/export_nebula_previs.py'))

  for (const p of candidates) {
    if (fs.existsSync(p)) return p
  }
  return undefined
}

function checkBlenderExecutable(binPath: string): Promise<string | null> {
  return new Promise((resolve) => {
    execFile(binPath, ['--version'], { timeout: 6000, windowsHide: true }, (err, stdout) => {
      if (err) {
        resolve(null)
        return
      }
      const firstLine = (stdout || '').trim().split(/\r?\n/)[0]?.trim() || 'Blender'
      resolve(firstLine)
    })
  })
}

/**
 * 自动探测本机可用的 Blender 可执行文件及版本
 */
export async function probeBlenderRuntime(customPath?: string): Promise<BlenderProbeResult> {
  const candidates = collectBlenderCandidates(customPath)
  const scriptPath = resolveBlenderExportScript()
  for (const bin of candidates) {
    const version = await checkBlenderExecutable(bin)
    if (version) {
      return {
        available: true,
        blenderPath: bin,
        version,
        scriptPath,
      }
    }
  }
  return {
    available: false,
    blenderPath: customPath?.trim() || 'blender',
    scriptPath,
  }
}

/**
 * 从 Blender 导出脚本输出行中解析百分比进度（优先匹配 [NEBULA_PROGRESS]，其次按 Fra: 帧号估算）
 */
export function parseBlenderProgressLine(
  line: string,
  startFrame?: number,
  endFrame?: number,
): number | null {
  const m = PROGRESS_RE.exec(line)
  if (m) {
    const pct = Number(m[1])
    if (Number.isFinite(pct)) {
      return Math.max(0, Math.min(100, pct))
    }
  }
  if (startFrame != null && endFrame != null && endFrame >= startFrame) {
    const fm = BLENDER_FRAME_RE.exec(line)
    if (fm) {
      const cur = Number(fm[1])
      if (Number.isFinite(cur) && cur >= startFrame) {
        const span = Math.max(1, endFrame - startFrame + 1)
        const ratio = Math.min(1, (cur - startFrame + 1) / span)
        return Math.max(5, Math.min(90, Math.round(5 + ratio * 85)))
      }
    }
  }
  return null
}

/**
 * 构造无头执行 Blender 导出脚本的参数数组（鉴权令牌通过子进程环境变量传递，不出现在命令行参数里）
 */
export function buildBlenderRenderArgs(
  req: RunBlenderRenderRequest,
  blendFilePath: string,
  scriptPath: string,
  outputDir: string,
): string[] {
  const args: string[] = [
    '-b',
    blendFilePath,
    '--python',
    scriptPath,
    '--',
    '--mode',
    req.mode,
    '--output-dir',
    outputDir,
  ]

  if (req.resolution?.trim()) {
    args.push('--resolution', req.resolution.trim().replace('×', 'x'))
  } else if (req.aspectRatio) {
    args.push('--ratio', req.aspectRatio)
  }
  if (req.fps && req.fps > 0) {
    args.push('--fps', String(req.fps))
  }
  if (req.samples && req.samples > 0) {
    args.push('--samples', String(req.samples))
  }
  if (req.startFrame != null) {
    args.push('--start-frame', String(req.startFrame))
  }
  if (req.endFrame != null) {
    args.push('--end-frame', String(req.endFrame))
  }
  if (req.shotNo?.trim()) {
    args.push('--shot-no', req.shotNo.trim())
  }
  if (req.apiBase?.trim() && req.remoteJobId?.trim()) {
    args.push('--api-base', req.apiBase.trim(), '--job-id', req.remoteJobId.trim())
  }
  return args
}

function sanitizePrefix(shotNo?: string): string {
  const cleaned = (shotNo || 'S01').replace(/[^a-zA-Z0-9_-]/g, '')
  return cleaned || 'S01'
}

async function downloadBlendFileToTemp(
  url: string,
  fileNameHint: string | undefined,
  jobId: string,
  ctx: TaskContext,
): Promise<string> {
  const workDir = path.join(os.tmpdir(), 'nebula-blender-jobs', jobId)
  fs.mkdirSync(workDir, { recursive: true })
  const safeName = (fileNameHint || 'scene.blend').replace(/[\\/:*?"<>|]/g, '_')
  const targetPath = path.join(workDir, safeName.endsWith('.blend') ? safeName : `${safeName}.blend`)

  ctx.log(`正在从云端拉取 Blender 工程文件: ${safeName}`)
  const res = await fetch(url)
  if (!res.ok) {
    throw new Error(`下载云端 .blend 文件失败 (HTTP ${res.status})`)
  }
  const arrBuf = await res.arrayBuffer()
  fs.writeFileSync(targetPath, Buffer.from(arrBuf))
  ctx.log(`云端工程已缓存至本地 (${(arrBuf.byteLength / (1024 * 1024)).toFixed(2)} MB): ${targetPath}`)
  return targetPath
}

/**
 * 在 GPU 单并发队列中执行本地 Blender 无头渲染并实时解析帧进度、自动回传 MinIO
 */
export async function runBlenderRender(
  req: RunBlenderRenderRequest,
  ctx: TaskContext,
): Promise<{ outputPath?: string }> {
  const probe = await probeBlenderRuntime(req.blenderPath)
  if (!probe.available) {
    throw new Error(
      `未探测到本机 Blender（尝试路径: ${probe.blenderPath}）。请安装 Blender 4.2+ 或手动指定 blender.exe 路径`,
    )
  }

  const scriptPath = resolveBlenderExportScript(req.scriptPath || probe.scriptPath)
  if (!scriptPath) {
    throw new Error('未找到导出脚本 script/blender/export_nebula_previs.py，请检查安装包资源完整性')
  }

  let blendFilePath = req.blendFilePath?.trim() || ''
  let downloadedTempDir: string | null = null

  if (!blendFilePath) {
    if (!req.blendFileUrl?.trim()) {
      throw new Error('请先选择本机 .blend 文件，或先在「3D 场景工程」上传云端 .blend 工程文件')
    }
    if ((req.blendFileName || req.blendFileUrl).toLowerCase().endsWith('.zip')) {
      throw new Error('当前云端归档为 .zip 压缩包，请先下载解压后选择其中的 .blend 文件进行渲染')
    }
    blendFilePath = await downloadBlendFileToTemp(req.blendFileUrl.trim(), req.blendFileName, ctx.jobId, ctx)
    downloadedTempDir = path.dirname(blendFilePath)
  } else if (!fs.existsSync(blendFilePath)) {
    throw new Error(`找不到本地 Blender 工程文件: ${blendFilePath}`)
  }

  const outputDir = req.outputDir?.trim()
    ? path.resolve(req.outputDir.trim())
    : path.join(path.dirname(blendFilePath), 'nebula_exports')
  fs.mkdirSync(outputDir, { recursive: true })

  const args = buildBlenderRenderArgs(req, blendFilePath, scriptPath, outputDir)
  ctx.log(`使用 ${probe.version} (${probe.blenderPath})`)
  ctx.log(`输出目录: ${outputDir}`)
  ctx.setProgress(5)

  const env: NodeJS.ProcessEnv = {
    ...process.env,
    PYTHONIOENCODING: 'utf-8',
  }
  if (req.apiKey?.trim()) {
    env.NEBULA_API_KEY = req.apiKey.trim()
  }
  if (req.authToken?.trim()) {
    env.NEBULA_AUTH_TOKEN = req.authToken.trim()
  }

  try {
    await new Promise<void>((resolve, reject) => {
      const child = spawn(probe.blenderPath, args, {
        cwd: path.dirname(blendFilePath),
        windowsHide: true,
        env,
      })

      const handleChunk = (chunk: Buffer, defaultLevel: 'info' | 'warn') => {
        const lines = chunk.toString('utf8').split(/\r?\n/)
        for (const raw of lines) {
          const line = raw.trim()
          if (!line) continue
          const pct = parseBlenderProgressLine(line, req.startFrame, req.endFrame)
          if (pct !== null) {
            ctx.setProgress(pct)
          }
          const level = line.includes('[nebula-error]') || line.startsWith('Error:')
            ? 'error'
            : line.includes('[nebula-warn]')
              ? 'warn'
              : defaultLevel
          ctx.log(line, level)
        }
      }

      child.stdout.on('data', (chunk: Buffer) => handleChunk(chunk, 'info'))
      child.stderr.on('data', (chunk: Buffer) => handleChunk(chunk, 'warn'))
      child.on('error', (err) => reject(err))
      child.on('close', (code) => {
        if (code === 0) {
          resolve()
        } else {
          reject(new Error(`Blender 无头渲染退出码异常: ${code}`))
        }
      })
    })
  } finally {
    // 仅清理临时下载的云端 .blend 源文件（保留渲染产物目录供本地流预览）
    if (downloadedTempDir && req.outputDir?.trim() && fs.existsSync(blendFilePath)) {
      try {
        fs.unlinkSync(blendFilePath)
      } catch {
        // ignore
      }
    }
  }

  const prefix = sanitizePrefix(req.shotNo)
  const expectedPrimary =
    req.mode === 'previs_depth'
      ? path.join(outputDir, `${prefix}_preview.mp4`)
      : path.join(outputDir, `${prefix}_final.mp4`)
  const resolvedOutput = fs.existsSync(expectedPrimary) ? expectedPrimary : outputDir
  return { outputPath: resolvedOutput }
}
