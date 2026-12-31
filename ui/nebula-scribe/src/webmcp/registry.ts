import { computed, readonly, ref } from 'vue'
import type {
  WebMcpInvocationLog,
  WebMcpModelContext,
  WebMcpModelContextClient,
  WebMcpRegisteredToolMeta,
  WebMcpSurface,
  WebMcpToolDefinition,
  WebMcpToolEvent,
  WebMcpToolResult,
  WebMcpToolScope,
} from '../types/webmcp'

/**
 * Nebula Scribe WebMCP 运行时注册中心：
 * 1. 自动探测 `document.modelContext`（Chrome 150+ 最新规范）并向下兼容 `navigator.modelContext`（Chrome 146~149）；
 * 2. 使用 `AbortController` 精确管控工具随组件/路由的注册与卸载；
 * 3. 在不支持原生 WebMCP 的浏览器中优雅降级，保留完整工具元数据与本地试跑调试能力。
 */

const ENABLED_STORAGE_KEY = 'nebula-scribe:webmcp-enabled:v1'
const MAX_LOGS = 40

interface InternalEntry {
  meta: WebMcpRegisteredToolMeta
  definition: WebMcpToolDefinition<Record<string, unknown>>
  controller: AbortController | null
}

const SCOPE_LABELS: Record<WebMcpToolScope, string> = {
  global: '全局可用',
  auth: '登录后业务',
  page: '当前页面上下文',
}

const readInitialEnabled = (): boolean => {
  if (typeof window === 'undefined') return true
  try {
    const raw = localStorage.getItem(ENABLED_STORAGE_KEY)
    return raw === null ? true : raw === '1'
  } catch {
    return true
  }
}

export const detectWebMcpSurface = (): WebMcpSurface => {
  if (typeof document !== 'undefined' && document.modelContext && typeof document.modelContext.registerTool === 'function') {
    return 'document'
  }
  if (typeof navigator !== 'undefined' && navigator.modelContext && typeof navigator.modelContext.registerTool === 'function') {
    return 'navigator'
  }
  return 'unsupported'
}

const getNativeModelContext = (): { surface: WebMcpSurface; ctx: WebMcpModelContext | null } => {
  const surface = detectWebMcpSurface()
  if (surface === 'document') return { surface, ctx: document.modelContext ?? null }
  if (surface === 'navigator') return { surface, ctx: navigator.modelContext ?? null }
  return { surface: 'unsupported', ctx: null }
}

const enabledRef = ref<boolean>(readInitialEnabled())
const surfaceRef = ref<WebMcpSurface>(detectWebMcpSurface())
const registryMap = new Map<string, InternalEntry>()
const toolsSnapshotRef = ref<WebMcpRegisteredToolMeta[]>([])
const logsRef = ref<WebMcpInvocationLog[]>([])

let lifecycleEventsBound = false

const syncSnapshot = () => {
  const order: Record<WebMcpToolScope, number> = { page: 0, auth: 1, global: 2 }
  toolsSnapshotRef.value = Array.from(registryMap.values())
    .map((entry) => ({ ...entry.meta }))
    .sort((a, b) => order[a.scope] - order[b.scope] || a.name.localeCompare(b.name))
}

const pushLog = (entry: Omit<WebMcpInvocationLog, 'id' | 'timestamp'>) => {
  const next: WebMcpInvocationLog = {
    ...entry,
    id: `wlog-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    timestamp: new Date().toISOString(),
  }
  logsRef.value = [next, ...logsRef.value].slice(0, MAX_LOGS)
}

/** 构造规范的成功返回载荷 */
export const webMcpOk = (
  data: unknown,
  summary?: string,
): WebMcpToolResult => {
  const payload =
    summary && data && typeof data === 'object' && !Array.isArray(data)
      ? { summary, ...(data as Record<string, unknown>) }
      : summary
        ? { summary, data }
        : data
  const text = typeof payload === 'string' ? payload : JSON.stringify(payload, null, 2)
  const structured =
    payload && typeof payload === 'object' && !Array.isArray(payload)
      ? (payload as Record<string, unknown>)
      : undefined
  return {
    content: [{ type: 'text', text }],
    ...(structured ? { structuredContent: structured } : {}),
  }
}

/** 构造规范的错误返回载荷 */
export const webMcpErr = (message: string, detail?: unknown): WebMcpToolResult => {
  const payload = detail !== undefined ? { error: message, detail } : { error: message }
  return {
    isError: true,
    content: [{ type: 'text', text: JSON.stringify(payload, null, 2) }],
  }
}

const normalizeToolResult = (raw: unknown): WebMcpToolResult => {
  if (raw && typeof raw === 'object' && Array.isArray((raw as WebMcpToolResult).content)) {
    return raw as WebMcpToolResult
  }
  return webMcpOk(raw)
}

const summarizeResult = (result: WebMcpToolResult): string => {
  const firstText = result.content.find((item) => item.type === 'text')?.text ?? ''
  const compact = firstText.replace(/\s+/g, ' ').trim()
  return compact.length > 160 ? `${compact.slice(0, 160)}…` : compact || (result.isError ? '执行失败' : '执行完成')
}

const bindNativeLifecycleEvents = (ctx: WebMcpModelContext | null) => {
  if (lifecycleEventsBound || !ctx || typeof ctx.addEventListener !== 'function') return
  lifecycleEventsBound = true
  try {
    ctx.addEventListener('toolactivated', (event: WebMcpToolEvent) => {
      pushLog({
        toolName: event.toolName ?? 'unknown',
        source: 'lifecycle-event',
        args: {},
        ok: true,
        durationMs: 0,
        summary: '浏览器 Agent 触发了工具激活事件（toolactivated）',
      })
    })
    ctx.addEventListener('toolcancel', (event: WebMcpToolEvent) => {
      pushLog({
        toolName: event.toolName ?? 'unknown',
        source: 'lifecycle-event',
        args: {},
        ok: false,
        durationMs: 0,
        summary: '浏览器 Agent 取消了工具执行（toolcancel）',
      })
    })
  } catch {
    // 部分早期实现可能尚未继承 EventTarget，静默跳过
  }
}

const detachNativeEntry = (name: string, entry: InternalEntry) => {
  if (entry.controller) {
    entry.controller.abort()
    entry.controller = null
  }
  const { ctx } = getNativeModelContext()
  if (ctx && typeof ctx.unregisterTool === 'function') {
    try {
      void Promise.resolve(ctx.unregisterTool(name)).catch(() => undefined)
    } catch {
      // ignore
    }
  }
  entry.meta.nativeBound = false
}

const attachNativeEntry = async (entry: InternalEntry): Promise<void> => {
  const { surface, ctx } = getNativeModelContext()
  surfaceRef.value = surface
  bindNativeLifecycleEvents(ctx)

  if (!enabledRef.value || !ctx) {
    entry.meta.nativeBound = false
    return
  }

  detachNativeEntry(entry.meta.name, entry)

  const controller = new AbortController()
  entry.controller = controller

  const nativeDef: WebMcpToolDefinition<Record<string, unknown>> = {
    name: entry.definition.name,
    title: entry.definition.title,
    description: entry.definition.description,
    inputSchema: entry.definition.inputSchema,
    annotations: entry.definition.annotations,
    execute: async (args, client) => executeWithTelemetry(entry, args ?? {}, 'browser-agent', client),
  }

  try {
    await Promise.resolve(ctx.registerTool(nativeDef, { signal: controller.signal }))
    // 若在异步等待期间已被卸载，则不再标记为绑定
    if (registryMap.get(entry.meta.name) === entry && !controller.signal.aborted) {
      entry.meta.nativeBound = true
    }
  } catch (error) {
    entry.meta.nativeBound = false
    const msg = error instanceof Error ? error.message : String(error)
    pushLog({
      toolName: entry.meta.name,
      source: 'lifecycle-event',
      args: {},
      ok: false,
      durationMs: 0,
      summary: `原生注册失败（已保留本地调试模式）：${msg}`,
    })
  }
  syncSnapshot()
}

const executeWithTelemetry = async (
  entry: InternalEntry,
  args: Record<string, unknown>,
  source: 'browser-agent' | 'local-inspector',
  client?: WebMcpModelContextClient,
): Promise<WebMcpToolResult> => {
  const startedAt = performance.now()
  try {
    const raw = await Promise.resolve(entry.definition.execute(args, client))
    const normalized = normalizeToolResult(raw)
    pushLog({
      toolName: entry.meta.name,
      source,
      args,
      ok: !normalized.isError,
      durationMs: Math.max(1, Math.round(performance.now() - startedAt)),
      summary: summarizeResult(normalized),
    })
    return normalized
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error)
    const errResult = webMcpErr(message)
    pushLog({
      toolName: entry.meta.name,
      source,
      args,
      ok: false,
      durationMs: Math.max(1, Math.round(performance.now() - startedAt)),
      summary: `调用异常：${message}`,
    })
    return errResult
  }
}

export interface RegisterWebMcpToolOptions {
  scope?: WebMcpToolScope
  scopeLabel?: string
}

/**
 * 向注册中心注册单个 WebMCP 工具，并返回注销清理函数。
 * 同名工具重复注册时会自动先卸载旧句柄再覆盖，防止热更新或路由重入泄漏。
 */
export const registerWebMcpTool = <TArgs extends Record<string, unknown> = Record<string, unknown>>(
  definition: WebMcpToolDefinition<TArgs>,
  options: RegisterWebMcpToolOptions = {},
): (() => void) => {
  const existing = registryMap.get(definition.name)
  if (existing) {
    detachNativeEntry(definition.name, existing)
    registryMap.delete(definition.name)
  }

  const scope = options.scope ?? 'page'
  const entry: InternalEntry = {
    meta: {
      name: definition.name,
      title: definition.title ?? definition.name,
      description: definition.description,
      scope,
      scopeLabel: options.scopeLabel ?? SCOPE_LABELS[scope],
      inputSchema: definition.inputSchema,
      annotations: definition.annotations ?? {},
      nativeBound: false,
      registeredAt: new Date().toISOString(),
    },
    definition: definition as unknown as WebMcpToolDefinition<Record<string, unknown>>,
    controller: null,
  }

  registryMap.set(definition.name, entry)
  syncSnapshot()
  void attachNativeEntry(entry)

  return () => {
    const current = registryMap.get(definition.name)
    if (current !== entry) return
    detachNativeEntry(definition.name, entry)
    registryMap.delete(definition.name)
    syncSnapshot()
  }
}

/** 在本地 WebMCP 调试面板中直接试跑指定工具（无需开启 Chrome Flag 也可联调） */
export const invokeWebMcpToolLocally = async (
  name: string,
  args: Record<string, unknown> = {},
): Promise<WebMcpToolResult> => {
  const entry = registryMap.get(name)
  if (!entry) {
    return webMcpErr(`未找到已注册的 WebMCP 工具：${name}`)
  }
  return executeWithTelemetry(entry, args, 'local-inspector')
}

/** 开启或暂停向浏览器原生 modelContext 暴露工具 */
export const setWebMcpEnabled = (enabled: boolean) => {
  enabledRef.value = enabled
  if (typeof window !== 'undefined') {
    try {
      localStorage.setItem(ENABLED_STORAGE_KEY, enabled ? '1' : '0')
    } catch {
      // ignore
    }
  }
  surfaceRef.value = detectWebMcpSurface()
  for (const [name, entry] of registryMap.entries()) {
    if (enabled) {
      void attachNativeEntry(entry)
    } else {
      detachNativeEntry(name, entry)
    }
  }
  syncSnapshot()
}

/** 清空调用日志 */
export const clearWebMcpLogs = () => {
  logsRef.value = []
}

/** 通知 Chrome WebMCP 等待 SPA 路由切换后的页面级工具完成挂载 */
export const notifyWebMcpRouteSettling = (promise: Promise<unknown>) => {
  const { ctx } = getNativeModelContext()
  if (enabledRef.value && ctx && typeof ctx.waitForToolsUntil === 'function') {
    try {
      ctx.waitForToolsUntil(promise)
    } catch {
      // ignore
    }
  }
}

/** 响应式只读状态，供调试面板与页面展示 */
export const useWebMcpState = () => {
  const surface = readonly(surfaceRef)
  const enabled = readonly(enabledRef)
  const supported = computed(() => surfaceRef.value !== 'unsupported')
  const tools = computed<readonly WebMcpRegisteredToolMeta[]>(() => toolsSnapshotRef.value)
  const logs = computed<readonly WebMcpInvocationLog[]>(() => logsRef.value)
  const nativeBoundCount = computed(() => toolsSnapshotRef.value.filter((t) => t.nativeBound).length)

  return {
    surface,
    enabled,
    supported,
    tools,
    logs,
    nativeBoundCount,
  }
}
