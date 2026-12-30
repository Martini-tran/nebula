import { contextBridge, ipcRenderer } from 'electron'
import type {
  AccountSessionSummary,
  ComposeVideoRequest,
  DesktopEnvInfo,
  DesktopJob,
  DesktopJobLog,
  OpenAccountWindowRequest,
  RunPythonScriptRequest,
} from '../shared/types'

const api = {
  env: {
    getInfo: (): Promise<DesktopEnvInfo> => ipcRenderer.invoke('nebula:env:info'),
  },
  fs: {
    selectFolder: (): Promise<string | null> => ipcRenderer.invoke('nebula:fs:selectFolder'),
    selectFiles: (filters?: { name: string; extensions: string[] }[]): Promise<string[]> =>
      ipcRenderer.invoke('nebula:fs:selectFiles', filters),
    scanProductImages: (dirPath: string): Promise<{ name: string; filePath: string; previewUrl: string }[]> =>
      ipcRenderer.invoke('nebula:fs:scanProductImages', dirPath),
    openInExplorer: (targetPath: string): Promise<boolean> =>
      ipcRenderer.invoke('nebula:fs:openInExplorer', targetPath),
  },
  media: {
    getStreamUrl: (filePath: string): Promise<string> =>
      ipcRenderer.invoke('nebula:media:getStreamUrl', filePath),
    composeVideo: (req: ComposeVideoRequest): Promise<DesktopJob> =>
      ipcRenderer.invoke('nebula:media:composeVideo', req),
  },
  ai: {
    checkComfyUi: (baseUrl?: string): Promise<{ online: boolean; baseUrl: string; detail?: string }> =>
      ipcRenderer.invoke('nebula:ai:checkComfyUi', baseUrl),
    runPythonScript: (req: RunPythonScriptRequest): Promise<DesktopJob> =>
      ipcRenderer.invoke('nebula:ai:runPythonScript', req),
  },
  automation: {
    openAccountWindow: (req: OpenAccountWindowRequest): Promise<AccountSessionSummary> =>
      ipcRenderer.invoke('nebula:automation:openAccountWindow', req),
    listAccounts: (): Promise<AccountSessionSummary[]> =>
      ipcRenderer.invoke('nebula:automation:listAccounts'),
  },
  queue: {
    listJobs: (): Promise<DesktopJob[]> => ipcRenderer.invoke('nebula:queue:listJobs'),
    onJobUpdate: (cb: (job: DesktopJob) => void): (() => void) => {
      const listener = (_evt: Electron.IpcRendererEvent, job: DesktopJob) => cb(job)
      ipcRenderer.on('nebula:queue:update', listener)
      return () => ipcRenderer.removeListener('nebula:queue:update', listener)
    },
    onJobLog: (cb: (entry: DesktopJobLog) => void): (() => void) => {
      const listener = (_evt: Electron.IpcRendererEvent, entry: DesktopJobLog) => cb(entry)
      ipcRenderer.on('nebula:queue:log', listener)
      return () => ipcRenderer.removeListener('nebula:queue:log', listener)
    },
  },
}

contextBridge.exposeInMainWorld('nebulaDesktop', api)
