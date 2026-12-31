import { contextBridge, ipcRenderer } from 'electron'
import type {
  AccountSessionSummary,
  BlenderProbeResult,
  ComposeVideoRequest,
  DesktopEnvInfo,
  DesktopJob,
  DesktopJobLog,
  OpenAccountWindowRequest,
  RunBlenderRenderRequest,
  RunPythonScriptRequest,
  WorkspaceApp,
} from '../shared/types'

const api = {
  env: {
    getInfo: (): Promise<DesktopEnvInfo> => ipcRenderer.invoke('nebula:env:info'),
  },
  workspace: {
    switchTo: (workspace: WorkspaceApp): Promise<boolean> =>
      ipcRenderer.invoke('nebula:workspace:switch', workspace),
    openWindow: (workspace: WorkspaceApp): Promise<boolean> =>
      ipcRenderer.invoke('nebula:workspace:openWindow', workspace),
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
  blender: {
    probe: (customPath?: string): Promise<BlenderProbeResult> =>
      ipcRenderer.invoke('nebula:blender:probe', customPath),
    render: (req: RunBlenderRenderRequest): Promise<DesktopJob> =>
      ipcRenderer.invoke('nebula:blender:render', req),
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

/**
 * 注入一体化桌面端自定义顶部标题栏（36px）：
 * - 隐藏 Windows 原生白条与默认 Electron 原子图标
 * - 内置 Nebula Studio 品牌标识 + 小说短剧 / 电商带货工作区一键切换 + 新窗打开
 * - 右侧为 Windows titleBarOverlay 最小化/最大化/关闭按钮预留 140px 安全区
 */
function mountUnifiedTitlebar(): void {
  if (typeof document === 'undefined' || document.getElementById('nebula-desktop-titlebar')) {
    return
  }

  const style = document.createElement('style')
  style.id = 'nebula-desktop-titlebar-style'
  style.textContent = `
    #nebula-desktop-titlebar {
      position: fixed;
      top: 0;
      left: 0;
      right: 0;
      height: 36px;
      z-index: 2147483640;
      background: #fafafa;
      color: #3f3f46;
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding: 0 144px 0 12px;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif;
      font-size: 12px;
      user-select: none;
      -webkit-app-region: drag;
      border-bottom: 1px solid #e4e4e7;
      box-sizing: border-box;
    }
    #nebula-desktop-titlebar .nb-left {
      display: flex;
      align-items: center;
      gap: 12px;
      min-width: 0;
    }
    #nebula-desktop-titlebar .nb-brand {
      display: flex;
      align-items: center;
      gap: 7px;
      font-weight: 600;
      color: #18181b;
      letter-spacing: 0.1px;
      white-space: nowrap;
    }
    #nebula-desktop-titlebar .nb-tabs {
      display: flex;
      align-items: center;
      gap: 2px;
      background: #f0f0f2;
      padding: 2px;
      border-radius: 7px;
      -webkit-app-region: no-drag;
    }
    #nebula-desktop-titlebar .nb-tab {
      border: none;
      background: transparent;
      color: #71717a;
      padding: 3px 10px;
      border-radius: 5px;
      font-size: 12px;
      cursor: pointer;
      transition: all 0.15s ease;
    }
    #nebula-desktop-titlebar .nb-tab:hover {
      color: #18181b;
    }
    #nebula-desktop-titlebar .nb-tab.active {
      color: #18181b;
      background: #ffffff;
      font-weight: 500;
      box-shadow: 0 1px 2px rgba(0, 0, 0, 0.06);
    }
    #nebula-desktop-titlebar .nb-actions {
      display: flex;
      align-items: center;
      gap: 6px;
      -webkit-app-region: no-drag;
    }
    #nebula-desktop-titlebar .nb-btn {
      border: 1px solid #e4e4e7;
      background: #ffffff;
      color: #52525b;
      padding: 2px 9px;
      border-radius: 5px;
      font-size: 11px;
      cursor: pointer;
      transition: all 0.15s ease;
    }
    #nebula-desktop-titlebar .nb-btn:hover {
      color: #18181b;
      border-color: #d4d4d8;
      background: #f4f4f5;
    }
    :root {
      --nebula-titlebar-height: 36px;
    }
    html,
    body {
      height: 100% !important;
      overflow: hidden !important;
    }
    body {
      padding-top: 36px !important;
      box-sizing: border-box !important;
    }
    #app {
      height: calc(100vh - 36px) !important;
      overflow: auto;
    }
    /* 全局极简细滚动条（去掉 Windows 默认粗灰滚动条与上下箭头） */
    ::-webkit-scrollbar {
      width: 6px;
      height: 6px;
    }
    ::-webkit-scrollbar-button {
      display: none;
      width: 0;
      height: 0;
    }
    ::-webkit-scrollbar-track {
      background: transparent;
    }
    ::-webkit-scrollbar-thumb {
      background: rgba(113, 113, 122, 0.25);
      border-radius: 999px;
    }
    ::-webkit-scrollbar-thumb:hover {
      background: rgba(113, 113, 122, 0.45);
    }
  `
  document.head.appendChild(style)

  const bar = document.createElement('div')
  bar.id = 'nebula-desktop-titlebar'
  bar.innerHTML = `
    <div class="nb-left">
      <div class="nb-brand">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none">
          <rect width="24" height="24" rx="6" fill="#18181b"/>
          <path d="M12 4.5L14.1 9.9L19.5 12L14.1 14.1L12 19.5L9.9 14.1L4.5 12L9.9 9.9L12 4.5Z" fill="#fafafa"/>
        </svg>
        <span>Nebula Studio</span>
      </div>
      <div class="nb-tabs">
        <button class="nb-tab" data-ws="scribe">小说与短剧</button>
        <button class="nb-tab" data-ws="commerce">电商带货</button>
      </div>
    </div>
    <div class="nb-actions">
      <button class="nb-btn" id="nb-open-other">+ 新窗口</button>
    </div>
  `
  document.body.prepend(bar)

  let currentWs: WorkspaceApp = 'scribe'
  const updateActive = (ws: WorkspaceApp) => {
    currentWs = ws
    bar.querySelectorAll<HTMLButtonElement>('.nb-tab').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.ws === ws)
    })
  }

  bar.querySelectorAll<HTMLButtonElement>('.nb-tab').forEach((btn) => {
    btn.addEventListener('click', () => {
      const target = btn.dataset.ws as WorkspaceApp
      if (target && target !== currentWs) {
        void api.workspace.switchTo(target)
      }
    })
  })

  bar.querySelector<HTMLButtonElement>('#nb-open-other')?.addEventListener('click', () => {
    const other: WorkspaceApp = currentWs === 'scribe' ? 'commerce' : 'scribe'
    void api.workspace.openWindow(other)
  })

  void api.env.getInfo().then((info) => {
    updateActive(info.workspace)
  })
}

if (typeof window !== 'undefined') {
  window.addEventListener('DOMContentLoaded', mountUnifiedTitlebar)
}
