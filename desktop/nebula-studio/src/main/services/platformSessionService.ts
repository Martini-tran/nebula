import { BrowserWindow, session } from 'electron'
import type { AccountSessionSummary, OpenAccountWindowRequest } from '../../shared/types'

const PLATFORM_URLS: Record<string, string> = {
  douyin: 'https://creator.douyin.com/',
  xiaohongshu: 'https://creator.xiaohongshu.com/',
  wechat_channels: 'https://channels.weixin.qq.com/',
  kuaishou: 'https://cp.kuaishou.com/',
  bilibili: 'https://member.bilibili.com/',
  tiktok: 'https://seller.tiktokglobalshop.com/',
}

/**
 * 多账号隔离浏览器窗口管理器：
 * 每个店铺/达人账号分配独立 persist partition，Cookie、localStorage 与代理完全隔离；
 * 登录扫码与风控验证由人工在内置窗口完成，确保账号安全。
 */
export class PlatformSessionService {
  private readonly windows = new Map<string, BrowserWindow>()
  private readonly registry = new Map<string, AccountSessionSummary>()

  async openAccountWindow(req: OpenAccountWindowRequest): Promise<AccountSessionSummary> {
    const safeId = req.accountId.replace(/[^a-zA-Z0-9_-]/g, '_')
    const partition = `persist:ecom_${safeId}`

    const existing = this.windows.get(safeId)
    if (existing && !existing.isDestroyed()) {
      existing.focus()
      return this.registry.get(safeId)!
    }

    const ses = session.fromPartition(partition)
    if (req.proxyRules && req.proxyRules.trim()) {
      await ses.setProxy({ proxyRules: req.proxyRules.trim() })
    }

    const targetUrl = req.platform === 'custom' && req.customUrl
      ? req.customUrl
      : (PLATFORM_URLS[req.platform] || PLATFORM_URLS.douyin)

    const win = new BrowserWindow({
      width: 1280,
      height: 840,
      title: `Nebula 隔离账号窗口 · ${req.accountName} (${req.platform})`,
      webPreferences: {
        partition,
        contextIsolation: true,
        nodeIntegration: false,
      },
    })

    const summary: AccountSessionSummary = {
      accountId: safeId,
      accountName: req.accountName,
      platform: req.platform,
      partition,
      isOpen: true,
    }

    this.windows.set(safeId, win)
    this.registry.set(safeId, summary)

    win.on('closed', () => {
      this.windows.delete(safeId)
      const prev = this.registry.get(safeId)
      if (prev) {
        prev.isOpen = false
      }
    })

    await win.loadURL(targetUrl)
    return summary
  }

  listAccounts(): AccountSessionSummary[] {
    return Array.from(this.registry.values()).map((item) => ({ ...item }))
  }
}
