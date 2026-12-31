import { app, BrowserWindow, dialog, ipcMain, Menu, screen, shell } from 'electron'
import fs from 'node:fs'
import path from 'node:path'
import type {
  ComposeVideoRequest,
  DesktopEnvInfo,
  OpenAccountWindowRequest,
  RunBlenderRenderRequest,
  RunPythonScriptRequest,
  WorkspaceApp,
} from '../shared/types'
import { probeBlenderRuntime, runBlenderRender } from './services/blenderService'
import { probeLocalMediaRuntime, runFfmpegCompose } from './services/ffmpegService'
import { checkComfyUiHealth, executePythonScript } from './services/localRunnerService'
import { LocalMediaStreamServer } from './services/mediaStreamServer'
import { PlatformSessionService } from './services/platformSessionService'
import { DualLaneTaskQueue } from './services/taskQueue'

const IMAGE_EXTS = new Set(['.png', '.jpg', '.jpeg', '.webp', '.bmp'])

const WORKSPACE_META: Record<WorkspaceApp, { title: string; defaultDevUrl: string; defaultProdUrl: string; distRelPath: string }> = {
  scribe: {
    title: 'Nebula Studio · 小说与短剧桌面工作站',
    defaultDevUrl: 'http://localhost:28259',
    defaultProdUrl: 'https://scribe.orccode.com',
    distRelPath: '../../../../ui/nebula-scribe/dist/index.html',
  },
  commerce: {
    title: 'Nebula Studio · 电商带货桌面工作站',
    defaultDevUrl: 'http://localhost:28260',
    defaultProdUrl: 'https://scribe.orccode.com',
    distRelPath: '../../../../ui/nebula-commerce/dist/index.html',
  },
}

const openWindows = new Map<BrowserWindow, WorkspaceApp>()
const taskQueue = new DualLaneTaskQueue(1, 2)
const streamServer = new LocalMediaStreamServer()
const platformSessions = new PlatformSessionService()

function broadcast(channel: string, payload: unknown): void {
  for (const win of openWindows.keys()) {
    if (!win.isDestroyed()) {
      win.webContents.send(channel, payload)
    }
  }
}

taskQueue.on('update', (job) => broadcast('nebula:queue:update', job))
taskQueue.on('log', (entry) => broadcast('nebula:queue:log', entry))

async function loadWorkspaceIntoWindow(win: BrowserWindow, workspace: WorkspaceApp): Promise<void> {
  const meta = WORKSPACE_META[workspace]
  openWindows.set(win, workspace)
  win.setTitle(meta.title)

  const envUrl = workspace === 'scribe'
    ? process.env.NEBULA_SCRIBE_URL
    : process.env.NEBULA_COMMERCE_URL
  const targetUrl = envUrl || (app.isPackaged ? meta.defaultProdUrl : meta.defaultDevUrl)
  const builtIndex = path.resolve(__dirname, meta.distRelPath)

  if (!app.isPackaged && process.env.NEBULA_USE_DIST === '1' && fs.existsSync(builtIndex)) {
    await win.loadFile(builtIndex)
    return
  }

  try {
    await win.loadURL(targetUrl)
  } catch {
    if (fs.existsSync(builtIndex)) {
      await win.loadFile(builtIndex)
    }
  }
}

async function createWorkspaceWindow(workspace: WorkspaceApp): Promise<BrowserWindow> {
  await streamServer.start()

  const iconPath = path.resolve(__dirname, '../../assets/icon.png')
  const { width: workW, height: workH } = screen.getPrimaryDisplay().workAreaSize
  const winWidth = Math.min(1560, Math.max(1200, Math.round(workW * 0.9)))
  const winHeight = Math.min(980, Math.max(760, Math.round(workH * 0.9)))

  const win = new BrowserWindow({
    width: winWidth,
    height: winHeight,
    minWidth: 1024,
    minHeight: 680,
    title: WORKSPACE_META[workspace].title,
    icon: fs.existsSync(iconPath) ? iconPath : undefined,
    titleBarStyle: 'hidden',
    titleBarOverlay: {
      color: '#fafafa',
      symbolColor: '#3f3f46',
      height: 36,
    },
    backgroundColor: '#ffffff',
    webPreferences: {
      preload: path.join(__dirname, '../preload/index.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: false,
    },
  })

  // 阻止页面 <title> 覆盖任务栏和窗口标题
  win.on('page-title-updated', (e) => {
    e.preventDefault()
  })

  win.on('closed', () => {
    openWindows.delete(win)
  })

  await loadWorkspaceIntoWindow(win, workspace)
  return win
}

function setupAppMenu(): void {
  const template: Electron.MenuItemConstructorOptions[] = [
    {
      label: '工作区 (Workspace)',
      submenu: [
        {
          label: '切换到 · 小说与短剧工坊 (Nebula Scribe)',
          click: () => {
            const win = BrowserWindow.getFocusedWindow() || Array.from(openWindows.keys())[0]
            if (win) void loadWorkspaceIntoWindow(win, 'scribe')
          },
        },
        {
          label: '切换到 · 电商带货工坊 (Nebula Commerce)',
          click: () => {
            const win = BrowserWindow.getFocusedWindow() || Array.from(openWindows.keys())[0]
            if (win) void loadWorkspaceIntoWindow(win, 'commerce')
          },
        },
        { type: 'separator' },
        {
          label: '新窗口打开 · 小说与短剧工坊',
          click: () => void createWorkspaceWindow('scribe'),
        },
        {
          label: '新窗口打开 · 电商带货工坊',
          click: () => void createWorkspaceWindow('commerce'),
        },
        { type: 'separator' },
        { role: 'reload', label: '刷新页面' },
        { role: 'toggleDevTools', label: '开发者工具' },
        { role: 'quit', label: '退出 Nebula Studio' },
      ],
    },
    { role: 'editMenu', label: '编辑' },
    { role: 'windowMenu', label: '窗口' },
  ]
  Menu.setApplicationMenu(Menu.buildFromTemplate(template))
}

function registerIpcHandlers(): void {
  ipcMain.handle('nebula:env:info', async (evt): Promise<DesktopEnvInfo> => {
    const win = BrowserWindow.fromWebContents(evt.sender)
    const workspace = (win && openWindows.get(win)) || 'scribe'
    const [probe, blender] = await Promise.all([
      probeLocalMediaRuntime(),
      probeBlenderRuntime(),
    ])
    return {
      isDesktop: true,
      workspace,
      platform: process.platform,
      electronVersion: process.versions.electron,
      nodeVersion: process.versions.node,
      ffmpegAvailable: probe.ffmpegAvailable,
      ffmpegPath: probe.ffmpegPath,
      hasNvidiaGpu: probe.hasNvidiaGpu,
      gpuName: probe.gpuName,
      blenderAvailable: blender.available,
      blenderPath: blender.blenderPath,
      blenderVersion: blender.version,
      blenderScriptPath: blender.scriptPath,
      streamPort: streamServer.getPort(),
    }
  })

  ipcMain.handle('nebula:workspace:switch', async (evt, workspace: WorkspaceApp) => {
    const win = BrowserWindow.fromWebContents(evt.sender)
    if (win && (workspace === 'scribe' || workspace === 'commerce')) {
      await loadWorkspaceIntoWindow(win, workspace)
      return true
    }
    return false
  })

  ipcMain.handle('nebula:workspace:openWindow', async (_evt, workspace: WorkspaceApp) => {
    if (workspace === 'scribe' || workspace === 'commerce') {
      await createWorkspaceWindow(workspace)
      return true
    }
    return false
  })

  ipcMain.handle('nebula:fs:selectFolder', async () => {
    const res = await dialog.showOpenDialog({ properties: ['openDirectory'] })
    return res.canceled ? null : res.filePaths[0] || null
  })

  ipcMain.handle('nebula:fs:selectFiles', async (_evt, filters?: { name: string; extensions: string[] }[]) => {
    const res = await dialog.showOpenDialog({
      properties: ['openFile', 'multiSelections'],
      filters: filters && filters.length > 0 ? filters : [
        { name: '图片与视频素材', extensions: ['mp4', 'mov', 'webm', 'png', 'jpg', 'jpeg', 'webp'] },
        { name: '所有文件', extensions: ['*'] },
      ],
    })
    return res.canceled ? [] : res.filePaths
  })

  ipcMain.handle('nebula:fs:scanProductImages', async (_evt, dirPath: string) => {
    if (!dirPath || !fs.existsSync(dirPath)) {
      return []
    }
    return fs.readdirSync(dirPath)
      .filter((name) => IMAGE_EXTS.has(path.extname(name).toLowerCase()))
      .map((name) => {
        const fullPath = path.join(dirPath, name)
        return {
          name,
          filePath: fullPath,
          previewUrl: streamServer.buildStreamUrl(fullPath),
        }
      })
  })

  ipcMain.handle('nebula:fs:openInExplorer', async (_evt, targetPath: string) => {
    if (!targetPath) return false
    if (fs.existsSync(targetPath) && fs.statSync(targetPath).isFile()) {
      shell.showItemInFolder(targetPath)
    } else {
      await shell.openPath(targetPath)
    }
    return true
  })

  ipcMain.handle('nebula:media:getStreamUrl', (_evt, filePath: string) => {
    return streamServer.buildStreamUrl(filePath)
  })

  ipcMain.handle('nebula:media:composeVideo', (_evt, req: ComposeVideoRequest) => {
    const jobName = req.name?.trim() || `FFmpeg 合成 · ${path.basename(req.outputPath)}`
    return taskQueue.enqueue(jobName, 'gpu', (ctx) => runFfmpegCompose(req, ctx))
  })

  ipcMain.handle('nebula:blender:probe', (_evt, customPath?: string) => {
    return probeBlenderRuntime(customPath)
  })

  ipcMain.handle('nebula:blender:render', (_evt, req: RunBlenderRenderRequest) => {
    const fallbackTarget = req.blendFileName || (req.blendFilePath ? path.basename(req.blendFilePath) : 'scene.blend')
    const jobName = req.name?.trim() || `Blender 渲染 · ${fallbackTarget}${req.shotNo ? ` (${req.shotNo})` : ''}`
    return taskQueue.enqueue(
      jobName,
      'gpu',
      (ctx) => runBlenderRender(req, ctx),
      { remoteJobId: req.remoteJobId },
    )
  })

  ipcMain.handle('nebula:ai:checkComfyUi', (_evt, baseUrl?: string) => {
    return checkComfyUiHealth(baseUrl)
  })

  ipcMain.handle('nebula:ai:runPythonScript', (_evt, req: RunPythonScriptRequest) => {
    const jobName = req.name?.trim() || `Python 脚本 · ${path.basename(req.scriptPath)}`
    const lane = req.lane || 'gpu'
    return taskQueue.enqueue(jobName, lane, (ctx) => executePythonScript(req, ctx))
  })

  ipcMain.handle('nebula:automation:openAccountWindow', (_evt, req: OpenAccountWindowRequest) => {
    return platformSessions.openAccountWindow(req)
  })

  ipcMain.handle('nebula:automation:listAccounts', () => {
    return platformSessions.listAccounts()
  })

  ipcMain.handle('nebula:queue:listJobs', () => {
    return taskQueue.listJobs()
  })
}

app.whenReady().then(async () => {
  setupAppMenu()
  registerIpcHandlers()
  const initialWorkspace: WorkspaceApp =
    process.env.NEBULA_WORKSPACE === 'commerce' ? 'commerce' : 'scribe'
  await createWorkspaceWindow(initialWorkspace)

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) {
      void createWorkspaceWindow(initialWorkspace)
    }
  })
})

app.on('window-all-closed', () => {
  streamServer.stop()
  if (process.platform !== 'darwin') {
    app.quit()
  }
})
