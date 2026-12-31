import { getCurrentScope, onScopeDispose, toValue, watch, type MaybeRefOrGetter } from 'vue'
import type { WebMcpToolDefinition, WebMcpToolScope } from '../types/webmcp'
import { registerWebMcpTool } from '../webmcp/registry'

export interface UseWebMcpToolOptions {
  /** 工具作用域，页面内默认 'page' */
  scope?: WebMcpToolScope
  /** 自定义作用域标签（如 '写作台编辑页'） */
  scopeLabel?: string
  /** 是否启用注册，支持 Ref / Computed / Getter，切换时自动挂载与卸载 */
  enabled?: MaybeRefOrGetter<boolean>
}

/**
 * Vue 3 Composable：将单个 WebMCP 工具绑定到当前组件 / EffectScope 生命周期。
 *
 * - 进入页面或 `enabled` 变为 `true` 时自动注册到 `document.modelContext`（兼容 `navigator.modelContext`）；
 * - 离开页面、组件卸载或 `enabled` 变为 `false` 时自动通过 `AbortController` 注销，防止脏工具残留。
 */
export const useWebMcpTool = <TArgs extends Record<string, unknown> = Record<string, unknown>>(
  definition: WebMcpToolDefinition<TArgs>,
  options: UseWebMcpToolOptions = {},
): { unregister: () => void } => {
  let cleanup: (() => void) | null = null

  const sync = (active: boolean) => {
    if (active && !cleanup) {
      cleanup = registerWebMcpTool(definition, {
        scope: options.scope ?? 'page',
        scopeLabel: options.scopeLabel,
      })
    } else if (!active && cleanup) {
      cleanup()
      cleanup = null
    }
  }

  const stopWatch = watch(
    () => (options.enabled === undefined ? true : Boolean(toValue(options.enabled))),
    (active) => sync(active),
    { immediate: true },
  )

  const unregister = () => {
    stopWatch()
    sync(false)
  }

  if (getCurrentScope()) {
    onScopeDispose(unregister)
  }

  return { unregister }
}

/**
 * 批量注册多个页面级 WebMCP 工具，统一随当前组件生命周期自动注册与卸载。
 */
export const useWebMcpTools = (
  definitions: ReadonlyArray<WebMcpToolDefinition<any>>,
  options: UseWebMcpToolOptions = {},
): { unregisterAll: () => void } => {
  const handles = definitions.map((def) => useWebMcpTool(def, options))
  return {
    unregisterAll: () => {
      handles.forEach((h) => h.unregister())
    },
  }
}
