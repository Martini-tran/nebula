export type WorkspaceApp = 'scribe' | 'commerce'
export type TaskLane = 'gpu' | 'io'

export interface DesktopJob {
  id: string
  name: string
  lane: TaskLane
  status: 'queued' | 'running' | 'completed' | 'failed'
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
  platform: string
  electronVersion: string
  nodeVersion: string
  ffmpegAvailable: boolean
  ffmpegPath: string
  hasNvidiaGpu: boolean
  gpuName?: string
  streamPort: number
}

export interface AccountSessionSummary {
  accountId: string
  accountName: string
  platform: string
  partition: string
  isOpen: boolean
}

export interface NebulaDesktopBridge {
  env: {
    getInfo: () => Promise<DesktopEnvInfo>
  }
  workspace: {
    switchTo: (workspace: WorkspaceApp) => Promise<boolean>
    openWindow: (workspace: WorkspaceApp) => Promise<boolean>
  }
  fs: {
    selectFolder: () => Promise<string | null>
    selectFiles: (filters?: { name: string; extensions: string[] }[]) => Promise<string[]>
    scanProductImages: (dirPath: string) => Promise<{ name: string; filePath: string; previewUrl: string }[]>
    openInExplorer: (targetPath: string) => Promise<boolean>
  }
  media: {
    getStreamUrl: (filePath: string) => Promise<string>
    composeVideo: (req: {
      name?: string
      inputFiles: string[]
      outputPath: string
      aspectRatio?: '9:16' | '16:9'
      audioPath?: string
      subtitlePath?: string
      imageDurationSec?: number
      useGpuEncode?: boolean
    }) => Promise<DesktopJob>
  }
  ai: {
    checkComfyUi: (baseUrl?: string) => Promise<{ online: boolean; baseUrl: string; detail?: string }>
    runPythonScript: (req: {
      name?: string
      pythonPath?: string
      scriptPath: string
      args?: string[]
      cwd?: string
      lane?: TaskLane
    }) => Promise<DesktopJob>
  }
  automation: {
    openAccountWindow: (req: {
      accountId: string
      accountName: string
      platform: 'douyin' | 'xiaohongshu' | 'wechat_channels' | 'tiktok' | 'custom'
      customUrl?: string
      proxyRules?: string
    }) => Promise<AccountSessionSummary>
    listAccounts: () => Promise<AccountSessionSummary[]>
  }
  queue: {
    listJobs: () => Promise<DesktopJob[]>
    onJobUpdate: (cb: (job: DesktopJob) => void) => () => void
    onJobLog: (cb: (entry: DesktopJobLog) => void) => () => void
  }
}

declare global {
  interface Window {
    nebulaDesktop?: NebulaDesktopBridge
  }
}

export function getDesktopBridge(): NebulaDesktopBridge | null {
  return typeof window !== 'undefined' && window.nebulaDesktop ? window.nebulaDesktop : null
}
