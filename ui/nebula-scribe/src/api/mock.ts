import { ref } from 'vue'

/**
 * mock 开关与工具。
 *
 * 支持两种控制方式：
 * 1. 页面右上角 / 登录页的「无后端 Mock」开关（持久化在 localStorage）：
 *    开启后所有模块（含登录、作品、章节、设定库、对话、AI）全部走本地假数据，无需启动任何后端。
 * 2. 未开启全量 Mock 时，回退到 .env 的 VITE_USE_MOCK 与 VITE_REAL_MODULES 配置。
 */

const MOCK_STORAGE_KEY = 'nebula-scribe:mock-mode'
export const MOCK_TOKEN = 'mock-local-token'

export const USE_MOCK = import.meta.env.VITE_USE_MOCK !== 'false'

/** 已接通后端的模块，即使全局开着 mock 也走真实接口（逗号分隔，如 works,lore）。 */
const REAL_MODULES = new Set(
  (import.meta.env.VITE_REAL_MODULES ?? '')
    .split(',')
    .map((item: string) => item.trim())
    .filter(Boolean),
)

const readStoredMockMode = (): boolean => {
  if (typeof window === 'undefined') return false
  try {
    return localStorage.getItem(MOCK_STORAGE_KEY) === 'on'
  } catch {
    return false
  }
}

/** 运行时「无后端全量 Mock」开关（响应式，供顶栏/登录页开关组件绑定） */
export const isMockMode = ref<boolean>(readStoredMockMode())

export const setMockMode = (enabled: boolean) => {
  isMockMode.value = enabled
  if (typeof window === 'undefined') return
  try {
    localStorage.setItem(MOCK_STORAGE_KEY, enabled ? 'on' : 'off')
  } catch {
    // 隐私模式等场景忽略存储异常
  }
}

/** 按模块动态判断是否使用 mock：开启「无后端 Mock」时全部模块一律走本地假数据。 */
export const useMockFor = (module: string) => {
  if (isMockMode.value) return true
  if (module === 'auth') return false
  return USE_MOCK && !REAL_MODULES.has(module)
}

/** 模拟网络时延，让加载态在开发期也能被看到。 */
export const delay = <T>(data: T, ms = 260): Promise<T> =>
  new Promise((resolve) => setTimeout(() => resolve(data), ms))

/** 内存分页，供 mock 列表接口复用。 */
export const paginate = <T>(records: T[], pageNum = 1, pageSize = 12) => {
  const current = Math.max(1, pageNum)
  const size = Math.max(1, pageSize)
  const start = (current - 1) * size
  return {
    records: records.slice(start, start + size),
    total: records.length,
    current,
    size,
    pages: Math.max(1, Math.ceil(records.length / size)),
  }
}
