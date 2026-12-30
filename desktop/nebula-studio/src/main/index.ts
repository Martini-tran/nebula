import { app, BrowserWindow, dialog, ipcMain, shell } from 'electron'
import fs from 'node:fs'
import path from 'node:path'
import type {
  ComposeVideoRequest,
  DesktopEnvInfo,
  OpenAccountWindowRequest,
  RunPythonScriptRequest,
} from '../shared/types'
import { probeLocalMediaRuntime, runFfmpegCompose } from './services/ffmpegService'
import { checkComfyUiHealth, executePythonScript } from './services/localRunnerService'
import { LocalMediaStreamServer } from './services/mediaStreamServer'
import { PlatformSessionService } from './services/platformSessionService'
import { DualLaneTaskQueue } from './services/taskQueue'

const IMAGE_EXTS = new Set(['.png', '.jpg', '.jpeg', '.webp', '.bmp'])

let mainWindow: BrowserWindow | null = null
const taskQueue = new DualLaneTaskQueue(1, 2)
const streamServer = new LocalMediaStreamServer()
const platformSessions = new PlatformSessionService()

function broadcast(channel: string, payload: unknown): void {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.webContents.send(channel, payload)
  }
}

taskQueue.on('update', (job) => broadcast('nebula:queue:update', job))
taskQueue.on('log', (entry) => broadcast('nebula:queue:log', entry))

function registerIpcHandlers(): void {
  ipcMain.handle('nebula:env:info', async (): Promise<DesktopEnvInfo> => {
    const probe = await probeLocalMediaRuntime()
    return {
      isDesktop: true,
      platform: process.platform,
      electronVersion: process.versions.electron,
      nodeVersion: process.versions.node,
      ffmpegAvailable: probe.ffmpegAvailable,
      ffmpegPath: probe.ffmpegPath,
      hasNvidiaGpu: probe.hasNvidiaGpu,
      gpuName: probe.gpuName,
      streamPort: streamServer.getPort(),
    }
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

async function createMainWindow(): Promise<void> {
  await streamServer.start()

  mainWindow = new BrowserWindow({
    width: 1440,
    height: 920,
    minWidth: 1120,
    minHeight: 720,
    title: 'Nebula Studio · 电商带货桌面工作站',
    webPreferences: {
      preload: path.join(__dirname, '../preload/index.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: false,
    },
  })

  const devUrl = process.env.NEBULA_RENDERER_URL || 'http://localhost:28260'
  const builtIndex = path.resolve(__dirname, '../../../../ui/nebula-commerce/dist/index.html')

  if (process.env.NEBULA_USE_DIST === '1' && fs.existsSync(builtIndex)) {
    await mainWindow.loadFile(builtIndex)
  } else {
    try {
      await mainWindow.loadURL(devUrl)
    } catch {
      if (fs.existsSync(builtIndex)) {
        await mainWindow.loadFile(builtIndex)
      }
    }
  }
}

app.whenReady().then(async () => {
  registerIpcHandlers()
  await createMainWindow()

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) {
      void createMainWindow()
    }
  })
})

app.on('window-all-closed', () => {
  streamServer.stop()
  if (process.platform !== 'darwin') {
    app.quit()
  }
})
