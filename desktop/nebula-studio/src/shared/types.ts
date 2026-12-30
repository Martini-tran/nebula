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
  error?: string
}

export interface DesktopJobLog {
  jobId: string
  timestamp: string
  level: 'info' | 'warn' | 'error'
  message: string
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
