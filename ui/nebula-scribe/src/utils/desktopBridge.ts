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
  blenderAvailable?: boolean
  blenderPath?: string
  blenderVersion?: string
  blenderScriptPath?: string
  streamPort: number
}

export interface RunBlenderRenderRequest {
  name?: string
  blendFilePath?: string
  blendFileUrl?: string
  blendFileName?: string
  mode: 'previs_depth' | 'eevee_next' | 'cycles'
  aspectRatio?: '9:16' | '16:9' | '1:1'
  resolution?: string
  fps?: number
  samples?: number
  startFrame?: number
  endFrame?: number
  shotNo?: string
  outputDir?: string
  blenderPath?: string
  scriptPath?: string
  apiBase?: string
  remoteJobId?: string
  apiKey?: string
  authToken?: string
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
  blender?: {
    probe: (customPath?: string) => Promise<BlenderProbeResult>
    render: (req: RunBlenderRenderRequest) => Promise<DesktopJob>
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
      platform: 'douyin' | 'xiaohongshu' | 'wechat_channels' | 'kuaishou' | 'bilibili' | 'tiktok' | 'custom'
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
