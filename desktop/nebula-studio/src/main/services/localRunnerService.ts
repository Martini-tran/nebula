import { spawn } from 'node:child_process'
import type { RunPythonScriptRequest } from '../../shared/types'
import type { TaskContext } from './taskQueue'

export interface ComfyUiHealthResult {
  online: boolean
  baseUrl: string
  detail?: string
}

/**
 * 探测本机或局域网 ComfyUI 服务连通性（默认 http://127.0.0.1:8188）
 */
export async function checkComfyUiHealth(baseUrl = 'http://127.0.0.1:8188'): Promise<ComfyUiHealthResult> {
  const normalized = baseUrl.replace(/\/+$/, '')
  try {
    const controller = new AbortController()
    const timer = setTimeout(() => controller.abort(), 4000)
    const res = await fetch(`${normalized}/system_stats`, { signal: controller.signal })
    clearTimeout(timer)
    if (!res.ok) {
      return { online: false, baseUrl: normalized, detail: `HTTP ${res.status}` }
    }
    const text = await res.text()
    return { online: true, baseUrl: normalized, detail: text.slice(0, 200) }
  } catch (err: unknown) {
    return {
      online: false,
      baseUrl: normalized,
      detail: err instanceof Error ? err.message : '连接失败',
    }
  }
}

/**
 * 运行本地 Python AI 推理或自动化处理脚本（实时 stdout/stderr 日志流推前端）
 */
export async function executePythonScript(
  req: RunPythonScriptRequest,
  ctx: TaskContext,
): Promise<void> {
  const pythonBin = req.pythonPath && req.pythonPath.trim() ? req.pythonPath.trim() : 'python'
  const args = [req.scriptPath, ...(req.args || [])]
  ctx.log(`启动脚本: ${pythonBin} ${args.join(' ')}`)
  ctx.setProgress(15)

  await new Promise<void>((resolve, reject) => {
    const child = spawn(pythonBin, args, {
      cwd: req.cwd || undefined,
      windowsHide: true,
      env: { ...process.env, PYTHONIOENCODING: 'utf-8' },
    })

    child.stdout.on('data', (chunk: Buffer) => {
      const lines = chunk.toString('utf8').split(/\r?\n/).filter(Boolean)
      for (const line of lines) {
        ctx.log(line, 'info')
      }
    })

    child.stderr.on('data', (chunk: Buffer) => {
      const lines = chunk.toString('utf8').split(/\r?\n/).filter(Boolean)
      for (const line of lines) {
        ctx.log(line, 'warn')
      }
    })

    child.on('error', (err) => reject(err))
    child.on('close', (code) => {
      if (code === 0) {
        resolve()
      } else {
        reject(new Error(`Python 脚本退出码异常: ${code}`))
      }
    })
  })
}
