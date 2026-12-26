<script setup lang="ts">
/**
 * MCP 接入与能力说明页（/mcp）：
 * 1. 展示 Streamable HTTP 端点、当前鉴权说明（暂不区分细粒度权限）及客户端一键接入配置；
 * 2. 提供「本地 AI 生成剧情 → 一键上传平台查看」的完整示例与操作步骤；
 * 3. 动态对接后端 GET /scribe/mcp/catalog，展示全部可扩展工具目录、参数 Schema 与 SPI 扩展说明。
 */
import { computed, onMounted, ref } from 'vue'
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
import type { McpCatalog, McpToolGroup, McpToolMeta } from '../../types/mcp'

const loading = ref(true)
const isLiveCatalog = ref(false)
const catalog = ref<McpCatalog | null>(null)

const activeGuideTab = ref<'claude' | 'json' | 'upload' | 'spi'>('upload')
const searchKeyword = ref('')
const kindFilter = ref<'all' | 'read' | 'add' | 'change'>('all')
const activeGroupId = ref<string>('all')
const expandedTools = ref<string[]>(['upload_plot_package', 'get_work_bible'])

const kindOptions = [
  { label: '全部', value: 'all' },
  { label: '只读', value: 'read' },
  { label: '新增', value: 'add' },
  { label: '修改', value: 'change' },
]

const origin = computed(() => {
  if (typeof window === 'undefined') return 'https://your-domain.com'
  return window.location.origin
})

const gatewayEndpoint = computed(() => `${origin.value}/api${catalog.value?.endpointPath ?? '/scribe/mcp'}`)
const localEndpoint = computed(() => `http://localhost:8085${catalog.value?.endpointPath ?? '/scribe/mcp'}`)

const claudeCliSnippet = computed(
  () =>
    `claude mcp add -s user --transport http nebula-scribe \\\n  ${gatewayEndpoint.value} \\\n  --header "apikey: AK-你的API密钥"`,
)

const clientJsonSnippet = computed(() =>
  JSON.stringify(
    {
      mcpServers: {
        'nebula-scribe': {
          url: gatewayEndpoint.value,
          headers: {
            apikey: 'AK-你的API密钥',
          },
        },
      },
    },
    null,
    2,
  ),
)

const plotUploadSnippet = JSON.stringify(
  {
    work: {
      title: '霜降镇妖录',
      genre: '古风悬疑',
      audience: 'male',
      summary: '灭门遗孤持半枚镇妖令重返长安，七日破局。',
      protagonists: ['沈砚', '苏晚晴'],
      tags: ['短剧', '反转', '探案'],
      targetWordCount: 120000,
    },
    volumes: [
      {
        title: '第一卷 · 长安霜降',
        synopsis: '旧案重开，雨夜暗潮涌动',
        chapters: [
          {
            title: '第1章 雨夜来客',
            synopsis: '沈砚在旧当铺拦截黑衣刺客，缴获半枚镇妖令。',
            status: 'drafting',
            content: '霜降夜，长安城南雨落如注……',
          },
        ],
      },
    ],
    lore: [
      { kind: 'character', name: '沈砚', summary: '城南捕快，暗查灭门旧案', pinned: true },
      { kind: 'character', name: '苏晚晴', summary: '医馆掌柜，身怀秘术', pinned: true },
      { kind: 'location', name: '旧当铺', summary: '城南雨巷暗桩' },
    ],
    relations: [
      { sourceName: '沈砚', targetName: '苏晚晴', label: '旧识互助', category: 'ally' },
    ],
    timeline: [
      {
        timeLabel: '第一夜 · 子时',
        title: '当铺截杀',
        track: 'main',
        chapterTitle: '第1章 雨夜来客',
        loreNames: ['沈砚', '旧当铺'],
      },
    ],
  },
  null,
  2,
)

const spiSnippet = `@Component
@RequiredArgsConstructor
public class CustomMcpToolProvider implements ScribeMcpToolProvider {

    @Override
    public String groupId() { return "custom_domain"; }

    @Override
    public String groupName() { return "自定义扩展域"; }

    @Override
    public String groupDescription() { return "后续按业务扩展的新 MCP 工具组"; }

    @Override
    public int order() { return 50; }

    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        return List.of(new ScribeMcpToolSpec(
            "my_new_tool", "自定义工具", ScribeMcpToolKind.READ,
            ScribeMcpScopes.READ, "工具说明", null,
            ScribeMcpInputSchema.object().id("workId", "作品ID").required("workId").build(),
            args -> Map.of("workId", args.id("workId"))
        ));
    }
}`

const loadCatalog = async () => {
  loading.value = true
  try {
    const res = await fetchMcpCatalog()
    catalog.value = res.catalog
    isLiveCatalog.value = res.live
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadCatalog()
})

const filteredGroups = computed<McpToolGroup[]>(() => {
  const groups = catalog.value?.groups ?? []
  const kw = searchKeyword.value.trim().toLowerCase()
  return groups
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

const matchedToolCount = computed(() =>
  filteredGroups.value.reduce((sum, g) => sum + g.tools.length, 0),
)

const kindTagType = (kind: McpToolMeta['kind']): 'info' | 'success' | 'warning' => {
  if (kind === 'read') return 'info'
  if (kind === 'add') return 'success'
  return 'warning'
}

const schemaEntries = (tool: McpToolMeta) => {
  const props = tool.inputSchema?.properties ?? {}
  const reqSet = new Set(tool.inputSchema?.required ?? [])
  return Object.entries(props).map(([name, prop]) => ({
    name,
    type: prop.type ?? 'any',
    required: reqSet.has(name),
    description: prop.description ?? '',
    enumValues: prop.enum ?? [],
  }))
}

const copyText = async (text: string, label: string) => {
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success(`已复制${label}`)
  } catch {
    ElMessage.warning('浏览器未授予剪贴板权限，请手动选中复制')
  }
}
</script>

<template>
  <div class="mcp-page">
    <!-- 顶部标题栏 -->
    <header class="mcp-head">
      <div class="mcp-head__title">
        <div class="mcp-head__badges">
          <ElTag type="primary" effect="light" size="small">MCP 协议 2025-03-26</ElTag>
          <ElTag type="success" effect="light" size="small">
            {{ catalog?.totalTools ?? 31 }} 个可扩展工具
          </ElTag>
          <ElTag :type="catalog?.scopeEnforced ? 'warning' : 'info'" effect="plain" size="small">
            {{ catalog?.scopeEnforced ? '细粒度权限已开启' : '暂不区分细粒度权限' }}
          </ElTag>
          <ElTag v-if="!loading" :type="isLiveCatalog ? 'success' : 'info'" effect="plain" size="small">
            {{ isLiveCatalog ? '实时同步后端注册中心' : '离线预览目录' }}
          </ElTag>
        </div>
        <h1>MCP 接入与能力说明</h1>
        <p class="mcp-head__sub">
          将本地 AI（Claude Code / Cursor / Codex / 自建 Agent）接入 Nebula Scribe：支持本地生成整套剧情一键上传到平台可视化审阅，也支持 AI 编导拆镜、定妆参考图与生视频单镜回写。
        </p>
      </div>
      <div class="mcp-head__actions">
        <ElButton :loading="loading" plain @click="loadCatalog">
          <Icon icon="lucide:refresh-cw" class="btn-icon" />
          刷新目录
        </ElButton>
      </div>
    </header>

    <!-- 权限状态提示 -->
    <ElAlert
      :title="catalog?.scopeEnforced ? '当前已启用细粒度 Scope 权限控制' : '当前权限说明：暂不区分细粒度权限'"
      :description="catalog?.authSummary ?? '凭有效 API Key（apikey 请求头）或登录态即可调用全部写作台 MCP 工具，数据按作者账号严格隔离；各工具已预留 Scope 标识便于后续无痛开启分权。'"
      :type="catalog?.scopeEnforced ? 'warning' : 'info'"
      :closable="false"
      show-icon
      class="mcp-alert"
    />

    <!-- 端点与核心特性概览 -->
    <section class="mcp-cards" aria-label="接入端点概览">
      <article class="info-card">
        <div class="info-card__label">
          <Icon icon="lucide:globe" />
          <span>网关接入端点（推荐）</span>
        </div>
        <div class="info-card__endpoint">
          <code>POST {{ gatewayEndpoint }}</code>
          <ElButton size="small" plain @click="copyText(gatewayEndpoint, '网关端点地址')">复制</ElButton>
        </div>
        <p class="info-card__hint">
          传输方式：{{ catalog?.transport ?? 'Streamable HTTP（无状态 POST JSON-RPC 2.0）' }}
        </p>
      </article>

      <article class="info-card">
        <div class="info-card__label">
          <Icon icon="lucide:terminal" />
          <span>本地开发直连端点</span>
        </div>
        <div class="info-card__endpoint">
          <code>POST {{ localEndpoint }}</code>
          <ElButton size="small" plain @click="copyText(localEndpoint, '本地端点地址')">复制</ElButton>
        </div>
        <p class="info-card__hint">
          独立启动 nebula-service-scribe（端口 8085）时可直接调试；GET 请求按协议回 405。
        </p>
      </article>

      <article class="info-card">
        <div class="info-card__label">
          <Icon icon="lucide:shield-check" />
          <span>安全与防误写机制</span>
        </div>
        <ul class="safety-list">
          <li><strong>零删除工具</strong>：删书、删章、删镜头一律保留在网页端人工确认。</li>
          <li><strong>乐观锁与防覆盖</strong>：改章强校验 <code>revision</code>；改分镜默认防静默覆盖。</li>
          <li><strong>接口化扩展</strong>：新增 <code>ScribeMcpToolProvider</code> 实现即自动注册并同步本页。</li>
        </ul>
      </article>
    </section>

    <!-- 接入配置与本地 AI 剧情上传指南 -->
    <section class="mcp-section">
      <div class="section-head">
        <div>
          <h2>快速接入与本地剧情上传指引</h2>
          <p>支持将本地大模型生成的整部小说、设定集、人物关系与时间线一键推送到平台可视化查看。</p>
        </div>
      </div>

      <ElTabs v-model="activeGuideTab" class="guide-tabs">
        <ElTabPane label="本地 AI 剧情一键上传" name="upload">
          <div class="workflow-steps">
            <div class="wf-step">
              <span class="wf-step__num">1</span>
              <div>
                <strong>本地生成剧情结构</strong>
                <p>在本地用 Claude Code / Cursor / 脚本生成作品设定、分卷章节、人物关系与时间线（全部用中文名互指，无需操心数据库 ID）。</p>
              </div>
            </div>
            <div class="wf-step">
              <span class="wf-step__num">2</span>
              <div>
                <strong>调用 <code>upload_plot_package</code></strong>
                <p>一次请求在单事务内自动建书、建卷、建章、建设定，自动把关系网与时间线的名称解析为真实 ID 并入库。</p>
              </div>
            </div>
            <div class="wf-step">
              <span class="wf-step__num">3</span>
              <div>
                <strong>在平台可视化审阅与制片</strong>
                <p>打开返回的 <code>previewPath</code>，即可在网页端浏览人物关系图谱、时间线、续写正文，并推进视觉定妆与分镜台。</p>
              </div>
            </div>
          </div>

          <div class="code-box">
            <div class="code-box__bar">
              <span>upload_plot_package 参数示例（JSON）</span>
              <ElButton size="small" plain @click="copyText(plotUploadSnippet, '剧情包上传示例')">
                复制示例
              </ElButton>
            </div>
            <pre><code>{{ plotUploadSnippet }}</code></pre>
          </div>
        </ElTabPane>

        <ElTabPane label="Claude Code CLI" name="claude">
          <div class="code-box">
            <div class="code-box__bar">
              <span>终端执行一次即可全局接入</span>
              <ElButton size="small" plain @click="copyText(claudeCliSnippet, 'Claude Code 接入命令')">
                复制命令
              </ElButton>
            </div>
            <pre><code>{{ claudeCliSnippet }}</code></pre>
          </div>
          <p class="tab-tip">
            接入后在终端运行 <code>claude mcp list</code> 确认 <code>nebula-scribe</code> 状态为 connected，随后即可直接对 Claude 说：「帮我把刚才生成的 5 章大纲和人物关系上传到 Scribe 平台」。
          </p>
        </ElTabPane>

        <ElTabPane label="Cursor / Claude Desktop" name="json">
          <div class="code-box">
            <div class="code-box__bar">
              <span>mcpServers 配置片段（JSON）</span>
              <ElButton size="small" plain @click="copyText(clientJsonSnippet, 'JSON 配置')">
                复制 JSON
              </ElButton>
            </div>
            <pre><code>{{ clientJsonSnippet }}</code></pre>
          </div>
          <p class="tab-tip">
            将上述配置添加到客户端的 MCP 配置文件（如 Cursor <code>.cursor/mcp.json</code>）即可自动发现全部 {{ catalog?.totalTools ?? 31 }} 个工具。
          </p>
        </ElTabPane>

        <ElTabPane label="后续扩展开发（SPI 接口）" name="spi">
          <p class="tab-tip">
            后端 MCP 已抽离为独立 SPI 接口层（<code>com.nebula.scribe.mcp.spi</code>）。后续新增 AI 生视频回调、素材库检索或自定义工作流工具时，只需新增一个实现 <code>ScribeMcpToolProvider</code> 的 Spring Bean，系统会自动完成注册、协议暴露与本说明页同步；如需开启细粒度分权，将配置 <code>nebula.scribe.mcp.enforce-scope=true</code> 或替换 <code>ScribeMcpAccessGuard</code> Bean 即可。
          </p>
          <div class="code-box">
            <div class="code-box__bar">
              <span>扩展新 MCP 工具提供者示例（Java）</span>
              <ElButton size="small" plain @click="copyText(spiSnippet, 'SPI 扩展示例')">
                复制代码
              </ElButton>
            </div>
            <pre><code>{{ spiSnippet }}</code></pre>
          </div>
        </ElTabPane>
      </ElTabs>
    </section>

    <!-- 工具目录检索与详情 -->
    <section class="mcp-section">
      <div class="section-head section-head--wrap">
        <div>
          <h2>全部 MCP 工具目录（{{ matchedToolCount }} / {{ catalog?.totalTools ?? 0 }}）</h2>
          <p>点击任意工具展开入参 Schema、必填项与安全提示；所有工具均无删除类危险操作。</p>
        </div>
        <div class="tool-filters">
          <ElInput
            v-model="searchKeyword"
            placeholder="搜索工具名、用途或预留 Scope…"
            clearable
            class="tool-search"
          >
            <template #prefix>
              <Icon icon="lucide:search" />
            </template>
          </ElInput>
          <ElSegmented v-model="kindFilter" :options="kindOptions" />
        </div>
      </div>

      <!-- 分组快捷过滤 -->
      <div class="group-pills" role="tablist" aria-label="按业务域筛选">
        <ElButton
          size="small"
          :type="activeGroupId === 'all' ? 'primary' : 'default'"
          :plain="activeGroupId !== 'all'"
          @click="activeGroupId = 'all'"
        >
          全部分组（{{ catalog?.totalTools ?? 0 }}）
        </ElButton>
        <ElButton
          v-for="group in catalog?.groups ?? []"
          :key="group.groupId"
          size="small"
          :type="activeGroupId === group.groupId ? 'primary' : 'default'"
          :plain="activeGroupId !== group.groupId"
          @click="activeGroupId = group.groupId"
        >
          {{ group.groupName }}（{{ group.tools.length }}）
        </ElButton>
      </div>

      <div v-if="filteredGroups.length === 0" class="empty-tip">
        未找到匹配的 MCP 工具，请调整关键词或筛选条件。
      </div>

      <div v-for="group in filteredGroups" :key="group.groupId" class="tool-group">
        <div class="tool-group__head">
          <h3>{{ group.groupName }}</h3>
          <span>{{ group.description }}</span>
        </div>

        <ElCollapse v-model="expandedTools" class="tool-collapse">
          <ElCollapseItem
            v-for="tool in group.tools"
            :key="tool.name"
            :name="tool.name"
          >
            <template #title>
              <div class="tool-row">
                <code class="tool-row__name">{{ tool.name }}</code>
                <span class="tool-row__title">{{ tool.title }}</span>
                <div class="tool-row__tags">
                  <ElTag :type="kindTagType(tool.kind)" size="small" effect="light">
                    {{ tool.kindLabel }}
                  </ElTag>
                  <ElTag type="info" size="small" effect="plain">
                    预留 {{ tool.plannedScope }}
                  </ElTag>
                </div>
              </div>
            </template>

            <div class="tool-detail">
              <p class="tool-detail__desc">{{ tool.description }}</p>

              <div v-if="tool.safetyNote" class="tool-detail__safety">
                <Icon icon="lucide:shield-alert" />
                <span>{{ tool.safetyNote }}</span>
              </div>

              <div v-if="schemaEntries(tool).length > 0" class="schema-table-wrap">
                <table class="schema-table">
                  <thead>
                    <tr>
                      <th>参数名</th>
                      <th>类型</th>
                      <th>必填</th>
                      <th>说明</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="param in schemaEntries(tool)" :key="param.name">
                      <td><code>{{ param.name }}</code></td>
                      <td><code>{{ param.type }}</code></td>
                      <td>
                        <ElTag
                          :type="param.required ? 'danger' : 'info'"
                          size="small"
                          effect="plain"
                        >
                          {{ param.required ? '必填' : '可选' }}
                        </ElTag>
                      </td>
                      <td>
                        <span>{{ param.description }}</span>
                        <span v-if="param.enumValues.length > 0" class="enum-list">
                          可选值：<code>{{ param.enumValues.join(' / ') }}</code>
                        </span>
                      </td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <p v-else class="tool-detail__no-param">无需入参。</p>
            </div>
          </ElCollapseItem>
        </ElCollapse>
      </div>
    </section>
  </div>
</template>

<style scoped lang="scss">
.mcp-page {
  max-width: 1120px;
  margin: 0 auto;
  padding: 1.75rem 1.75rem 3.5rem;
  display: flex;
  flex-direction: column;
  gap: 1.5rem;
}

.mcp-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
}

.mcp-head__badges {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
  margin-bottom: 0.55rem;
}

.mcp-head__title h1 {
  margin: 0 0 0.45rem;
  font-family: var(--font-serif);
  font-size: 1.65rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.mcp-head__sub {
  margin: 0;
  max-width: 48rem;
  font-size: 0.92rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

.btn-icon {
  width: 0.9rem;
  height: 0.9rem;
  margin-right: 0.35rem;
}

.mcp-cards {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 1rem;
}

.info-card {
  padding: 1.1rem 1.2rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.info-card__label {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.info-card__endpoint {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding: 0.5rem 0.65rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
}

.info-card__endpoint code {
  font-family: var(--font-mono);
  font-size: 0.78rem;
  color: var(--color-brand);
  word-break: break-all;
}

.info-card__hint {
  margin: 0;
  font-size: 0.8rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
}

.safety-list {
  margin: 0;
  padding-left: 1.1rem;
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
  font-size: 0.8rem;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

.safety-list strong {
  color: var(--color-text-primary);
}

.mcp-section {
  padding: 1.25rem 1.35rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.section-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
}

.section-head--wrap {
  flex-wrap: wrap;
}

.section-head h2 {
  margin: 0 0 0.25rem;
  font-size: 1.12rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.section-head p {
  margin: 0;
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}

.workflow-steps {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.85rem;
  margin-bottom: 1rem;
}

.wf-step {
  display: flex;
  align-items: flex-start;
  gap: 0.65rem;
  padding: 0.85rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
}

.wf-step__num {
  width: 1.55rem;
  height: 1.55rem;
  border-radius: 999px;
  display: inline-grid;
  place-items: center;
  flex-shrink: 0;
  font-size: 0.8rem;
  font-weight: 700;
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.wf-step strong {
  display: block;
  margin-bottom: 0.25rem;
  font-size: 0.88rem;
  color: var(--color-text-primary);
}

.wf-step p {
  margin: 0;
  font-size: 0.8rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
}

.code-box {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  overflow: hidden;
}

.code-box__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.5rem 0.8rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-soft);
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.code-box pre {
  margin: 0;
  padding: 0.9rem 1rem;
  overflow-x: auto;
  font-family: var(--font-mono);
  font-size: 0.8rem;
  line-height: 1.6;
  color: var(--color-text-primary);
}

.tab-tip {
  margin: 0.75rem 0 0;
  font-size: 0.83rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.tool-filters {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  flex-wrap: wrap;
}

.tool-search {
  width: 16rem;
}

.group-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
}

.tool-group {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
  padding-top: 0.5rem;
}

.tool-group__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
}

.tool-group__head h3 {
  margin: 0;
  font-size: 0.98rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.tool-group__head span {
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.tool-row {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  width: 100%;
  padding-right: 0.75rem;
  min-width: 0;
}

.tool-row__name {
  font-family: var(--font-mono);
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--color-brand);
  flex-shrink: 0;
}

.tool-row__title {
  font-size: 0.88rem;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tool-row__tags {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 0.4rem;
  flex-shrink: 0;
}

.tool-detail {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
  padding: 0.25rem 0.35rem 0.5rem;
}

.tool-detail__desc {
  margin: 0;
  font-size: 0.85rem;
  line-height: 1.6;
  color: var(--color-text-primary);
}

.tool-detail__safety {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  padding: 0.45rem 0.65rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.schema-table-wrap {
  overflow-x: auto;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
}

.schema-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.81rem;
}

.schema-table th,
.schema-table td {
  padding: 0.5rem 0.7rem;
  text-align: left;
  border-bottom: 1px solid var(--color-border);
  vertical-align: top;
}

.schema-table tr:last-child td {
  border-bottom: 0;
}

.schema-table th {
  background: var(--color-bg-soft);
  font-weight: 600;
  color: var(--color-text-secondary);
  white-space: nowrap;
}

.schema-table td {
  color: var(--color-text-primary);
}

.enum-list {
  display: block;
  margin-top: 0.2rem;
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.tool-detail__no-param,
.empty-tip {
  margin: 0;
  padding: 0.75rem 0;
  font-size: 0.84rem;
  color: var(--color-text-secondary);
  text-align: center;
}

@media (max-width: 960px) {
  .mcp-cards,
  .workflow-steps {
    grid-template-columns: 1fr;
  }

  .mcp-page {
    padding: 1.15rem 1rem 2.5rem;
  }

  .tool-row__tags {
    display: none;
  }
}
</style>
