<script setup lang="ts">
/**
 * 免登录公开 MCP 接入指南页（/mcp-guide）：
 * 采用 Read + Operate 开发者文档双栏布局（左侧清晰阅读流 + 右侧粘性目录与实时状态），
 * 支持按场景裁剪（full / writing / drama）、本地 SK 预览渲染、6 种客户端一键复制与列对齐实时工具目录。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElCollapse,
  ElCollapseItem,
  ElInput,
  ElMessage,
  ElSegmented,
  ElTabPane,
  ElTabs,
  ElTag,
} from 'element-plus'
import { fetchMcpCatalog } from '../../api/mcp'
import { useAuthStore } from '../../stores/auth'
import WebMcpPanel from '../../components/WebMcpPanel.vue'
import type { McpCatalog, McpProfile, McpToolGroup, McpToolMeta } from '../../types/mcp'

const router = useRouter()
const authStore = useAuthStore()

const loading = ref(true)
const isLiveCatalog = ref(false)
const catalog = ref<McpCatalog | null>(null)

/** 仅在浏览器本地替换配置示例中的占位密钥，不上传、不持久化 */
const previewApiKey = ref('')
const activeProfile = ref<McpProfile>('full')
const activeClientTab = ref<'prompt' | 'claude' | 'codex' | 'antigravity' | 'json' | 'curl'>('prompt')
const searchKeyword = ref('')
const kindFilter = ref<'all' | 'read' | 'add' | 'change'>('all')
const activeGroupId = ref<string>('all')
/** 默认收起全部工具详情，保持目录紧凑可扫读 */
const expandedTools = ref<string[]>([])
const activeSection = ref<string>('sec-params')

const tocItems = [
  { id: 'sec-params', label: '连接参数与场景' },
  { id: 'sec-clients', label: '客户端接入配置' },
  { id: 'sec-workflow', label: '推荐创作流' },
  { id: 'sec-catalog', label: '实时工具目录' },
  { id: 'sec-webmcp', label: '浏览器 WebMCP' },
]

const profileOptions: Array<{ label: string; value: McpProfile }> = [
  { label: '全量模式', value: 'full' },
  { label: '纯小说写作 · 省 Token', value: 'writing' },
  { label: '短剧制片', value: 'drama' },
]

const profileHint = computed(() => {
  if (activeProfile.value === 'writing') {
    return '仅暴露灵感池、作品章节、四层记忆与世界观工具，首轮 Context 体积直降约 62%。'
  }
  if (activeProfile.value === 'drama') {
    return '聚焦剧本读取、视觉定妆、分镜双提示词、站内生图与多平台发行工具。'
  }
  return '暴露全部已注册能力组，适合同时进行小说创作与短剧视频制作。'
})

const kindOptions = [
  { label: '全部', value: 'all' },
  { label: '只读', value: 'read' },
  { label: '新增', value: 'add' },
  { label: '修改', value: 'change' },
]

const origin = computed(() => {
  if (typeof window === 'undefined') return 'https://scribe.orccode.com'
  return window.location.origin
})

const profileQuery = computed(() =>
  activeProfile.value === 'full' ? '' : `?profile=${activeProfile.value}`,
)

const mcpEndpoint = computed(() => `${origin.value}/api/scribe/mcp${profileQuery.value}`)
const catalogEndpoint = computed(() => `${origin.value}/api/scribe/mcp/catalog${profileQuery.value}`)
const markdownSpecUrl = computed(() => `${origin.value}/mcp.md${profileQuery.value}`)
const llmsIndexUrl = computed(() => `${origin.value}/llms.txt${profileQuery.value}`)
const guidePageUrl = computed(() => `${origin.value}/mcp-guide`)

const effectiveKey = computed(() => {
  const trimmed = previewApiKey.value.trim()
  return trimmed || 'AK-你的API密钥'
})

const hasCustomKey = computed(() => Boolean(previewApiKey.value.trim()))

const paramRows = computed(() => [
  {
    label: 'Streamable HTTP 端点',
    hint: 'POST / GET / DELETE',
    value: mcpEndpoint.value,
    copyLabel: ' MCP 端点',
  },
  {
    label: '鉴权请求头',
    hint: 'HTTP Header',
    value: `apikey: ${effectiveKey.value}`,
    copyLabel: '鉴权请求头',
  },
  {
    label: '纯文本规格文档',
    hint: '零 JS 直读',
    value: markdownSpecUrl.value,
    copyLabel: ' mcp.md 地址',
  },
  {
    label: '实时工具目录 JSON',
    hint: '免鉴权公开',
    value: catalogEndpoint.value,
    copyLabel: '目录接口地址',
  },
])

const aiAutoConnectPrompt = computed(() => {
  const keyLine = hasCustomKey.value
    ? `- 我的 API Key：${effectiveKey.value}（请直接写入请求头 apikey）`
    : `- 如果尚未提供 API Key，请先向我索取以 AK- 开头的个人密钥（可在 ${origin.value}/mcp 登录后一键新建）`

  return [
    `请帮我把 Nebula Scribe 写作台接入到你当前的 MCP 配置中：`,
    ``,
    `1. 接入规范文档（机器可读）：${markdownSpecUrl.value}`,
    `2. 实时工具目录 JSON（免登录）：${catalogEndpoint.value}`,
    `3. MCP Streamable HTTP 端点：${mcpEndpoint.value}`,
    `4. 传输协议：Streamable HTTP（POST / GET / DELETE，无状态 JSON-RPC 2.0）`,
    `5. 鉴权请求头：apikey: ${effectiveKey.value}`,
    keyLine,
    ``,
    `接入要求：`,
    `- 名称统一使用 nebula-scribe，按你当前客户端格式（Claude Code / Codex TOML / Antigravity JSON / Cursor JSON）写入配置；`,
    `- 配置完成后，执行一次 initialize 与 tools/list 或调用 list_works 验证连通性，并告诉我已挂载的工具数量${catalog.value?.totalTools ? `（预期 ${catalog.value.totalTools} 个工具）` : ''}。`,
  ].join('\n')
})

const claudeCliSnippet = computed(
  () =>
    `claude mcp add -s user --transport http nebula-scribe \\\n  "${mcpEndpoint.value}" \\\n  --header "apikey: ${effectiveKey.value}"`,
)

const claudeJsonSnippet = computed(() =>
  JSON.stringify(
    {
      mcpServers: {
        'nebula-scribe': {
          type: 'http',
          url: mcpEndpoint.value,
          headers: {
            apikey: effectiveKey.value,
          },
        },
      },
    },
    null,
    2,
  ),
)

const codexTomlSnippet = computed(
  () =>
    `# 文件路径：~/.codex/config.toml\n[mcp_servers.nebula-scribe]\nurl = "${mcpEndpoint.value}"\nhttp_headers = { apikey = "${effectiveKey.value}" }`,
)

const antigravityJsonSnippet = computed(() =>
  JSON.stringify(
    {
      mcpServers: {
        'nebula-scribe': {
          serverUrl: mcpEndpoint.value,
          headers: {
            apikey: effectiveKey.value,
          },
        },
      },
    },
    null,
    2,
  ),
)

const genericJsonSnippet = computed(() =>
  JSON.stringify(
    {
      mcpServers: {
        'nebula-scribe': {
          url: mcpEndpoint.value,
          headers: {
            apikey: effectiveKey.value,
          },
        },
      },
    },
    null,
    2,
  ),
)

const curlVerifySnippet = computed(
  () =>
    `# 1. 免登录拉取全部工具目录\ncurl -sS "${catalogEndpoint.value}"\n\n# 2. 验证 MCP 握手（initialize）\ncurl -sS -X POST "${mcpEndpoint.value}" \\\n  -H "Content-Type: application/json" \\\n  -H "Accept: application/json, text/event-stream" \\\n  -H "apikey: ${effectiveKey.value}" \\\n  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"verify","version":"1.0.0"}}}'\n\n# 3. 列出已挂载工具${catalog.value?.totalTools ? `（预期返回 ${catalog.value.totalTools} 个工具）` : ''}\ncurl -sS -X POST "${mcpEndpoint.value}" \\\n  -H "Content-Type: application/json" \\\n  -H "Accept: application/json, text/event-stream" \\\n  -H "apikey: ${effectiveKey.value}" \\\n  -d '{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}'\n\n# 4. 一步流式上传本地分镜图片或大视频（≤100MB）并绑定镜头 Take\ncurl -sS -X POST "${origin.value}/api/scribe/media/works/<WORK_ID>/episodes/<EPISODE_ID>/shots/<SHOT_ID>/takes/upload" \\\n  -H "apikey: ${effectiveKey.value}" \\\n  -F "file=@shot01.mp4" \\\n  -F "label=Take 02 · Kling 2.1" \\\n  -F "model=Kling 2.1" \\\n  -F "select=true"`,
)

const workflowSteps = [
  {
    step: '01',
    title: '签发个人 API Key',
    desc: '登录写作台后在「MCP 接入」页新建以 AK- 开头的个人密钥，数据按作者账号严格隔离。',
    tools: ['POST /scribe/api-keys'],
  },
  {
    step: '02',
    title: '让 AI 自动写入配置',
    desc: '选择适合的场景模式（纯写小说推荐 ?profile=writing），把接入指令发给 AI 完成握手自检。',
    tools: ['initialize', 'tools/list'],
  },
  {
    step: '03',
    title: '灵感孵化与长篇连载',
    desc: '随手记脑洞并用四层记忆维护一致性，改章带 revision 防覆盖，写完回写 L0~L2 记忆。',
    tools: ['save_idea', 'save_chapter', 'save_work_memory'],
  },
  {
    step: '04',
    title: '视觉定妆与分镜出图',
    desc: '锁定画风圣经与角色定妆主图，逐镜生成一致化首帧并通过 includePreview=true 多模态选图。',
    tools: ['generate_casting_image', 'generate_storyboard_keyframe'],
  },
]

const groups = computed<McpToolGroup[]>(() => catalog.value?.groups ?? [])

const filteredGroups = computed<McpToolGroup[]>(() => {
  const kw = searchKeyword.value.trim().toLowerCase()
  return groups.value
    .filter((g) => activeGroupId.value === 'all' || g.groupId === activeGroupId.value)
    .map((g) => ({
      ...g,
      tools: g.tools.filter((tool) => {
        if (kindFilter.value !== 'all' && tool.kind !== kindFilter.value) return false
        if (!kw) return true
        return (
          tool.name.toLowerCase().includes(kw) ||
          tool.title.toLowerCase().includes(kw) ||
          tool.description.toLowerCase().includes(kw) ||
          tool.plannedScope.toLowerCase().includes(kw)
        )
      }),
    }))
    .filter((g) => g.tools.length > 0)
})

const matchedToolNames = computed(() =>
  filteredGroups.value.flatMap((g) => g.tools.map((t) => t.name)),
)

const matchedToolCount = computed(() => matchedToolNames.value.length)

const allExpanded = computed(
  () =>
    matchedToolNames.value.length > 0 &&
    matchedToolNames.value.every((name) => expandedTools.value.includes(name)),
)

const toggleExpandAll = () => {
  if (allExpanded.value) {
    expandedTools.value = []
  } else {
    expandedTools.value = [...matchedToolNames.value]
  }
}

const kindTagType = (kind: McpToolMeta['kind']) => {
  if (kind === 'read') return 'info'
  if (kind === 'add') return 'success'
  return 'warning'
}

const formatSchema = (schema: McpToolMeta['inputSchema']) => JSON.stringify(schema ?? {}, null, 2)

const copyText = async (text: string, label: string) => {
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success(`已复制${label}`)
  } catch {
    ElMessage.warning('浏览器限制了剪贴板访问，请手动选中复制')
  }
}

const goConsole = () => {
  if (authStore.isLoggedIn) {
    router.push('/mcp')
  } else {
    router.push({ name: 'login', query: { redirect: '/mcp' } })
  }
}

const openUrl = (url: string) => {
  window.open(url, '_blank', 'noopener')
}

const scrollToSection = (id: string) => {
  activeSection.value = id
  const el = document.getElementById(id)
  if (el) {
    el.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }
}

const loadCatalogForProfile = async (profile: McpProfile) => {
  loading.value = true
  try {
    const res = await fetchMcpCatalog(profile)
    catalog.value = res.catalog
    isLiveCatalog.value = res.live
    activeGroupId.value = 'all'
    expandedTools.value = []
  } finally {
    loading.value = false
  }
}

const handleScroll = () => {
  const offset = 120
  let current = tocItems[0]!.id
  for (const item of tocItems) {
    const el = document.getElementById(item.id)
    if (el && el.getBoundingClientRect().top <= offset) {
      current = item.id
    }
  }
  activeSection.value = current
}

onMounted(() => {
  void loadCatalogForProfile(activeProfile.value)
  window.addEventListener('scroll', handleScroll, { passive: true })
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', handleScroll)
})

watch(activeProfile, (next) => {
  void loadCatalogForProfile(next)
})
</script>

<template>
  <article
    class="mcp-guide"
    :data-mcp-endpoint="mcpEndpoint"
    :data-mcp-catalog="catalogEndpoint"
    :data-mcp-markdown="markdownSpecUrl"
    data-mcp-transport="streamable-http"
    data-mcp-auth-header="apikey"
  >
    <!-- 极简文档首屏（无冗余标签堆砌） -->
    <header class="guide-hero">
      <div class="guide-container">
        <div class="guide-hero__main">
          <div class="guide-hero__status">
            <span :class="['status-dot', { 'status-dot--live': isLiveCatalog }]" />
            <span v-if="catalog?.totalTools">
              实时同步 · {{ groups.length }} 组 {{ catalog.totalTools }} 个意图级工具 · Streamable HTTP
            </span>
            <span v-else>正在同步实时工具目录 · Streamable HTTP</span>
          </div>

          <h1 class="guide-hero__title">接入 Nebula Scribe MCP</h1>
          <p class="guide-hero__lead">
            免登录公开接入规格。把本页或机器可读文档
            <code>/mcp.md</code>
            发给 Claude Code、Codex、Antigravity 或 Cursor，AI 读取后即可自动完成配置并接管灵感孵化、长篇连载与短剧制片流程。
          </p>

          <div class="guide-hero__actions">
            <ElButton type="primary" size="large" @click="copyText(aiAutoConnectPrompt, ' AI 自动接入指令')">
              <Icon icon="lucide:sparkles" class="btn-icon" />
              复制 AI 自动接入指令
            </ElButton>
            <ElButton size="large" plain @click="openUrl(markdownSpecUrl)">
              <Icon icon="lucide:file-code-2" class="btn-icon" />
              查看 mcp.md
            </ElButton>
            <ElButton size="large" text @click="goConsole">
              <Icon icon="lucide:key-round" class="btn-icon" />
              {{ authStore.isLoggedIn ? '管理 API Key' : '登录签发 API Key' }}
            </ElButton>
          </div>
        </div>
      </div>
    </header>

    <!-- 文档主体：左侧清晰阅读流 + 右侧粘性导览 -->
    <div class="guide-container guide-layout">
      <div class="guide-main">
        <!-- 1. 连接参数与场景配置 -->
        <section id="sec-params" class="doc-section">
          <div class="doc-section__head">
            <h2>连接参数与场景裁剪</h2>
            <p>
              所有端点经统一网关暴露，凭个人 <code>apikey</code> 请求头完成作者隔离。纯写小说建议切换至
              <code>writing</code> 模式大幅减少每轮 Token 消耗。
            </p>
          </div>

          <!-- 一体化控制栏：场景裁剪 + 本地 SK 预览 -->
          <div class="config-strip">
            <div class="config-strip__profile">
              <span class="config-strip__label">工具集场景</span>
              <ElSegmented v-model="activeProfile" :options="profileOptions" size="small" />
            </div>

            <div class="config-strip__key">
              <ElInput
                v-model="previewApiKey"
                size="small"
                placeholder="临时填入 AK-xxxx 预览即拷即用配置（仅本地替换，不上传）"
                clearable
                show-password
              >
                <template #prefix>
                  <Icon icon="lucide:key-round" class="input-icon" />
                </template>
              </ElInput>
            </div>
          </div>
          <p class="config-strip__hint">{{ profileHint }}</p>

          <!-- 干净的键值参数表（取代嵌套灰盒子） -->
          <div class="kv-table">
            <div v-for="row in paramRows" :key="row.label" class="kv-row">
              <div class="kv-row__key">
                <span class="kv-row__label">{{ row.label }}</span>
                <span class="kv-row__hint">{{ row.hint }}</span>
              </div>
              <code class="kv-row__value">{{ row.value }}</code>
              <ElButton
                size="small"
                text
                type="primary"
                class="kv-row__copy"
                @click="copyText(row.value, row.copyLabel)"
              >
                <Icon icon="lucide:copy" class="btn-icon" />
                复制
              </ElButton>
            </div>
          </div>
        </section>

        <!-- 2. 客户端接入配置（AI 自动指令 + 5 种客户端统一收纳） -->
        <section id="sec-clients" class="doc-section">
          <div class="doc-section__head">
            <h2>客户端接入配置</h2>
            <p>
              推荐直接复制「AI 自动接入」发给助手自动配置，也可按需选用对应客户端的配置文件或 cURL 自检命令。
            </p>
          </div>

          <ElTabs v-model="activeClientTab" class="doc-tabs">
            <ElTabPane label="AI 自动接入（推荐）" name="prompt">
              <div class="code-shell">
                <div class="code-shell__bar">
                  <span>发送给任意 AI 助手即可自动读取 {{ guidePageUrl }} 并完成接入</span>
                  <ElButton
                    size="small"
                    text
                    type="primary"
                    @click="copyText(aiAutoConnectPrompt, ' AI 自动接入指令')"
                  >
                    <Icon icon="lucide:copy" class="btn-icon" />
                    复制指令
                  </ElButton>
                </div>
                <pre class="code-shell__body"><code>{{ aiAutoConnectPrompt }}</code></pre>
              </div>
            </ElTabPane>

            <ElTabPane label="Claude Code" name="claude">
              <div class="code-stack">
                <div class="code-shell">
                  <div class="code-shell__bar">
                    <span>CLI 一键添加（写入用户级配置）</span>
                    <ElButton
                      size="small"
                      text
                      type="primary"
                      @click="copyText(claudeCliSnippet, ' Claude Code 命令')"
                    >
                      <Icon icon="lucide:copy" class="btn-icon" />
                      复制
                    </ElButton>
                  </div>
                  <pre class="code-shell__body"><code>{{ claudeCliSnippet }}</code></pre>
                </div>

                <div class="code-shell">
                  <div class="code-shell__bar">
                    <span>项目级配置 <code>.mcp.json</code></span>
                    <ElButton
                      size="small"
                      text
                      type="primary"
                      @click="copyText(claudeJsonSnippet, ' .mcp.json 配置')"
                    >
                      <Icon icon="lucide:copy" class="btn-icon" />
                      复制
                    </ElButton>
                  </div>
                  <pre class="code-shell__body"><code>{{ claudeJsonSnippet }}</code></pre>
                </div>
              </div>
            </ElTabPane>

            <ElTabPane label="Codex CLI" name="codex">
              <div class="code-shell">
                <div class="code-shell__bar">
                  <span>追加至 <code>~/.codex/config.toml</code></span>
                  <ElButton
                    size="small"
                    text
                    type="primary"
                    @click="copyText(codexTomlSnippet, ' Codex TOML 配置')"
                  >
                    <Icon icon="lucide:copy" class="btn-icon" />
                    复制
                  </ElButton>
                </div>
                <pre class="code-shell__body"><code>{{ codexTomlSnippet }}</code></pre>
              </div>
            </ElTabPane>

            <ElTabPane label="Antigravity" name="antigravity">
              <div class="code-shell">
                <div class="code-shell__bar">
                  <span>写入 <code>~/.gemini/config/mcp_config.json</code>（字段为 <code>serverUrl</code>）</span>
                  <ElButton
                    size="small"
                    text
                    type="primary"
                    @click="copyText(antigravityJsonSnippet, ' Antigravity 配置')"
                  >
                    <Icon icon="lucide:copy" class="btn-icon" />
                    复制
                  </ElButton>
                </div>
                <pre class="code-shell__body"><code>{{ antigravityJsonSnippet }}</code></pre>
              </div>
            </ElTabPane>

            <ElTabPane label="Cursor / JSON" name="json">
              <div class="code-shell">
                <div class="code-shell__bar">
                  <span>适用于 <code>.cursor/mcp.json</code> 及通用 Streamable HTTP 客户端</span>
                  <ElButton
                    size="small"
                    text
                    type="primary"
                    @click="copyText(genericJsonSnippet, '通用 JSON 配置')"
                  >
                    <Icon icon="lucide:copy" class="btn-icon" />
                    复制
                  </ElButton>
                </div>
                <pre class="code-shell__body"><code>{{ genericJsonSnippet }}</code></pre>
              </div>
            </ElTabPane>

            <ElTabPane label="cURL 自检" name="curl">
              <div class="code-shell">
                <div class="code-shell__bar">
                  <span>依次验证目录拉取、<code>initialize</code> 握手、<code>tools/list</code> 与大视频流式上传</span>
                  <ElButton
                    size="small"
                    text
                    type="primary"
                    @click="copyText(curlVerifySnippet, ' cURL 自检命令')"
                  >
                    <Icon icon="lucide:copy" class="btn-icon" />
                    复制
                  </ElButton>
                </div>
                <pre class="code-shell__body"><code>{{ curlVerifySnippet }}</code></pre>
              </div>
            </ElTabPane>
          </ElTabs>
        </section>

        <!-- 3. 推荐创作流（无套娃卡片，细顶线步进排版） -->
        <section id="sec-workflow" class="doc-section">
          <div class="doc-section__head">
            <h2>推荐创作与制片调用顺序</h2>
            <p>按「建连 → 灵感与记忆 → 锁定定妆 → 逐镜出图」推进，减少吃书与返工。</p>
          </div>

          <ol class="step-list">
            <li v-for="item in workflowSteps" :key="item.step" class="step-item">
              <span class="step-item__num">{{ item.step }}</span>
              <div class="step-item__content">
                <h3>{{ item.title }}</h3>
                <p>{{ item.desc }}</p>
                <div class="step-item__tools">
                  <code v-for="tool in item.tools" :key="tool">{{ tool }}</code>
                </div>
              </div>
            </li>
          </ol>

          <ElAlert
            class="workflow-alert"
            type="info"
            :closable="false"
            show-icon
            title="生图并发建议：调用 generate_casting_image / generate_storyboard_keyframe 时逐张串行执行（每张约 20~50 秒），避免同时并发触发上游限流。"
          />
        </section>

        <!-- 4. 实时工具目录（严格列对齐 + 默认收起） -->
        <section id="sec-catalog" class="doc-section">
          <div class="doc-section__head doc-section__head--row">
            <div>
              <h2>
                实时工具目录
                <span class="head-count">{{ matchedToolCount }} / {{ catalog?.totalTools ?? 0 }}</span>
              </h2>
              <p>{{ catalog?.authSummary ?? '凭个人 API Key 即可调用当前场景下的全部工具，数据按作者严格隔离。' }}</p>
            </div>
            <ElButton
              v-if="matchedToolCount > 0"
              size="small"
              plain
              @click="toggleExpandAll"
            >
              {{ allExpanded ? '全部收起' : '展开全部 Schema' }}
            </ElButton>
          </div>

          <!-- 紧凑筛选条 -->
          <div class="catalog-controls">
            <div class="group-bar">
              <button
                type="button"
                :class="['group-pill', { 'group-pill--active': activeGroupId === 'all' }]"
                @click="activeGroupId = 'all'"
              >
                全部 <span>{{ catalog?.totalTools ?? 0 }}</span>
              </button>
              <button
                v-for="g in groups"
                :key="g.groupId"
                type="button"
                :class="['group-pill', { 'group-pill--active': activeGroupId === g.groupId }]"
                @click="activeGroupId = g.groupId"
              >
                {{ g.groupName }} <span>{{ g.tools.length }}</span>
              </button>
            </div>

            <div class="filter-bar">
              <ElSegmented v-model="kindFilter" :options="kindOptions" size="small" />
              <ElInput
                v-model="searchKeyword"
                class="filter-bar__search"
                size="small"
                clearable
                placeholder="筛选工具名、描述或 Scope…"
              >
                <template #prefix>
                  <Icon icon="lucide:search" class="input-icon" />
                </template>
              </ElInput>
            </div>
          </div>

          <div v-if="loading" class="catalog-empty">正在同步写作台 MCP 实时目录……</div>
          <div v-else-if="filteredGroups.length === 0" class="catalog-empty">
            没有匹配当前筛选条件的工具，试试切换场景模式或清空搜索词。
          </div>

          <div v-else class="catalog-groups">
            <div v-for="group in filteredGroups" :key="group.groupId" class="tool-group">
              <div class="tool-group__head">
                <h3>
                  {{ group.groupName }}
                  <span class="tool-group__id">{{ group.groupId }}</span>
                </h3>
                <p>{{ group.description }}</p>
              </div>

              <ElCollapse v-model="expandedTools" class="tool-collapse">
                <ElCollapseItem v-for="tool in group.tools" :key="tool.name" :name="tool.name">
                  <template #title>
                    <div class="tool-row">
                      <code class="tool-row__name">{{ tool.name }}</code>
                      <span class="tool-row__title">{{ tool.title }}</span>
                      <div class="tool-row__badges">
                        <ElTag v-if="tool.destructiveHint" type="danger" size="small" effect="plain">
                          覆写/删除
                        </ElTag>
                        <ElTag v-if="tool.openWorldHint" type="warning" size="small" effect="plain">
                          外部计费
                        </ElTag>
                        <ElTag :type="kindTagType(tool.kind)" size="small" effect="light">
                          {{ tool.kindLabel }}
                        </ElTag>
                      </div>
                    </div>
                  </template>

                  <div class="tool-detail">
                    <p class="tool-detail__desc">{{ tool.description }}</p>

                    <div class="tool-detail__meta">
                      <span>预留 Scope：<code>{{ tool.plannedScope }}</code></span>
                      <span v-if="tool.safetyNote" class="tool-detail__safety">
                        <Icon icon="lucide:shield-alert" />
                        {{ tool.safetyNote }}
                      </span>
                    </div>

                    <div class="code-shell">
                      <div class="code-shell__bar">
                        <span>入参 JSON Schema</span>
                        <ElButton
                          size="small"
                          text
                          type="primary"
                          @click="copyText(formatSchema(tool.inputSchema), ` ${tool.name} Schema`)"
                        >
                          <Icon icon="lucide:copy" class="btn-icon" />
                          复制 Schema
                        </ElButton>
                      </div>
                      <pre class="code-shell__body code-shell__body--schema"><code>{{ formatSchema(tool.inputSchema) }}</code></pre>
                    </div>
                  </div>
                </ElCollapseItem>
              </ElCollapse>
            </div>
          </div>
        </section>

        <!-- 5. 浏览器原生 WebMCP（置于文档末尾，不打断主接入流） -->
        <section id="sec-webmcp" class="doc-section">
          <div class="doc-section__head">
            <h2>浏览器原生 WebMCP（实验特性）</h2>
            <p>除标准 Streamable HTTP 接入外，页面同时兼容 Chrome WebMCP，可供浏览器内置 AI 直接调用页面能力。</p>
          </div>
          <WebMcpPanel />
        </section>
      </div>

      <!-- 右侧粘性导览栏 -->
      <aside class="guide-toc" aria-label="本页目录">
        <div class="toc-sticky">
          <div class="toc-title">本页目录</div>
          <nav class="toc-nav">
            <button
              v-for="item in tocItems"
              :key="item.id"
              type="button"
              :class="['toc-link', { 'toc-link--active': activeSection === item.id }]"
              @click="scrollToSection(item.id)"
            >
              {{ item.label }}
            </button>
          </nav>

          <div class="toc-meta">
            <div class="toc-meta__row">
              <span>当前场景</span>
              <strong>{{ activeProfile }}</strong>
            </div>
            <div class="toc-meta__row">
              <span>工具数量</span>
              <strong>{{ catalog?.totalTools ?? '—' }} 个</strong>
            </div>
            <div class="toc-meta__row">
              <span>能力分组</span>
              <strong>{{ groups.length || '—' }} 组</strong>
            </div>
          </div>

          <div class="toc-links">
            <button type="button" class="toc-ext" @click="openUrl(markdownSpecUrl)">
              <Icon icon="lucide:file-text" />
              <span>打开 mcp.md</span>
              <Icon icon="lucide:arrow-up-right" class="toc-ext__arrow" />
            </button>
            <button type="button" class="toc-ext" @click="openUrl(llmsIndexUrl)">
              <Icon icon="lucide:bot" />
              <span>打开 llms.txt</span>
              <Icon icon="lucide:arrow-up-right" class="toc-ext__arrow" />
            </button>
            <button type="button" class="toc-ext" @click="openUrl(catalogEndpoint)">
              <Icon icon="lucide:braces" />
              <span>实时 catalog JSON</span>
              <Icon icon="lucide:arrow-up-right" class="toc-ext__arrow" />
            </button>
          </div>
        </div>
      </aside>
    </div>
  </article>
</template>

<style scoped lang="scss">
.mcp-guide {
  padding-bottom: 5rem;
  color: var(--color-text-primary);
}

.guide-container {
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: 0 var(--space-page-x);
}

/* ── 首屏 ── */
.guide-hero {
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  padding: 2.75rem 0 2.5rem;
}

.guide-hero__main {
  max-width: 48rem;
}

.guide-hero__status {
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
  margin-bottom: 0.9rem;
  font-size: 0.82rem;
  font-weight: 500;
  color: var(--color-text-secondary);
}

.status-dot {
  width: 0.48rem;
  height: 0.48rem;
  border-radius: 50%;
  background: var(--color-warning);
  flex-shrink: 0;
}

.status-dot--live {
  background: var(--color-success);
}

.guide-hero__title {
  margin: 0 0 0.75rem;
  font-family: var(--font-serif);
  font-size: clamp(1.9rem, 3vw, 2.5rem);
  font-weight: 700;
  line-height: 1.2;
  letter-spacing: -0.02em;
  color: var(--color-text-primary);
}

.guide-hero__lead {
  max-width: 44rem;
  margin: 0 0 1.5rem;
  font-size: 0.98rem;
  line-height: 1.75;
  color: var(--color-text-secondary);
}

.guide-hero__lead code {
  padding: 0.1rem 0.38rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  color: var(--color-text-primary);
  font-family: var(--font-mono);
  font-size: 0.86em;
}

.guide-hero__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.65rem;
}

.btn-icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.35rem;
}

.input-icon {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-text-secondary);
}

/* ── 主体双栏文档布局 ── */
.guide-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 15rem;
  gap: 3rem;
  padding-top: 2.5rem;
  align-items: start;
}

.guide-main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3.25rem;
}

/* ── 章节节奏 ── */
.doc-section {
  scroll-margin-top: 5.5rem;
  padding-top: 2.5rem;
  border-top: 1px solid var(--color-border);
}

.doc-section:first-child {
  padding-top: 0;
  border-top: 0;
}

.doc-section__head {
  margin-bottom: 1.25rem;
}

.doc-section__head--row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
}

.doc-section__head h2 {
  margin: 0 0 0.35rem;
  font-family: var(--font-serif);
  font-size: 1.32rem;
  font-weight: 700;
  letter-spacing: -0.015em;
  color: var(--color-text-primary);
  display: inline-flex;
  align-items: baseline;
  gap: 0.6rem;
}

.head-count {
  font-family: var(--font-mono);
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.doc-section__head p {
  margin: 0;
  max-width: 46rem;
  font-size: 0.9rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

.doc-section__head p code {
  padding: 0.08rem 0.34rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  color: var(--color-text-primary);
  font-family: var(--font-mono);
  font-size: 0.85em;
}

/* ── 一体化控制栏（场景裁剪 + SK 预览） ── */
.config-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
  padding: 0.75rem 0.9rem;
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
}

.config-strip__profile {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  flex-wrap: wrap;
}

.config-strip__label {
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.config-strip__key {
  flex: 1 1 17rem;
  max-width: 24rem;
}

.config-strip__hint {
  margin: 0.55rem 0 1.1rem;
  font-size: 0.82rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
}

/* ── 键值参数表 ── */
.kv-table {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  overflow: hidden;
}

.kv-row {
  display: grid;
  grid-template-columns: 12.5rem minmax(0, 1fr) auto;
  align-items: center;
  gap: 1rem;
  padding: 0.8rem 1rem;
  border-top: 1px solid var(--color-border);
}

.kv-row:first-child {
  border-top: 0;
}

.kv-row__key {
  display: flex;
  flex-direction: column;
  gap: 0.1rem;
}

.kv-row__label {
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.kv-row__hint {
  font-size: 0.73rem;
  color: var(--color-text-secondary);
}

.kv-row__value {
  font-family: var(--font-mono);
  font-size: 0.84rem;
  color: var(--color-text-primary);
  word-break: break-all;
}

.kv-row__copy {
  flex-shrink: 0;
}

/* ── 统一代码块壳 ── */
.code-stack {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.code-shell {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  overflow: hidden;
}

.code-shell__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.5rem 0.95rem;
  background: var(--color-bg-soft);
  border-bottom: 1px solid var(--color-border);
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.code-shell__bar code {
  padding: 0.06rem 0.3rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  color: var(--color-text-primary);
  font-family: var(--font-mono);
  font-size: 0.88em;
}

.code-shell__body {
  margin: 0;
  padding: 1rem 1.1rem;
  background: var(--color-bg-surface);
  font-family: var(--font-mono);
  font-size: 0.82rem;
  line-height: 1.65;
  color: var(--color-text-primary);
  overflow-x: auto;
  white-space: pre-wrap;
  word-break: break-word;
}

.code-shell__body--schema {
  font-size: 0.78rem;
  background: var(--color-bg-canvas);
}

/* ── 步进工作流（去套娃灰卡片） ── */
.step-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 1.5rem 2.25rem;
}

.step-item {
  display: flex;
  align-items: flex-start;
  gap: 0.9rem;
  padding-top: 1rem;
  border-top: 1px solid var(--color-border);
}

.step-item__num {
  font-family: var(--font-mono);
  font-size: 0.78rem;
  font-weight: 700;
  color: var(--color-brand);
  padding-top: 0.16rem;
  flex-shrink: 0;
}

.step-item__content {
  min-width: 0;
}

.step-item__content h3 {
  margin: 0 0 0.3rem;
  font-size: 0.96rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.step-item__content p {
  margin: 0 0 0.55rem;
  font-size: 0.86rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

.step-item__tools {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.step-item__tools code {
  padding: 0.12rem 0.42rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  font-family: var(--font-mono);
  font-size: 0.74rem;
  color: var(--color-text-primary);
}

.workflow-alert {
  margin-top: 1.35rem;
}

/* ── 实时工具目录 ── */
.catalog-controls {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  margin-bottom: 1.4rem;
}

.group-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
}

.group-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.32rem 0.7rem;
  border-radius: 999px;
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  color: var(--color-text-secondary);
  font-size: 0.8rem;
  font-weight: 500;
  cursor: pointer;
  transition:
    border-color 0.16s var(--ease-soft),
    background 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft);
}

.group-pill span {
  font-family: var(--font-mono);
  font-size: 0.73rem;
  opacity: 0.8;
}

.group-pill:hover {
  border-color: var(--color-border-strong);
  color: var(--color-text-primary);
}

.group-pill--active {
  background: var(--color-brand);
  border-color: var(--color-brand);
  color: var(--color-on-brand);
  font-weight: 600;
}

.group-pill--active:hover {
  background: var(--color-brand-hover);
  border-color: var(--color-brand-hover);
  color: var(--color-on-brand);
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  flex-wrap: wrap;
}

.filter-bar__search {
  width: 17.5rem;
}

.catalog-empty {
  padding: 2.25rem 1rem;
  text-align: center;
  font-size: 0.9rem;
  color: var(--color-text-secondary);
  border: 1px dashed var(--color-border);
  border-radius: var(--radius-lg);
}

.catalog-groups {
  display: flex;
  flex-direction: column;
  gap: 1.75rem;
}

.tool-group__head {
  margin-bottom: 0.65rem;
}

.tool-group__head h3 {
  margin: 0 0 0.2rem;
  font-size: 0.98rem;
  font-weight: 700;
  color: var(--color-text-primary);
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
}

.tool-group__id {
  font-family: var(--font-mono);
  font-size: 0.74rem;
  font-weight: 500;
  color: var(--color-text-secondary);
}

.tool-group__head p {
  margin: 0;
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}

.tool-collapse {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  overflow: hidden;
  background: var(--color-bg-surface);
}

/* 严格列对齐的工具行：消灭锯齿错位 */
.tool-row {
  display: grid;
  grid-template-columns: 16.5rem minmax(0, 1fr) auto;
  align-items: center;
  gap: 0.85rem;
  width: 100%;
  padding-right: 0.75rem;
}

.tool-row__name {
  font-family: var(--font-mono);
  font-size: 0.83rem;
  font-weight: 600;
  color: var(--color-brand);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tool-row__title {
  font-size: 0.86rem;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tool-row__badges {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 0.35rem;
  flex-shrink: 0;
}

.tool-detail {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  padding: 0.35rem 0.25rem 0.65rem;
}

.tool-detail__desc {
  margin: 0;
  font-size: 0.87rem;
  line-height: 1.7;
  color: var(--color-text-primary);
}

.tool-detail__meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.75rem 1.25rem;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.tool-detail__meta code {
  padding: 0.08rem 0.35rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  font-family: var(--font-mono);
  color: var(--color-text-primary);
}

.tool-detail__safety {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  color: var(--color-warning);
}

.tool-detail__safety svg {
  width: 0.85rem;
  height: 0.85rem;
  flex-shrink: 0;
}

/* ── 右侧粘性导览栏 ── */
.guide-toc {
  min-width: 0;
}

.toc-sticky {
  position: sticky;
  top: 5.5rem;
  display: flex;
  flex-direction: column;
  gap: 1.25rem;
}

.toc-title {
  font-size: 0.76rem;
  font-weight: 700;
  letter-spacing: 0.05em;
  color: var(--color-text-secondary);
}

.toc-nav {
  display: flex;
  flex-direction: column;
  border-left: 1px solid var(--color-border);
}

.toc-link {
  border: 0;
  border-left: 2px solid transparent;
  margin-left: -1px;
  padding: 0.42rem 0 0.42rem 0.85rem;
  background: transparent;
  text-align: left;
  font-size: 0.84rem;
  color: var(--color-text-secondary);
  cursor: pointer;
  transition:
    color 0.16s var(--ease-soft),
    border-color 0.16s var(--ease-soft);
}

.toc-link:hover {
  color: var(--color-text-primary);
}

.toc-link--active {
  color: var(--color-brand);
  border-left-color: var(--color-brand);
  font-weight: 600;
}

.toc-meta {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  padding: 0.85rem 0.9rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
}

.toc-meta__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.toc-meta__row strong {
  font-family: var(--font-mono);
  font-weight: 600;
  color: var(--color-text-primary);
}

.toc-links {
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
}

.toc-ext {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  padding: 0.45rem 0.65rem;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  background: transparent;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
  cursor: pointer;
  transition:
    background 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft);
}

.toc-ext:hover {
  background: var(--color-bg-soft);
  color: var(--color-text-primary);
}

.toc-ext svg {
  width: 0.88rem;
  height: 0.88rem;
  flex-shrink: 0;
}

.toc-ext__arrow {
  margin-left: auto;
  opacity: 0.6;
}

/* ── 响应式 ── */
@media (max-width: 1080px) {
  .guide-layout {
    grid-template-columns: minmax(0, 1fr);
    gap: 2rem;
  }

  .guide-toc {
    display: none;
  }
}

@media (max-width: 780px) {
  .kv-row {
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 0.4rem 0.75rem;
  }

  .kv-row__key {
    grid-column: 1 / -1;
  }

  .step-list {
    grid-template-columns: minmax(0, 1fr);
  }

  .tool-row {
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 0.25rem 0.5rem;
    padding: 0.25rem 0.5rem 0.25rem 0;
  }

  .tool-row__title {
    grid-column: 1 / -1;
    order: 3;
    font-size: 0.82rem;
    color: var(--color-text-secondary);
  }

  .filter-bar__search {
    width: 100%;
  }
}
</style>
