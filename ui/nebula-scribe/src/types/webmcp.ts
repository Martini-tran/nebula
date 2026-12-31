/**
 * W3C / Chrome WebMCP（Web Model Context Protocol）类型定义。
 *
 * 兼容两代浏览器挂载点：
 * - 最新标准（Chrome 150+ / W3C Draft）：`document.modelContext.registerTool(tool, { signal })`
 * - 早期预览版（Chrome 146~149 / Polyfill）：`navigator.modelContext.registerTool(tool, { signal })`
 */

export type WebMcpJsonSchemaType = 'string' | 'number' | 'integer' | 'boolean' | 'object' | 'array' | 'null'

export interface WebMcpJsonSchema {
  type?: WebMcpJsonSchemaType | readonly WebMcpJsonSchemaType[]
  description?: string
  enum?: readonly (string | number | boolean)[]
  default?: unknown
  minimum?: number
  maximum?: number
  minLength?: number
  maxLength?: number
  items?: WebMcpJsonSchema
  properties?: Readonly<Record<string, WebMcpJsonSchema>>
  required?: readonly string[]
  additionalProperties?: boolean | WebMcpJsonSchema
}

/** 面向浏览器 AI Agent 的行为与安全提示（对齐 MCP / WebMCP 规范） */
export interface WebMcpToolAnnotations {
  /** 只读工具，不产生写副作用 */
  readOnlyHint?: boolean
  /** 可能造成不可逆破坏（Scribe 默认不暴露删除类工具） */
  destructiveHint?: boolean
  /** 重复调用相同参数是否幂等 */
  idempotentHint?: boolean
  /** 是否与外部不可信世界交互 */
  openWorldHint?: boolean
}

/** 浏览器在执行工具时传入的客户端上下文（用于请求人类二次确认等） */
export interface WebMcpModelContextClient {
  requestUserInteraction?: <T = unknown>(callback: () => Promise<T> | T) => Promise<T>
}

export interface WebMcpTextContent {
  type: 'text'
  text: string
}

export interface WebMcpToolResult {
  content: WebMcpTextContent[]
  isError?: boolean
  structuredContent?: Record<string, unknown>
}

export interface WebMcpToolDefinition<TArgs extends Record<string, unknown> = Record<string, unknown>> {
  /** 工具唯一标识（建议 snake_case，例如 scribe_list_works） */
  name: string
  /** 人类可读标题 */
  title?: string
  /** 给 AI 模型的自然语言用途说明 */
  description: string
  /** 入参 JSON Schema（顶层通常为 type: 'object'） */
  inputSchema: WebMcpJsonSchema
  /** 行为注解 */
  annotations?: WebMcpToolAnnotations
  /** 执行器：运行在当前页面上下文，直接复用登录态与页面状态 */
  execute: (
    args: TArgs,
    client?: WebMcpModelContextClient,
  ) => Promise<WebMcpToolResult | unknown> | WebMcpToolResult | unknown
}

export interface WebMcpRegisterOptions {
  signal?: AbortSignal
}

export interface WebMcpToolEvent extends Event {
  readonly toolName?: string
}

/** 浏览器原生 ModelContext 接口 */
export interface WebMcpModelContext {
  registerTool: <TArgs extends Record<string, unknown> = Record<string, unknown>>(
    tool: WebMcpToolDefinition<TArgs>,
    options?: WebMcpRegisterOptions,
  ) => Promise<void> | void
  /** 早期 Chrome 146~149 兼容注销方法 */
  unregisterTool?: (name: string) => Promise<void> | void
  /** SPA 路由切换后告知浏览器等待动态工具异步注册完成 */
  waitForToolsUntil?: (promise: Promise<unknown>) => void
  addEventListener?: (type: string, listener: (event: WebMcpToolEvent) => void) => void
  removeEventListener?: (type: string, listener: (event: WebMcpToolEvent) => void) => void
}

/** 当前运行环境检测到的 WebMCP 挂载表面 */
export type WebMcpSurface = 'document' | 'navigator' | 'unsupported'

/** Scribe 内部工具作用域标记（用于调试面板分组展示） */
export type WebMcpToolScope = 'global' | 'auth' | 'page'

export interface WebMcpRegisteredToolMeta {
  name: string
  title: string
  description: string
  scope: WebMcpToolScope
  scopeLabel: string
  inputSchema: WebMcpJsonSchema
  annotations: WebMcpToolAnnotations
  /** 是否已成功绑定到浏览器原生 modelContext */
  nativeBound: boolean
  registeredAt: string
}

export interface WebMcpInvocationLog {
  id: string
  toolName: string
  source: 'browser-agent' | 'local-inspector' | 'lifecycle-event'
  args: Record<string, unknown>
  ok: boolean
  durationMs: number
  summary: string
  timestamp: string
}

declare global {
  interface Document {
    modelContext?: WebMcpModelContext
  }

  interface Navigator {
    modelContext?: WebMcpModelContext
  }
}
