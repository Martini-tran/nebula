<script setup lang="ts">
/**
 * 免登录公开 MCP 接入指南页（/mcp-guide）：
 * 1. 无需登录或额外权限，面向访客与 AI Agent 完整公开 Streamable HTTP 端点、鉴权头与多客户端配置；
 * 2. 提供一键复制的「AI 自动接入指令」以及纯文本机器可读入口（/mcp.md、/llms.txt、/api/scribe/mcp/catalog），
 *    让浏览器型 AI 与命令行/网页抓取型 AI 都能直接读懂并自动完成接入；
 * 3. 实时拉取公开接口 GET /api/scribe/mcp/catalog，动态展示全部意图级工具组及完整 JSON Schema。
 */
import { computed, onMounted, ref, watch } from 'vue'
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
const activeClientTab = ref<'claude' | 'codex' | 'antigravity' | 'json' | 'curl'>('claude')
const searchKeyword = ref('')
const kindFilter = ref<'all' | 'read' | 'add' | 'change'>('all')
const activeGroupId = ref<string>('all')
const expandedTools = ref<string[]>(['query_ideas', 'get_work_bible', 'upload_plot_package'])

const profileOptions: Array<{ label: string; value: McpProfile }> = [
  { label: '全量模式', value: 'full' },
  { label: '纯小说写作（省 Token）', value: 'writing' },
  { label: '短剧制片', value: 'drama' },
]

const profileQuery = computed(() =>
  activeProfile.value === 'full' ? '' : `?profile=${activeProfile.value}`,
)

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

const aiAutoConnectPrompt = computed(() => {
  const keyLine = hasCustomKey.value
    ? `- 我的 API Key：\`${effectiveKey.value}\`（请直接写入请求头 \`apikey\`）`
    : `- 如果尚未提供 API Key，请先向我索取以 \`AK-\` 开头的个人密钥（我可在 ${origin.value}/mcp 登录后一键新建）`

  return [
    `请帮我把 Nebula Scribe 写作台接入到你当前的 MCP 配置中：`,
    ``,
    `1. 接入规范文档（机器可读）：${markdownSpecUrl.value}`,
    `2. 实时工具目录 JSON（免登录）：${catalogEndpoint.value}`,
    `3. MCP Streamable HTTP 端点：${mcpEndpoint.value}`,
    `4. 传输协议：Streamable HTTP（POST / GET / DELETE，无状态 JSON-RPC 2.0）`,
    `5. 鉴权请求头：\`apikey: ${effectiveKey.value}\``,
    keyLine,
    ``,
    `接入要求：`,
    `- 名称统一使用 \`nebula-scribe\`，按你当前客户端格式（Claude Code / Codex TOML / Antigravity JSON / Cursor JSON）写入配置；`,
    `- 配置完成后，执行一次 \`initialize\` 与 \`tools/list\` 或调用 \`list_works\` 验证连通性，并告诉我已挂载的工具数量${catalog.value?.totalTools ? `（预期 ${catalog.value.totalTools} 个工具）` : ''}。`,
  ].join('\n')
})

const claudeCliSnippet = computed(
  () =>
    `claude mcp add -s user --transport http nebula-scribe \\\n  ${mcpEndpoint.value} \\\n  --header "apikey: ${effectiveKey.value}"`,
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
    desc: '登录写作台后进入「MCP 接入」页面点击「新建密钥」，生成以 AK- 开头的个人密钥（数据严格按作者账号隔离）。',
    tools: ['POST /api/scribe/api-keys'],
  },
  {
    step: '02',
    title: '让 AI 自动写入配置',
    desc: '把本页链接或 /mcp.md 连同 AK 密钥发给 Claude Code / Codex / Antigravity / Cursor，AI 读取规范即可自动写入并重载。',
    tools: ['initialize', 'tools/list', 'list_works'],
  },
  {
    step: '03',
    title: '长篇连载与四层记忆',
    desc: '先调用 get_work_bible + get_writing_context 读入圣经与近期伏笔，写完后用 save_chapter 与 save_chapter_memory 回写。',
    tools: ['get_work_bible', 'get_writing_context', 'upload_plot_package'],
  },
  {
    step: '04',
    title: '视觉定妆与分镜生图',
    desc: '读取共享提示词模板后生成角色/场景定妆主图，再逐镜调用 generate_storyboard_keyframe 自动图生图锁定画风与脸型。',
    tools: ['get_prompt_templates', 'generate_casting_image', 'generate_storyboard_keyframe'],
  },
]

const groups = computed<McpToolGroup[]>(() => catalog.value?.groups ?? [])

const filteredGroups = computed<McpToolGroup[]>(() => {
  const kw = searchKeyword.value.trim().toLowerCase()
  return groups.value
    .filter((g) => activeGroupId.value === 'all' || g.groupId === activeGroupId.value)
    .map((g) => {
      const tools = g.tools.filter((t) => {
        if (kindFilter.value !== 'all' && t.kind !== kindFilter.value) return false
        if (!kw) return true
        return (
          t.name.toLowerCase().includes(kw) ||
          t.title.toLowerCase().includes(kw) ||
          t.description.toLowerCase().includes(kw) ||
          t.plannedScope.toLowerCase().includes(kw)
        )
      })
      return { ...g, tools }
    })
    .filter((g) => g.tools.length > 0)
})

const matchedToolCount = computed(() =>
  filteredGroups.value.reduce((sum, g) => sum + g.tools.length, 0),
)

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

const openRawMarkdown = () => {
  window.open(markdownSpecUrl.value, '_blank', 'noopener')
}

const loadCatalogForProfile = async (profile: McpProfile) => {
  loading.value = true
  try {
    const res = await fetchMcpCatalog(profile)
    catalog.value = res.catalog
    isLiveCatalog.value = res.live
    activeGroupId.value = 'all'
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadCatalogForProfile(activeProfile.value)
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
    <!-- 顶部公开说明 Hero -->
    <section class="guide-hero">
      <div class="guide-hero__inner">
        <div class="guide-hero__eyebrow">
          <ElTag type="success" effect="light" round size="small">免登录公开文档</ElTag>
          <ElTag type="info" effect="plain" round size="small">Streamable HTTP · JSON-RPC 2.0</ElTag>
          <ElTag effect="plain" round size="small">
            <template v-if="catalog?.totalTools">
              {{ catalog.totalTools }} 个工具 · {{ groups.length }} 大能力组
            </template>
            <template v-else>正在同步实时工具目录…</template>
          </ElTag>
        </div>

        <h1 class="guide-hero__title">接入 Nebula Scribe MCP</h1>
        <p class="guide-hero__lead">
          无需登录即可完整查阅本接入规范。直接把本页地址或纯文本规格
          <code>/mcp.md</code>
          发给 Claude Code、Codex、Antigravity 或 Cursor，AI 读取后即可自动完成配置并接管长篇小说写作、四层记忆维护、定妆与短剧分镜生图。
        </p>

        <div class="guide-hero__actions">
          <ElButton type="primary" size="large" @click="copyText(aiAutoConnectPrompt, ' AI 自动接入指令')">
            <Icon icon="lucide:sparkles" class="btn-icon" />
            复制 AI 自动接入指令
          </ElButton>
          <ElButton size="large" @click="openRawMarkdown">
            <Icon icon="lucide:file-code-2" class="btn-icon" />
            打开机器可读文档 (mcp.md)
          </ElButton>
          <ElButton size="large" plain @click="goConsole">
            <Icon icon="lucide:key-round" class="btn-icon" />
            {{ authStore.isLoggedIn ? '前往控制台管理 SK' : '登录并签发 SK 密钥' }}
          </ElButton>
        </div>

        <div class="profile-bar">
          <span class="profile-bar__label">场景裁剪（按需省 Token）：</span>
          <ElSegmented v-model="activeProfile" :options="profileOptions" size="small" />
        </div>
      </div>
    </section>

    <div class="guide-body">
      <!-- 连接参数总览卡（供人类与 AI 快速解析） -->
      <section class="panel" aria-labelledby="sec-params">
        <div class="panel__head">
          <div>
            <h2 id="sec-params" class="panel__title">核心连接参数（AI 自动解析入口）</h2>
            <p class="panel__sub">
              所有接口均通过统一网关暴露，凭个人 <code>apikey</code> 请求头完成身份绑定与作者数据隔离。
            </p>
          </div>
          <ElTag :type="isLiveCatalog ? 'success' : 'warning'" effect="light" size="small">
            {{ isLiveCatalog ? '已同步线上实时目录' : '内置完整目录快照' }}
          </ElTag>
        </div>

        <div class="param-grid">
          <div class="param-card">
            <span class="param-card__label">MCP Streamable HTTP 端点（POST / GET / DELETE）</span>
            <div class="param-card__row">
              <code class="param-card__code">{{ mcpEndpoint }}</code>
              <ElButton size="small" text type="primary" @click="copyText(mcpEndpoint, ' MCP 端点')">
                <Icon icon="lucide:copy" class="btn-icon" />
                复制
              </ElButton>
            </div>
          </div>

          <div class="param-card">
            <span class="param-card__label">鉴权请求头（HTTP Header）</span>
            <div class="param-card__row">
              <code class="param-card__code">apikey: {{ effectiveKey }}</code>
              <ElButton
                size="small"
                text
                type="primary"
                @click="copyText(`apikey: ${effectiveKey}`, '鉴权请求头')"
              >
                <Icon icon="lucide:copy" class="btn-icon" />
                复制
              </ElButton>
            </div>
          </div>

          <div class="param-card">
            <span class="param-card__label">AI 纯文本接入规范（curl / fetch 零 JS 直读）</span>
            <div class="param-card__row">
              <code class="param-card__code">{{ markdownSpecUrl }}</code>
              <ElButton size="small" text type="primary" @click="copyText(markdownSpecUrl, ' mcp.md 地址')">
                <Icon icon="lucide:copy" class="btn-icon" />
                复制
              </ElButton>
            </div>
          </div>

          <div class="param-card">
            <span class="param-card__label">实时工具目录 JSON（免鉴权公开）</span>
            <div class="param-card__row">
              <code class="param-card__code">{{ catalogEndpoint }}</code>
              <ElButton size="small" text type="primary" @click="copyText(catalogEndpoint, '目录接口地址')">
                <Icon icon="lucide:copy" class="btn-icon" />
                复制
              </ElButton>
            </div>
          </div>
        </div>

        <div class="key-preview-bar">
          <div class="key-preview-bar__label">
            <Icon icon="lucide:shield-check" />
            <span>临时填入 SK 自动渲染下方所有配置（纯前端本地替换，不上传不保存）：</span>
          </div>
          <ElInput
            v-model="previewApiKey"
            class="key-preview-bar__input"
            placeholder="可选：粘贴你的 AK-xxxx 密钥以生成即拷即用配置"
            clearable
            show-password
          />
        </div>
      </section>

      <!-- 一键发给 AI 的自动接入 Prompt -->
      <section class="panel" aria-labelledby="sec-ai-prompt">
        <div class="panel__head">
          <div>
            <h2 id="sec-ai-prompt" class="panel__title">让 AI 读取本页自动接入</h2>
            <p class="panel__sub">
              直接把下面这段提示词（或直接把 <code>{{ guidePageUrl }}</code> / <code>{{ llmsIndexUrl }}</code>）发给你的 AI 助手，AI 会按规范自动写入配置文件并执行握手自检。
            </p>
          </div>
          <ElButton type="primary" size="small" @click="copyText(aiAutoConnectPrompt, ' AI 自动接入指令')">
            <Icon icon="lucide:copy" class="btn-icon" />
            复制整段指令
          </ElButton>
        </div>

        <pre class="code-block"><code>{{ aiAutoConnectPrompt }}</code></pre>
      </section>

      <!-- 5 种主流客户端配置模板 -->
      <section class="panel" aria-labelledby="sec-clients">
        <div class="panel__head">
          <div>
            <h2 id="sec-clients" class="panel__title">主流客户端配置模板与连通性自检</h2>
            <p class="panel__sub">
              支持所有遵循 MCP Streamable HTTP 协议的客户端；如需手动配置或排查连接，可直接选用对应片段。
            </p>
          </div>
        </div>

        <ElTabs v-model="activeClientTab" class="client-tabs">
          <ElTabPane label="Claude Code" name="claude">
            <div class="snippet-group">
              <div class="snippet-head">
                <span>命令行一键添加（推荐，写入用户级配置）</span>
                <ElButton size="small" text type="primary" @click="copyText(claudeCliSnippet, ' Claude Code 命令')">
                  <Icon icon="lucide:copy" class="btn-icon" />
                  复制
                </ElButton>
              </div>
              <pre class="code-block"><code>{{ claudeCliSnippet }}</code></pre>

              <div class="snippet-head">
                <span>或写入项目根目录 <code>.mcp.json</code></span>
                <ElButton size="small" text type="primary" @click="copyText(claudeJsonSnippet, ' .mcp.json 配置')">
                  <Icon icon="lucide:copy" class="btn-icon" />
                  复制
                </ElButton>
              </div>
              <pre class="code-block"><code>{{ claudeJsonSnippet }}</code></pre>
            </div>
          </ElTabPane>

          <ElTabPane label="Codex CLI (TOML)" name="codex">
            <div class="snippet-group">
              <div class="snippet-head">
                <span>追加到 <code>~/.codex/config.toml</code></span>
                <ElButton size="small" text type="primary" @click="copyText(codexTomlSnippet, ' Codex TOML 配置')">
                  <Icon icon="lucide:copy" class="btn-icon" />
                  复制
                </ElButton>
              </div>
              <pre class="code-block"><code>{{ codexTomlSnippet }}</code></pre>
            </div>
          </ElTabPane>

          <ElTabPane label="Antigravity" name="antigravity">
            <div class="snippet-group">
              <div class="snippet-head">
                <span>写入 <code>~/.gemini/config/mcp_config.json</code>（注意字段为 <code>serverUrl</code>）</span>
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
              <pre class="code-block"><code>{{ antigravityJsonSnippet }}</code></pre>
            </div>
          </ElTabPane>

          <ElTabPane label="Cursor / 通用 JSON" name="json">
            <div class="snippet-group">
              <div class="snippet-head">
                <span>写入 <code>.cursor/mcp.json</code> 或任意支持 Streamable HTTP 的客户端</span>
                <ElButton size="small" text type="primary" @click="copyText(genericJsonSnippet, '通用 JSON 配置')">
                  <Icon icon="lucide:copy" class="btn-icon" />
                  复制
                </ElButton>
              </div>
              <pre class="code-block"><code>{{ genericJsonSnippet }}</code></pre>
            </div>
          </ElTabPane>

          <ElTabPane label="cURL 握手自检" name="curl">
            <div class="snippet-group">
              <div class="snippet-head">
                <span>验证目录接口、MCP <code>initialize</code> 握手与 <code>tools/list</code> 工具清单</span>
                <ElButton size="small" text type="primary" @click="copyText(curlVerifySnippet, ' cURL 自检命令')">
                  <Icon icon="lucide:copy" class="btn-icon" />
                  复制
                </ElButton>
              </div>
              <pre class="code-block"><code>{{ curlVerifySnippet }}</code></pre>
            </div>
          </ElTabPane>
        </ElTabs>
      </section>

      <!-- Chrome WebMCP 浏览器原生接入状态与试跑 -->
      <WebMcpPanel />

      <!-- 4 步接入与推荐短剧创作流 -->
      <section class="panel" aria-labelledby="sec-workflow">
        <div class="panel__head">
          <div>
            <h2 id="sec-workflow" class="panel__title">从零接入到短剧全链路自动化</h2>
            <p class="panel__sub">
              给 AI 的标准执行顺序：先建立账号连接与世界观记忆，再锁角色定妆主图，最后逐镜生成一致化分镜首帧。
            </p>
          </div>
        </div>

        <div class="workflow-grid">
          <div v-for="item in workflowSteps" :key="item.step" class="workflow-card">
            <span class="workflow-card__step">STEP {{ item.step }}</span>
            <h3 class="workflow-card__title">{{ item.title }}</h3>
            <p class="workflow-card__desc">{{ item.desc }}</p>
            <div class="workflow-card__tools">
              <ElTag v-for="tool in item.tools" :key="tool" size="small" effect="plain" type="info">
                {{ tool }}
              </ElTag>
            </div>
          </div>
        </div>

        <ElAlert
          class="workflow-tip"
          type="info"
          :closable="false"
          show-icon
          title="生图并发提示：调用 generate_casting_image / generate_storyboard_keyframe 时建议单张串行执行（每张约 20~50 秒），避免同时并发多张图生图触发上游连接重置。"
        />
      </section>

      <!-- 实时全量工具目录 -->
      <section class="panel" aria-labelledby="sec-catalog">
        <div class="panel__head">
          <div>
            <h2 id="sec-catalog" class="panel__title">
              全量工具目录（{{ matchedToolCount }} / {{ catalog?.totalTools ?? 0 }}）
            </h2>
            <p class="panel__sub">
              {{ catalog?.authSummary ?? '数据按作者账号严格隔离，凭个人 API Key 即可调用以下全部写作、记忆与短剧生图工具。' }}
            </p>
          </div>
        </div>

        <div class="catalog-toolbar">
          <div class="group-chips">
            <ElButton
              size="small"
              :type="activeGroupId === 'all' ? 'primary' : 'default'"
              :plain="activeGroupId !== 'all'"
              @click="activeGroupId = 'all'"
            >
              全部组 ({{ catalog?.totalTools ?? 0 }})
            </ElButton>
            <ElButton
              v-for="g in groups"
              :key="g.groupId"
              size="small"
              :type="activeGroupId === g.groupId ? 'primary' : 'default'"
              :plain="activeGroupId !== g.groupId"
              @click="activeGroupId = g.groupId"
            >
              {{ g.groupName }} ({{ g.tools.length }})
            </ElButton>
          </div>

          <div class="catalog-filters">
            <ElSegmented v-model="kindFilter" :options="kindOptions" size="small" />
            <ElInput
              v-model="searchKeyword"
              class="catalog-search"
              size="small"
              clearable
              placeholder="搜索工具名 / 用途 / Scope"
            />
          </div>
        </div>

        <div v-if="loading" class="catalog-loading">正在同步写作台 MCP 实时目录……</div>

        <div v-else-if="filteredGroups.length === 0" class="catalog-empty">
          没有匹配当前筛选条件的工具，请尝试清空关键词。
        </div>

        <div v-else class="catalog-groups">
          <div v-for="group in filteredGroups" :key="group.groupId" class="tool-group">
            <div class="tool-group__head">
              <h3>{{ group.groupName }}</h3>
              <p>{{ group.description }}</p>
            </div>

            <ElCollapse v-model="expandedTools">
              <ElCollapseItem v-for="tool in group.tools" :key="tool.name" :name="tool.name">
                <template #title>
                  <div class="tool-row">
                    <code class="tool-row__name">{{ tool.name }}</code>
                    <ElTag :type="kindTagType(tool.kind)" size="small" effect="light">
                      {{ tool.kindLabel }}
                    </ElTag>
                    <ElTag v-if="tool.destructiveHint" type="danger" size="small" effect="plain">
                      覆写/删除风险
                    </ElTag>
                    <ElTag v-if="tool.openWorldHint" type="warning" size="small" effect="plain">
                      外部/计费调用
                    </ElTag>
                    <ElTag size="small" effect="plain" type="info">{{ tool.plannedScope }}</ElTag>
                    <span class="tool-row__title">{{ tool.title }}</span>
                  </div>
                </template>

                <div class="tool-detail">
                  <p class="tool-detail__desc">{{ tool.description }}</p>
                  <p v-if="tool.safetyNote" class="tool-detail__safety">
                    <Icon icon="lucide:info" />
                    {{ tool.safetyNote }}
                  </p>
                  <div class="snippet-head">
                    <span>参数 JSON Schema</span>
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
                  <pre class="code-block code-block--compact"><code>{{ formatSchema(tool.inputSchema) }}</code></pre>
                </div>
              </ElCollapseItem>
            </ElCollapse>
          </div>
        </div>
      </section>
    </div>
  </article>
</template>

<style scoped lang="scss">
.mcp-guide {
  padding-bottom: 4rem;
}

.profile-bar {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  margin-top: 1.1rem;
  flex-wrap: wrap;
}

.profile-bar__label {
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.guide-hero {
  border-bottom: 1px solid var(--color-border);
  background: linear-gradient(
    180deg,
    color-mix(in srgb, var(--color-brand-soft) 55%, var(--color-bg-canvas)) 0%,
    var(--color-bg-canvas) 100%
  );
  padding: 3rem var(--space-page-x) 2.5rem;
}

.guide-hero__inner {
  max-width: var(--container-max-width);
  margin: 0 auto;
}

.guide-hero__eyebrow {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
  margin-bottom: 1rem;
}

.guide-hero__title {
  margin: 0 0 0.75rem;
  font-family: var(--font-serif);
  font-size: clamp(1.9rem, 3.2vw, 2.65rem);
  font-weight: 700;
  line-height: 1.2;
  color: var(--color-text-primary);
}

.guide-hero__lead {
  max-width: 52rem;
  margin: 0 0 1.6rem;
  font-size: 1rem;
  line-height: 1.75;
  color: var(--color-text-secondary);
}

.guide-hero__lead code {
  padding: 0.12rem 0.42rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  color: var(--color-text-primary);
  font-size: 0.88em;
}

.guide-hero__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
}

.btn-icon {
  width: 1rem;
  height: 1rem;
  margin-right: 0.35rem;
}

.guide-body {
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: 2rem var(--space-page-x) 0;
  display: flex;
  flex-direction: column;
  gap: 1.5rem;
}

.panel {
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  padding: 1.5rem;
  box-shadow: var(--shadow-xs);
}

.panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1.15rem;
  flex-wrap: wrap;
}

.panel__title {
  margin: 0 0 0.3rem;
  font-size: 1.2rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.panel__sub {
  margin: 0;
  font-size: 0.9rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.panel__sub code {
  padding: 0.08rem 0.35rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  color: var(--color-text-primary);
  font-size: 0.86em;
}

.param-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.85rem;
}

.param-card {
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
  padding: 0.85rem 1rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
}

.param-card__label {
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.param-card__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.param-card__code {
  font-family: var(--font-mono);
  font-size: 0.85rem;
  color: var(--color-text-primary);
  word-break: break-all;
}

.key-preview-bar {
  margin-top: 1rem;
  padding-top: 1rem;
  border-top: 1px dashed var(--color-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
}

.key-preview-bar__label {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.86rem;
  color: var(--color-text-secondary);
}

.key-preview-bar__input {
  max-width: 24rem;
  flex: 1 1 16rem;
}

.snippet-group {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.snippet-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}

.snippet-head code {
  padding: 0.08rem 0.35rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  color: var(--color-text-primary);
}

.code-block {
  margin: 0;
  padding: 1rem 1.15rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  font-family: var(--font-mono);
  font-size: 0.84rem;
  line-height: 1.6;
  color: var(--color-text-primary);
  overflow-x: auto;
  white-space: pre-wrap;
  word-break: break-word;
}

.code-block--compact {
  max-height: 18rem;
  font-size: 0.8rem;
}

.workflow-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.9rem;
}

.workflow-card {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  padding: 1rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
}

.workflow-card__step {
  font-family: var(--font-mono);
  font-size: 0.72rem;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--color-brand);
}

.workflow-card__title {
  margin: 0;
  font-size: 0.98rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.workflow-card__desc {
  margin: 0;
  font-size: 0.84rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
  flex: 1;
}

.workflow-card__tools {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
  margin-top: 0.25rem;
}

.workflow-tip {
  margin-top: 1rem;
}

.catalog-toolbar {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
  margin-bottom: 1.25rem;
}

.group-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
}

.catalog-filters {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
}

.catalog-search {
  max-width: 18rem;
}

.catalog-loading,
.catalog-empty {
  padding: 2rem 1rem;
  text-align: center;
  color: var(--color-text-secondary);
  font-size: 0.92rem;
}

.catalog-groups {
  display: flex;
  flex-direction: column;
  gap: 1.35rem;
}

.tool-group__head {
  margin-bottom: 0.65rem;
}

.tool-group__head h3 {
  margin: 0 0 0.2rem;
  font-size: 1rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.tool-group__head p {
  margin: 0;
  font-size: 0.85rem;
  color: var(--color-text-secondary);
}

.tool-row {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
  padding-right: 0.75rem;
}

.tool-row__name {
  font-family: var(--font-mono);
  font-size: 0.86rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.tool-row__title {
  font-size: 0.88rem;
  color: var(--color-text-secondary);
}

.tool-detail {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
  padding: 0.25rem 0.25rem 0.5rem;
}

.tool-detail__desc {
  margin: 0;
  font-size: 0.88rem;
  line-height: 1.65;
  color: var(--color-text-primary);
}

.tool-detail__safety {
  margin: 0;
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

@media (max-width: 960px) {
  .param-grid {
    grid-template-columns: 1fr;
  }

  .workflow-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 600px) {
  .workflow-grid {
    grid-template-columns: 1fr;
  }

  .panel {
    padding: 1.1rem;
  }
}
</style>
