import { get, post, put } from '../utils/request'
import { isMockMode } from './mock'

export type AiEffectiveSource = 'custom' | 'system' | 'none'
export type StorageMode = 'system' | 'qiniu' | 's3'
export type StorageEffectiveSource = 'qiniu' | 's3' | 'system' | 'inline'
export type SettingsSection = 'all' | 'llm' | 'image' | 'storage'
export type TestTarget = 'llm' | 'image' | 'storage'

export interface SystemDefaultsVO {
  llmAvailable: boolean
  llmProvider?: string | null
  llmBaseUrl?: string | null
  llmModel?: string | null
  imageAvailable: boolean
  imageProvider?: string | null
  imageBaseUrl?: string | null
  imageDefaultSize?: string | null
  storageAvailable: boolean
  storageBucket?: string | null
}

export interface ScribeAiSettingsVO {
  llmEnabled: boolean
  llmProvider?: string | null
  llmBaseUrl?: string | null
  llmHasApiKey: boolean
  llmApiKeyMask?: string | null
  llmModel?: string | null
  llmTemperature?: number | null
  llmMaxTokens?: number | null
  llmTimeoutMs?: number | null
  llmEffectiveSource: AiEffectiveSource

  imageEnabled: boolean
  imageProvider?: string | null
  imageBaseUrl?: string | null
  imageHasApiKey: boolean
  imageApiKeyMask?: string | null
  imageModel?: string | null
  imageDefaultSize?: string | null
  imageTimeoutMs?: number | null
  imageEffectiveSource: AiEffectiveSource

  storageMode: StorageMode
  storageEndpoint?: string | null
  storageRegion?: string | null
  storageBucket?: string | null
  storageHasAccessKey: boolean
  storageAccessKeyMask?: string | null
  storageHasSecretKey: boolean
  storageSecretKeyMask?: string | null
  storagePublicDomain?: string | null
  storagePathPrefix?: string | null
  storageEffectiveSource: StorageEffectiveSource

  systemDefaults?: SystemDefaultsVO | null
  updateTime?: string | null
}

export interface ScribeAiSettingsSaveRequest {
  llmEnabled?: boolean
  llmProvider?: string | null
  llmBaseUrl?: string | null
  llmApiKey?: string | null
  clearLlmApiKey?: boolean
  llmModel?: string | null
  llmTemperature?: number | null
  llmMaxTokens?: number | null
  llmTimeoutMs?: number | null

  imageEnabled?: boolean
  imageProvider?: string | null
  imageBaseUrl?: string | null
  imageApiKey?: string | null
  clearImageApiKey?: boolean
  imageModel?: string | null
  imageDefaultSize?: string | null
  imageTimeoutMs?: number | null

  storageMode?: StorageMode
  storageEndpoint?: string | null
  storageRegion?: string | null
  storageBucket?: string | null
  storageAccessKey?: string | null
  clearStorageAccessKey?: boolean
  storageSecretKey?: string | null
  clearStorageSecretKey?: boolean
  storagePublicDomain?: string | null
  storagePathPrefix?: string | null
}

export interface ScribeAiSettingsTestRequest extends ScribeAiSettingsSaveRequest {
  target: TestTarget
}

export interface ScribeAiTestResultVO {
  target: TestTarget
  ok: boolean
  latencyMs: number
  message: string
  detail?: string | null
}

const MOCK_STORAGE_KEY = 'nebula-scribe:mock-ai-settings'

const defaultMockSettings = (): ScribeAiSettingsVO => ({
  llmEnabled: false,
  llmProvider: 'openai',
  llmBaseUrl: '',
  llmHasApiKey: false,
  llmApiKeyMask: null,
  llmModel: '',
  llmTemperature: 0.7,
  llmMaxTokens: 4096,
  llmTimeoutMs: 120000,
  llmEffectiveSource: 'system',

  imageEnabled: false,
  imageProvider: 'rova',
  imageBaseUrl: '',
  imageHasApiKey: false,
  imageApiKeyMask: null,
  imageModel: '',
  imageDefaultSize: '1024x1792',
  imageTimeoutMs: 240000,
  imageEffectiveSource: 'system',

  storageMode: 'system',
  storageEndpoint: '',
  storageRegion: 'z0',
  storageBucket: '',
  storageHasAccessKey: false,
  storageAccessKeyMask: null,
  storageHasSecretKey: false,
  storageSecretKeyMask: null,
  storagePublicDomain: '',
  storagePathPrefix: 'scribe',
  storageEffectiveSource: 'system',

  systemDefaults: {
    llmAvailable: true,
    llmProvider: 'openai',
    llmBaseUrl: 'https://www.geek2api.com/v1',
    llmModel: 'gpt-4o-mini',
    imageAvailable: true,
    imageProvider: 'rova',
    imageBaseUrl: 'https://api.rova.chat/v1',
    imageDefaultSize: '1024x1792',
    storageAvailable: true,
    storageBucket: 'public',
  },
  updateTime: null,
})

const maskSecret = (raw: string): string => {
  const s = raw.trim()
  if (s.length <= 8) return `${s.slice(0, 2)}****`
  return `${s.slice(0, 4)}****${s.slice(-4)}`
}

const loadMockSettings = (): ScribeAiSettingsVO => {
  try {
    const raw = localStorage.getItem(MOCK_STORAGE_KEY)
    if (raw) {
      return { ...defaultMockSettings(), ...(JSON.parse(raw) as Partial<ScribeAiSettingsVO>) }
    }
  } catch {
    // ignore
  }
  return defaultMockSettings()
}

const persistMockSettings = (next: ScribeAiSettingsVO) => {
  try {
    localStorage.setItem(MOCK_STORAGE_KEY, JSON.stringify(next))
  } catch {
    // ignore
  }
}

export async function fetchAiSettings(): Promise<ScribeAiSettingsVO> {
  if (isMockMode.value) {
    return loadMockSettings()
  }
  return get<ScribeAiSettingsVO>('/scribe/settings/ai')
}

export async function saveAiSettings(req: ScribeAiSettingsSaveRequest): Promise<ScribeAiSettingsVO> {
  if (isMockMode.value) {
    const cur = loadMockSettings()
    const next: ScribeAiSettingsVO = { ...cur }
    if (req.llmEnabled !== undefined) next.llmEnabled = req.llmEnabled
    if (req.llmProvider !== undefined) next.llmProvider = req.llmProvider
    if (req.llmBaseUrl !== undefined) next.llmBaseUrl = req.llmBaseUrl
    if (req.clearLlmApiKey) {
      next.llmHasApiKey = false
      next.llmApiKeyMask = null
    } else if (req.llmApiKey?.trim()) {
      next.llmHasApiKey = true
      next.llmApiKeyMask = maskSecret(req.llmApiKey)
    }
    if (req.llmModel !== undefined) next.llmModel = req.llmModel
    if (req.llmTemperature !== undefined) next.llmTemperature = req.llmTemperature
    if (req.llmMaxTokens !== undefined) next.llmMaxTokens = req.llmMaxTokens
    if (req.llmTimeoutMs !== undefined) next.llmTimeoutMs = req.llmTimeoutMs
    next.llmEffectiveSource = next.llmEnabled && next.llmHasApiKey ? 'custom' : 'system'

    if (req.imageEnabled !== undefined) next.imageEnabled = req.imageEnabled
    if (req.imageProvider !== undefined) next.imageProvider = req.imageProvider
    if (req.imageBaseUrl !== undefined) next.imageBaseUrl = req.imageBaseUrl
    if (req.clearImageApiKey) {
      next.imageHasApiKey = false
      next.imageApiKeyMask = null
    } else if (req.imageApiKey?.trim()) {
      next.imageHasApiKey = true
      next.imageApiKeyMask = maskSecret(req.imageApiKey)
    }
    if (req.imageModel !== undefined) next.imageModel = req.imageModel
    if (req.imageDefaultSize !== undefined) next.imageDefaultSize = req.imageDefaultSize
    if (req.imageTimeoutMs !== undefined) next.imageTimeoutMs = req.imageTimeoutMs
    next.imageEffectiveSource = next.imageEnabled && next.imageHasApiKey ? 'custom' : 'system'

    if (req.storageMode !== undefined) next.storageMode = req.storageMode
    if (req.storageEndpoint !== undefined) next.storageEndpoint = req.storageEndpoint
    if (req.storageRegion !== undefined) next.storageRegion = req.storageRegion
    if (req.storageBucket !== undefined) next.storageBucket = req.storageBucket
    if (req.clearStorageAccessKey) {
      next.storageHasAccessKey = false
      next.storageAccessKeyMask = null
    } else if (req.storageAccessKey?.trim()) {
      next.storageHasAccessKey = true
      next.storageAccessKeyMask = maskSecret(req.storageAccessKey)
    }
    if (req.clearStorageSecretKey) {
      next.storageHasSecretKey = false
      next.storageSecretKeyMask = null
    } else if (req.storageSecretKey?.trim()) {
      next.storageHasSecretKey = true
      next.storageSecretKeyMask = maskSecret(req.storageSecretKey)
    }
    if (req.storagePublicDomain !== undefined) next.storagePublicDomain = req.storagePublicDomain
    if (req.storagePathPrefix !== undefined) next.storagePathPrefix = req.storagePathPrefix
    next.storageEffectiveSource = next.storageMode === 'system' ? 'system' : next.storageMode
    next.updateTime = new Date().toISOString()
    persistMockSettings(next)
    return next
  }
  return put<ScribeAiSettingsVO>('/scribe/settings/ai', req)
}

export async function resetAiSettings(section: SettingsSection = 'all'): Promise<ScribeAiSettingsVO> {
  if (isMockMode.value) {
    const def = defaultMockSettings()
    if (section === 'all') {
      persistMockSettings(def)
      return def
    }
    const cur = loadMockSettings()
    if (section === 'llm') {
      Object.assign(cur, {
        llmEnabled: false,
        llmProvider: 'openai',
        llmBaseUrl: '',
        llmHasApiKey: false,
        llmApiKeyMask: null,
        llmModel: '',
        llmTemperature: 0.7,
        llmMaxTokens: 4096,
        llmTimeoutMs: 120000,
        llmEffectiveSource: 'system',
      })
    } else if (section === 'image') {
      Object.assign(cur, {
        imageEnabled: false,
        imageProvider: 'rova',
        imageBaseUrl: '',
        imageHasApiKey: false,
        imageApiKeyMask: null,
        imageModel: '',
        imageDefaultSize: '1024x1792',
        imageTimeoutMs: 240000,
        imageEffectiveSource: 'system',
      })
    } else if (section === 'storage') {
      Object.assign(cur, {
        storageMode: 'system',
        storageEndpoint: '',
        storageRegion: 'z0',
        storageBucket: '',
        storageHasAccessKey: false,
        storageAccessKeyMask: null,
        storageHasSecretKey: false,
        storageSecretKeyMask: null,
        storagePublicDomain: '',
        storagePathPrefix: 'scribe',
        storageEffectiveSource: 'system',
      })
    }
    persistMockSettings(cur)
    return cur
  }
  return post<ScribeAiSettingsVO>('/scribe/settings/ai/reset', null, {
    params: { section },
  })
}

export async function testAiSettings(req: ScribeAiSettingsTestRequest): Promise<ScribeAiTestResultVO> {
  if (isMockMode.value) {
    return {
      target: req.target,
      ok: true,
      latencyMs: 128,
      message: 'Mock 模式模拟连通成功（切换为真实后端即可发起真实网络探活）',
      detail: `target=${req.target}`,
    }
  }
  return post<ScribeAiTestResultVO>('/scribe/settings/ai/test', req, {
    timeout: 60_000,
  })
}
