import { del, get, post, put } from '../utils/request'
import { delay, useMockFor } from './mock'

/**
 * 作者自助 SK（API Key）管理接口：/scribe/api-keys。
 * 复用后端 sys_api_key + Sa-Token Redis 缓存，仅允许签发 scribe:* 白名单范围。
 */
const BASE = '/scribe/api-keys'
const STORAGE_KEY = 'nebula-scribe:api-keys-mock:v1'

export interface ScribeApiKeyItem {
  id: string
  name: string
  keyMask: string
  scopes: string[]
  expireTime?: string | null
  expired: boolean
  status: number
  remark?: string | null
  createTime?: string | null
}

export interface ScribeApiKeyCreated extends ScribeApiKeyItem {
  apiKey: string
}

export interface ScribeApiKeyCreateRequest {
  name: string
  expireDays?: number | null
  scopes?: string[]
  remark?: string
}

export const SCRIBE_SCOPE_OPTIONS = [
  { value: 'scribe:read', label: '只读作品与记忆（scribe:read）' },
  { value: 'scribe:chapter:write', label: '写作与剧情上传（scribe:chapter:write）' },
  { value: 'scribe:lore:write', label: '设定、关系与记忆（scribe:lore:write）' },
  { value: 'scribe:drama:write', label: '定妆、分镜与发行（scribe:drama:write）' },
]

const isKeyMock = () => useMockFor('apiKeys')

const readMockList = (): ScribeApiKeyItem[] => {
  if (typeof window === 'undefined') return []
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (raw) {
      const parsed = JSON.parse(raw)
      if (Array.isArray(parsed)) return parsed as ScribeApiKeyItem[]
    }
  } catch {
    // ignore
  }
  const seed: ScribeApiKeyItem[] = [
    {
      id: '900001',
      name: '本地 Claude Code 写作机（示例）',
      keyMask: 'AK-demo****8f3a',
      scopes: ['scribe:read', 'scribe:chapter:write', 'scribe:lore:write', 'scribe:drama:write'],
      expireTime: null,
      expired: false,
      status: 1,
      remark: '用于本地生成剧情并上传到平台查看',
      createTime: new Date().toISOString(),
    },
  ]
  writeMockList(seed)
  return seed
}

const writeMockList = (list: ScribeApiKeyItem[]) => {
  if (typeof window === 'undefined') return
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(list))
  } catch {
    // ignore
  }
}

const randomHex = (len: number) => {
  const chars = 'abcdefghijklmnopqrstuvwxyz0123456789'
  let out = ''
  for (let i = 0; i < len; i++) {
    out += chars[Math.floor(Math.random() * chars.length)]
  }
  return out
}

/** 列出当前作者的全部写作台 SK */
export const fetchMyApiKeys = async (): Promise<ScribeApiKeyItem[]> => {
  if (isKeyMock()) {
    return delay(readMockList(), 90)
  }
  return get<ScribeApiKeyItem[]>(BASE)
}

/** 签发一把新的写作台 SK（仅当次返回明文 apiKey） */
export const createMyApiKey = async (
  body: ScribeApiKeyCreateRequest,
): Promise<ScribeApiKeyCreated> => {
  if (isKeyMock()) {
    const plain = `AK-${randomHex(28)}`
    const mask = `${plain.slice(0, 7)}****${plain.slice(-4)}`
    const expireTime = body.expireDays
      ? new Date(Date.now() + body.expireDays * 86_400_000).toISOString()
      : null
    const scopes =
      body.scopes && body.scopes.length > 0
        ? [...body.scopes]
        : SCRIBE_SCOPE_OPTIONS.map((o) => o.value)
    const item: ScribeApiKeyItem = {
      id: String(Date.now()),
      name: body.name.trim(),
      keyMask: mask,
      scopes,
      expireTime,
      expired: false,
      status: 1,
      remark: body.remark?.trim() || null,
      createTime: new Date().toISOString(),
    }
    const list = readMockList()
    list.unshift(item)
    writeMockList(list)
    return delay({ ...item, apiKey: plain }, 120)
  }
  return post<ScribeApiKeyCreated>(BASE, body)
}

/** 启用或禁用指定 SK */
export const updateMyApiKeyStatus = async (id: string, status: number): Promise<void> => {
  if (isKeyMock()) {
    const list = readMockList()
    const target = list.find((k) => k.id === id)
    if (target) {
      target.status = status
      writeMockList(list)
    }
    await delay(null, 80)
    return
  }
  await put(`${BASE}/${id}/status`, { status })
}

/** 吊销并删除指定 SK */
export const revokeMyApiKey = async (id: string): Promise<void> => {
  if (isKeyMock()) {
    const list = readMockList().filter((k) => k.id !== id)
    writeMockList(list)
    await delay(null, 80)
    return
  }
  await del(`${BASE}/${id}`)
}
