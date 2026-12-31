<script setup lang="ts">
/**
 * Chrome WebMCP（网页原生 MCP）状态监控与本地调试面板。
 * - 实时展示浏览器 `document.modelContext` / `navigator.modelContext` 支持状态与原生绑定数；
 * - 列出当前路由与登录态下动态挂载的全部客户端工具及 JSON Schema；
 * - 支持在任意浏览器中本地试跑任意工具，便于开发期联调与验收。
 */
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElCollapse,
  ElCollapseItem,
  ElDialog,
  ElInput,
  ElMessage,
  ElSwitch,
  ElTag,
} from 'element-plus'
import {
  clearWebMcpLogs,
  invokeWebMcpToolLocally,
  setWebMcpEnabled,
  useWebMcpState,
} from '../webmcp/registry'
import type { WebMcpJsonSchema, WebMcpRegisteredToolMeta } from '../types/webmcp'

const { surface, enabled, supported, tools, logs, nativeBoundCount } = useWebMcpState()

const expandedNames = ref<string[]>([])
const testDialogOpen = ref(false)
const activeTool = ref<WebMcpRegisteredToolMeta | null>(null)
const testArgsJson = ref('{}')
const testRunning = ref(false)
const testOutput = ref('')
const testIsError = ref(false)

const surfaceTag = computed(() => {
  if (surface.value === 'document') {
    return { type: 'success' as const, label: '已检测到 document.modelContext（最新规范）' }
  }
  if (surface.value === 'navigator') {
    return { type: 'warning' as const, label: '已检测到 navigator.modelContext（兼容模式）' }
  }
  return { type: 'info' as const, label: '当前浏览器未开启 WebMCP（本地调试模式）' }
})

const scopeTagType = (scope: WebMcpRegisteredToolMeta['scope']) => {
  if (scope === 'page') return 'warning'
  if (scope === 'auth') return 'success'
  return 'info'
}

const buildSampleArgs = (schema: WebMcpJsonSchema): Record<string, unknown> => {
  const props = schema.properties ?? {}
  const requiredSet = new Set(schema.required ?? [])
  const sample: Record<string, unknown> = {}
  for (const [key, prop] of Object.entries(props)) {
    if (!requiredSet.has(key) && Object.keys(props).length > 3) continue
    if (prop.enum && prop.enum.length > 0) {
      sample[key] = prop.enum[0]
    } else if (prop.type === 'boolean') {
      sample[key] = false
    } else if (prop.type === 'integer' || prop.type === 'number') {
      sample[key] = prop.minimum ?? 1
    } else if (prop.type === 'array') {
      sample[key] = []
    } else {
      sample[key] = ''
    }
  }
  return sample
}

const openTester = (tool: WebMcpRegisteredToolMeta) => {
  activeTool.value = tool
  testArgsJson.value = JSON.stringify(buildSampleArgs(tool.inputSchema), null, 2)
  testOutput.value = ''
  testIsError.value = false
  testDialogOpen.value = true
}

const runLocalTest = async () => {
  if (!activeTool.value) return
  let parsed: Record<string, unknown>
  try {
    const raw = testArgsJson.value.trim() ? JSON.parse(testArgsJson.value) : {}
    if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
      ElMessage.warning('入参必须是 JSON 对象，例如 {}')
      return
    }
    parsed = raw as Record<string, unknown>
  } catch {
    ElMessage.error('JSON 格式解析失败，请检查引号与逗号')
    return
  }

  testRunning.value = true
  try {
    const result = await invokeWebMcpToolLocally(activeTool.value.name, parsed)
    testIsError.value = Boolean(result.isError)
    testOutput.value = result.content.map((c) => c.text).join('\n')
  } finally {
    testRunning.value = false
  }
}

const onToggleEnabled = (val: string | number | boolean) => {
  const next = Boolean(val)
  setWebMcpEnabled(next)
  ElMessage.success(next ? '已开启 Chrome WebMCP 工具暴露' : '已暂停向浏览器暴露 WebMCP 工具')
}

const copyFlagUrl = async () => {
  try {
    await navigator.clipboard.writeText('chrome://flags/#enable-webmcp-testing')
    ElMessage.success('已复制 Chrome 实验开关地址')
  } catch {
    ElMessage.warning('请手动复制：chrome://flags/#enable-webmcp-testing')
  }
}

const formatTime = (iso: string) => iso.slice(11, 19)
</script>

<template>
  <section class="webmcp-panel" aria-label="Chrome WebMCP 浏览器原生接入">
    <div class="webmcp-panel__head">
      <div>
        <div class="webmcp-panel__badges">
          <ElTag :type="surfaceTag.type" effect="light" size="small">
            {{ surfaceTag.label }}
          </ElTag>
          <ElTag type="primary" effect="plain" size="small">
            已注册 {{ tools.length }} 个客户端工具
          </ElTag>
          <ElTag v-if="supported" type="success" effect="plain" size="small">
            原生绑定 {{ nativeBoundCount }} / {{ tools.length }}
          </ElTag>
        </div>
        <h2>Chrome WebMCP（谷歌网页版 MCP）</h2>
        <p class="webmcp-panel__sub">
          基于 W3C / Chrome WebMCP 标准，网页直接通过 <code>document.modelContext.registerTool()</code> 向浏览器内置 AI 助手暴露结构化工具，共享当前登录态与页面上下文，无需额外配置 AK 密钥。
        </p>
      </div>

      <div class="webmcp-panel__controls">
        <span class="webmcp-panel__switch-label">原生暴露开关</span>
        <ElSwitch :model-value="enabled" @update:model-value="onToggleEnabled" />
      </div>
    </div>

    <ElAlert
      v-if="!supported"
      type="info"
      show-icon
      :closable="false"
      class="webmcp-panel__alert"
    >
      <template #title>
        如何在 Chrome 中启用原生 WebMCP 支持
      </template>
      <div class="webmcp-flag-tip">
        <span>
          使用支持 WebMCP 的 Chrome（146+ / Canary / Dev）打开
          <code>chrome://flags/#enable-webmcp-testing</code>
          并设为 Enabled 重启浏览器，即可配合 Gemini in Chrome 或 Model Context Tool Inspector 扩展自动发现本页工具。当前浏览器仍可使用下方「本地试跑」直接验证所有工具。
        </span>
        <ElButton size="small" plain @click="copyFlagUrl">
          <Icon icon="lucide:copy" class="btn-icon" />
          复制 Flag 地址
        </ElButton>
      </div>
    </ElAlert>

    <!-- 已挂载工具清单 -->
    <div class="webmcp-block">
      <div class="webmcp-block__head">
        <h3>当前页面已挂载工具（{{ tools.length }}）</h3>
        <span class="webmcp-block__hint">
          进入「写作台」或「我的作品」等业务页时，会自动追加页面专属工具并在离开时按 AbortSignal 自动卸载。
        </span>
      </div>

      <ElCollapse v-model="expandedNames" class="webmcp-collapse">
        <ElCollapseItem v-for="tool in tools" :key="tool.name" :name="tool.name">
          <template #title>
            <div class="webmcp-row">
              <code class="webmcp-row__name">{{ tool.name }}</code>
              <span class="webmcp-row__title">{{ tool.title }}</span>
              <div class="webmcp-row__tags">
                <ElTag :type="scopeTagType(tool.scope)" size="small" effect="light">
                  {{ tool.scopeLabel }}
                </ElTag>
                <ElTag v-if="tool.annotations.readOnlyHint" type="info" size="small" effect="plain">
                  只读
                </ElTag>
                <ElTag v-if="tool.nativeBound" type="success" size="small" effect="plain">
                  原生已绑定
                </ElTag>
              </div>
            </div>
          </template>

          <div class="webmcp-detail">
            <div class="webmcp-detail__top">
              <p class="webmcp-detail__desc">{{ tool.description }}</p>
              <ElButton type="primary" size="small" plain @click="openTester(tool)">
                <Icon icon="lucide:play" class="btn-icon" />
                本地试跑
              </ElButton>
            </div>
            <pre class="webmcp-code"><code>{{ JSON.stringify(tool.inputSchema, null, 2) }}</code></pre>
          </div>
        </ElCollapseItem>
      </ElCollapse>
    </div>

    <!-- 最近调用日志 -->
    <div v-if="logs.length > 0" class="webmcp-block">
      <div class="webmcp-block__head">
        <h3>最近调用记录（{{ logs.length }}）</h3>
        <ElButton size="small" text type="info" @click="clearWebMcpLogs">清空日志</ElButton>
      </div>
      <div class="webmcp-logs">
        <div v-for="log in logs.slice(0, 8)" :key="log.id" class="webmcp-log-item">
          <span class="webmcp-log-item__time">{{ formatTime(log.timestamp) }}</span>
          <ElTag :type="log.ok ? 'success' : 'danger'" size="small" effect="light">
            {{ log.ok ? '成功' : '失败' }}
          </ElTag>
          <ElTag size="small" effect="plain" type="info">
            {{ log.source === 'browser-agent' ? 'Chrome Agent' : log.source === 'local-inspector' ? '本地试跑' : '事件' }}
          </ElTag>
          <code class="webmcp-log-item__name">{{ log.toolName }}</code>
          <span class="webmcp-log-item__dur">{{ log.durationMs }}ms</span>
          <span class="webmcp-log-item__summary">{{ log.summary }}</span>
        </div>
      </div>
    </div>

    <!-- 本地试跑弹窗 -->
    <ElDialog
      v-model="testDialogOpen"
      :title="activeTool ? `本地试跑 · ${activeTool.name}` : '本地试跑'"
      width="620px"
    >
      <div v-if="activeTool" class="tester">
        <p class="tester__desc">{{ activeTool.description }}</p>
        <label class="tester__label">入参 JSON</label>
        <ElInput
          v-model="testArgsJson"
          type="textarea"
          :rows="6"
          placeholder="{}"
          class="tester__input"
        />

        <div v-if="testOutput" class="tester__result">
          <div class="tester__result-head">
            <span>返回结果</span>
            <ElTag :type="testIsError ? 'danger' : 'success'" size="small" effect="light">
              {{ testIsError ? 'isError: true' : '执行成功' }}
            </ElTag>
          </div>
          <pre class="webmcp-code webmcp-code--tall"><code>{{ testOutput }}</code></pre>
        </div>
      </div>

      <template #footer>
        <ElButton @click="testDialogOpen = false">关闭</ElButton>
        <ElButton type="primary" :loading="testRunning" @click="runLocalTest">
          <Icon icon="lucide:play" class="btn-icon" />
          执行工具
        </ElButton>
      </template>
    </ElDialog>
  </section>
</template>

<style scoped lang="scss">
.webmcp-panel {
  padding: 1.35rem 1.45rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  display: flex;
  flex-direction: column;
  gap: 1.15rem;
}

.webmcp-panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
}

.webmcp-panel__badges {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
  margin-bottom: 0.5rem;
}

.webmcp-panel__head h2 {
  margin: 0 0 0.35rem;
  font-size: 1.15rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.webmcp-panel__sub {
  margin: 0;
  max-width: 48rem;
  font-size: 0.88rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.webmcp-panel__sub code,
.webmcp-flag-tip code {
  padding: 0.08rem 0.35rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  color: var(--color-text-primary);
  font-family: var(--font-mono);
  font-size: 0.82em;
}

.webmcp-panel__controls {
  display: inline-flex;
  align-items: center;
  gap: 0.55rem;
}

.webmcp-panel__switch-label {
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}

.webmcp-flag-tip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
  font-size: 0.83rem;
  line-height: 1.55;
}

.webmcp-block {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.webmcp-block__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
}

.webmcp-block__head h3 {
  margin: 0;
  font-size: 0.96rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.webmcp-block__hint {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.webmcp-row {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  flex-wrap: wrap;
  width: 100%;
  padding-right: 0.5rem;
}

.webmcp-row__name {
  font-family: var(--font-mono);
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--color-brand);
}

.webmcp-row__title {
  font-size: 0.86rem;
  color: var(--color-text-primary);
}

.webmcp-row__tags {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
}

.webmcp-detail {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.webmcp-detail__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.75rem;
}

.webmcp-detail__desc {
  margin: 0;
  font-size: 0.85rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.webmcp-code {
  margin: 0;
  padding: 0.75rem 0.9rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  font-family: var(--font-mono);
  font-size: 0.78rem;
  line-height: 1.55;
  color: var(--color-text-primary);
  overflow-x: auto;
  max-height: 15rem;
}

.webmcp-code--tall {
  max-height: 20rem;
}

.webmcp-logs {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.webmcp-log-item {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
  padding: 0.45rem 0.7rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  font-size: 0.8rem;
}

.webmcp-log-item__time,
.webmcp-log-item__dur {
  font-family: var(--font-mono);
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.webmcp-log-item__name {
  font-family: var(--font-mono);
  color: var(--color-text-primary);
  font-weight: 600;
}

.webmcp-log-item__summary {
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1 1 12rem;
}

.tester {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.tester__desc {
  margin: 0;
  font-size: 0.86rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.tester__label {
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.tester__result {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.tester__result-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.btn-icon {
  width: 0.88rem;
  height: 0.88rem;
  margin-right: 0.3rem;
}
</style>
