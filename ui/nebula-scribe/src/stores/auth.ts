import axios from 'axios'
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { AuthUser, LoginResult } from '../types/auth'

const TOKEN_STORAGE_KEY = 'nebula-scribe:token'
const USER_STORAGE_KEY = 'nebula-scribe:user'
const DEVICE_ID_STORAGE_KEY = 'nebula-scribe:device-id'
const TRUSTED_TOKEN_STORAGE_KEY = 'nebula-scribe:trusted-device-token'
const TRUSTED_EXPIRES_STORAGE_KEY = 'nebula-scribe:trusted-device-expires'

const generateDeviceId = (): string => {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `web-${crypto.randomUUID()}`
  }
  return `web-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`
}

const getOrCreateDeviceId = (): string => {
  if (typeof window === 'undefined') return 'server-device'
  try {
    const existing = localStorage.getItem(DEVICE_ID_STORAGE_KEY)
    if (existing) return existing
    const created = generateDeviceId()
    localStorage.setItem(DEVICE_ID_STORAGE_KEY, created)
    return created
  } catch {
    return generateDeviceId()
  }
}

const readToken = (): string => {
  if (typeof window === 'undefined') return ''
  try {
    return sessionStorage.getItem(TOKEN_STORAGE_KEY) || localStorage.getItem(TOKEN_STORAGE_KEY) || ''
  } catch {
    return ''
  }
}

const readUser = (): AuthUser | null => {
  if (typeof window === 'undefined') return null
  try {
    const raw = sessionStorage.getItem(USER_STORAGE_KEY) || localStorage.getItem(USER_STORAGE_KEY)
    return raw ? (JSON.parse(raw) as AuthUser) : null
  } catch {
    return null
  }
}

const readTrustedToken = (): string => {
  if (typeof window === 'undefined') return ''
  try {
    return localStorage.getItem(TRUSTED_TOKEN_STORAGE_KEY) || ''
  } catch {
    return ''
  }
}

const readTrustedExpiresAt = (): number | null => {
  if (typeof window === 'undefined') return null
  try {
    const raw = localStorage.getItem(TRUSTED_EXPIRES_STORAGE_KEY)
    if (!raw) return null
    const n = Number(raw)
    return Number.isFinite(n) ? n : null
  } catch {
    return null
  }
}

/**
 * 登录态与受信任设备存储：
 * - 勾选「信任此设备」时，会话令牌与 30 天设备信任凭证落 localStorage，关闭浏览器重开及会话到期后均可无感续登；
 * - 未勾选「信任此设备」时，仅落 sessionStorage（关闭标签/浏览器后失效），适合公共或临时设备。
 */
export const useAuthStore = defineStore('auth', () => {
  const token = ref(readToken())
  const user = ref<AuthUser | null>(readUser())
  const deviceId = ref(getOrCreateDeviceId())
  const trustedDeviceToken = ref(readTrustedToken())
  const trustedDeviceExpiresAt = ref<number | null>(readTrustedExpiresAt())

  const isLoggedIn = computed(() => Boolean(token.value))
  /** 页头展示名：昵称优先，没有就用用户名 */
  const displayName = computed(() => user.value?.nickname || user.value?.username || '')

  const isTrustedDevice = computed(() => {
    if (!trustedDeviceToken.value) return false
    if (trustedDeviceExpiresAt.value && Date.now() > trustedDeviceExpiresAt.value) {
      return false
    }
    return true
  })

  const canRestoreTrustedSession = computed(() => isTrustedDevice.value && Boolean(deviceId.value))

  const persistSession = (result: LoginResult, trustDevice: boolean) => {
    const authUser: AuthUser = {
      userId: result.userId,
      username: result.username,
      nickname: result.nickname,
    }
    token.value = result.tokenValue
    user.value = authUser

    if (typeof window === 'undefined') return
    try {
      if (trustDevice) {
        localStorage.setItem(TOKEN_STORAGE_KEY, result.tokenValue)
        localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(authUser))
        sessionStorage.removeItem(TOKEN_STORAGE_KEY)
        sessionStorage.removeItem(USER_STORAGE_KEY)
        if (result.trustedDeviceToken) {
          trustedDeviceToken.value = result.trustedDeviceToken
          localStorage.setItem(TRUSTED_TOKEN_STORAGE_KEY, result.trustedDeviceToken)
        }
        if (result.trustedDeviceExpiresAt) {
          trustedDeviceExpiresAt.value = result.trustedDeviceExpiresAt
          localStorage.setItem(TRUSTED_EXPIRES_STORAGE_KEY, String(result.trustedDeviceExpiresAt))
        }
      } else {
        sessionStorage.setItem(TOKEN_STORAGE_KEY, result.tokenValue)
        sessionStorage.setItem(USER_STORAGE_KEY, JSON.stringify(authUser))
        localStorage.removeItem(TOKEN_STORAGE_KEY)
        localStorage.removeItem(USER_STORAGE_KEY)
        trustedDeviceToken.value = ''
        trustedDeviceExpiresAt.value = null
        localStorage.removeItem(TRUSTED_TOKEN_STORAGE_KEY)
        localStorage.removeItem(TRUSTED_EXPIRES_STORAGE_KEY)
      }
    } catch {
      // 隐私模式下忽略存储异常
    }
  }

  const login = (result: LoginResult, trustDevice?: boolean) => {
    const trusted = trustDevice ?? Boolean(result.trustedDeviceToken)
    persistSession(result, trusted)
  }

  const clearTrustedDevice = () => {
    trustedDeviceToken.value = ''
    trustedDeviceExpiresAt.value = null
    if (typeof window === 'undefined') return
    try {
      localStorage.removeItem(TRUSTED_TOKEN_STORAGE_KEY)
      localStorage.removeItem(TRUSTED_EXPIRES_STORAGE_KEY)
    } catch {
      // ignore
    }
  }

  const logout = () => {
    token.value = ''
    user.value = null
    clearTrustedDevice()
    if (typeof window === 'undefined') return
    try {
      localStorage.removeItem(TOKEN_STORAGE_KEY)
      localStorage.removeItem(USER_STORAGE_KEY)
      sessionStorage.removeItem(TOKEN_STORAGE_KEY)
      sessionStorage.removeItem(USER_STORAGE_KEY)
    } catch {
      // ignore
    }
  }

  let restorePromise: Promise<boolean> | null = null

  /**
   * 尝试使用当前设备的 30 天信任凭证静默续签登录会话（多并发 401 时复用同一请求）。
   */
  const tryRestoreTrustedSession = async (): Promise<boolean> => {
    if (!canRestoreTrustedSession.value) {
      return false
    }
    if (restorePromise) {
      return restorePromise
    }
    restorePromise = (async () => {
      try {
        const resp = await axios.post<{ code: number; data: LoginResult | null }>(
          '/api/manager/auth/trusted-login',
          {
            deviceId: deviceId.value,
            trustedDeviceToken: trustedDeviceToken.value,
          },
          { timeout: 15000 },
        )
        const body = resp.data
        if (body && body.code === 200 && body.data?.tokenValue) {
          persistSession(body.data, true)
          return true
        }
        clearTrustedDevice()
        return false
      } catch {
        clearTrustedDevice()
        return false
      } finally {
        restorePromise = null
      }
    })()
    return restorePromise
  }

  return {
    token,
    user,
    deviceId,
    trustedDeviceToken,
    trustedDeviceExpiresAt,
    isLoggedIn,
    isTrustedDevice,
    canRestoreTrustedSession,
    displayName,
    login,
    logout,
    clearTrustedDevice,
    tryRestoreTrustedSession,
  }
})
