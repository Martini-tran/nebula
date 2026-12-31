export type WorkspaceApp = 'scribe' | 'commerce'
export type TaskLane = 'gpu' | 'io'
export type TaskStatus = 'queued' | 'running' | 'completed' | 'failed'

export interface DesktopJob {
  id: string
  name: string
  lane: TaskLane
  status: TaskStatus
  progress: number
  createdAt: string
  startedAt?: string
  finishedAt?: string
  outputPath?: string
  /** 可选关联云端渲染任务 ID（用于 3D 渲染出片页实时进度绑定） */
  remoteJobId?: string
  error?: string
}

export interface DesktopJobLog {
  jobId: string
  timestamp: string
  level: 'info' | 'warn' | 'error'
  message: string
}

export interface BlenderProbeResult {
  available: boolean
  blenderPath: string
  version?: string
  scriptPath?: string
}

export interface DesktopEnvInfo {
  isDesktop: true
  workspace: WorkspaceApp
  platform: string
  electronVersion: string
  nodeVersion: string
  ffmpegAvailable: boolean
  ffmpegPath: string
  hasNvidiaGpu: boolean
  gpuName?: string
  blenderAvailable: boolean
  blenderPath: string
  blenderVersion?: string
  blenderScriptPath?: string
  streamPort: number
}

export interface ComposeVideoRequest {
  name?: string
  inputFiles: string[]
  outputPath: string
  aspectRatio?: '9:16' | '16:9'
  audioPath?: string
  subtitlePath?: string
  imageDurationSec?: number
  useGpuEncode?: boolean
  ffmpegPath?: string
}

export interface RunBlenderRenderRequest {
  name?: string
  /** 本机 .blend 文件路径（与 blendFileUrl 二选一，优先使用本地路径） */
  blendFilePath?: string
  /** 云端 MinIO 归档 .blend 下载直链（未传本地路径时自动拉取到临时目录） */
  blendFileUrl?: string
  /** 可选工程文件名提示 */
  blendFileName?: string
  /** 输出路线：previs_depth（灰模+深度三件套）| eevee_next | cycles */
  mode: 'previs_depth' | 'eevee_next' | 'cycles'
  aspectRatio?: '9:16' | '16:9' | '1:1'
  resolution?: string
  fps?: number
  samples?: number
  startFrame?: number
  endFrame?: number
  shotNo?: string
  /** 本地产物输出目录（留空默认写到 .blend 同级或临时目录 nebula_exports） */
  outputDir?: string
  /** 可选自定义 Blender 可执行路径 */
  blenderPath?: string
  /** 可选自定义导出脚本路径 */
  scriptPath?: string
  /** 可选：自动上报进度与上传产物的云端接口配置 */
  apiBase?: string
  remoteJobId?: string
  apiKey?: string
  authToken?: string
}

export interface RunPythonScriptRequest {
  name?: string
  pythonPath?: string
  scriptPath: string
  args?: string[]
  cwd?: string
  lane?: TaskLane
}

export interface OpenAccountWindowRequest {
  accountId: string
  accountName: string
  platform: 'douyin' | 'xiaohongshu' | 'wechat_channels' | 'kuaishou' | 'bilibili' | 'tiktok' | 'custom'
  customUrl?: string
  proxyRules?: string
}

export interface AccountSessionSummary {
  accountId: string
  accountName: string
  platform: string
  partition: string
  isOpen: boolean
}
