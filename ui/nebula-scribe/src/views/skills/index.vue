<script setup lang="ts">
/**
 * 制片技能库（/skills）：
 * 与后台 nebula-service-manager「智能体 → 技能」共用平台 ai_skill 表，双向实时同步。
 * - 在线阅读排版后的短剧视频制片规范（G1~G4 闸门、动静分离 I2V 公式、审图质检清单）
 * - 支持新建/在线编辑 SCRIBE_* 技能、切换启停状态、配置绑定 MCP 工具
 * - 支持一键复制/下载标准 SKILL.md，以及一键复制 Claude Code / Codex / Cursor 安装命令与 MCP Resource URI
 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import { MdPreview } from 'md-editor-v3'
import 'md-editor-v3/lib/preview.css'
import {
  ElAlert,
  ElButton,
  ElDialog,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElSegmented,
  ElSelect,
  ElSwitch,
  ElTabPane,
  ElTabs,
  ElTag,
} from 'element-plus'
import StateBlock from '../../components/StateBlock.vue'
import { useThemeStore } from '../../stores/theme'
import {
  deleteScribeSkill,
  fetchScribeSkillDetail,
  fetchScribeSkills,
  saveScribeSkill,
  toggleScribeSkillStatus,
} from '../../api/skill'
import {
  SKILL_TRIGGER_LABEL,
  type ScribeSkillItem,
  type ScribeSkillStats,
  type SkillTriggerType,
} from '../../types/skill'

const themeStore = useThemeStore()
const mdTheme = computed(() => (themeStore.currentTheme === 'dark' ? 'dark' : 'light'))

const scopeOptions = [
  { label: '短剧制片技能', value: 'scribe' },
  { label: '全平台 ai_skill', value: 'all' },
]
const statusOptions = [
  { label: '全部状态', value: 'all' },
  { label: '已启用', value: '1' },
  { label: '已停用', value: '0' },
]

const filterScope = ref<'scribe' | 'all'>('scribe')
const filterStatus = ref<'all' | '1' | '0'>('all')
const filterTrigger = ref<'ALL' | 'AUTO' | 'MANUAL'>('ALL')
const filterKeyword = ref('')

const loading = ref(true)
const loadFailed = ref(false)
const items = ref<ScribeSkillItem[]>([])
const stats = ref<ScribeSkillStats>({
  total: 0,
  filtered: 0,
  enabledCount: 0,
  autoCount: 0,
  scribeCount: 0,
})

const selectedCode = ref('')
const detailLoading = ref(false)
const detail = ref<ScribeSkillItem | null>(null)
const activeTab = ref<'read' | 'edit' | 'install'>('read')

const loadList = async (keepCode?: string) => {
  loading.value = true
  loadFailed.value = false
  try {
    const res = await fetchScribeSkills({
      keyword: filterKeyword.value.trim() || undefined,
      status: filterStatus.value === 'all' ? undefined : Number(filterStatus.value),
      triggerType: filterTrigger.value === 'ALL' ? undefined : filterTrigger.value,
      includeAll: filterScope.value === 'all',
    })
    items.value = res.items ?? []
    stats.value = res.stats ?? { total: 0, filtered: 0, enabledCount: 0, autoCount: 0, scribeCount: 0 }

    const target =
      (keepCode && items.value.some((i) => i.skillCode === keepCode) && keepCode) ||
      (selectedCode.value && items.value.some((i) => i.skillCode === selectedCode.value) && selectedCode.value) ||
      items.value[0]?.skillCode ||
      ''
    selectedCode.value = target
    if (target) {
      await loadDetail(target)
    } else {
      detail.value = null
    }
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

const loadDetail = async (code: string) => {
  if (!code) return
  detailLoading.value = true
  try {
    const data = await fetchScribeSkillDetail(code)
    detail.value = data
    syncEditForm(data)
  } catch {
    ElMessage.error('加载技能详情失败')
  } finally {
    detailLoading.value = false
  }
}

const selectSkill = (code: string) => {
  if (code === selectedCode.value && detail.value?.skillCode === code) return
  selectedCode.value = code
  void loadDetail(code)
}

watch([filterScope, filterStatus, filterTrigger], () => {
  void loadList()
})

let kwTimer: ReturnType<typeof setTimeout> | null = null
watch(filterKeyword, () => {
  if (kwTimer) clearTimeout(kwTimer)
  kwTimer = setTimeout(() => {
    void loadList()
  }, 240)
})

onMounted(() => {
  void loadList()
})

// ----------------------------------------------------------------- 编辑与状态切换

const editForm = reactive({
  name: '',
  description: '',
  instructions: '',
  triggerType: 'MANUAL' as SkillTriggerType,
  toolCodesText: '',
  mcpServersText: 'nebula-scribe',
  sortNo: 100,
  status: 1,
  remark: '',
})

const saving = ref(false)
const deleting = ref(false)
const togglingCode = ref('')

const syncEditForm = (s: ScribeSkillItem) => {
  editForm.name = s.name || ''
  editForm.description = s.description || ''
  editForm.instructions = s.instructions || ''
  editForm.triggerType = s.triggerType || 'MANUAL'
  editForm.toolCodesText = (s.toolCodes ?? []).join(', ')
  editForm.mcpServersText = (s.mcpServerCodes ?? ['nebula-scribe']).join(', ')
  editForm.sortNo = s.sortNo ?? 100
  editForm.status = s.status ?? 1
  editForm.remark = s.remark || ''
}

const splitCsv = (raw: string) =>
  raw
    .split(/[,，\n\s]+/)
    .map((s) => s.trim())
    .filter(Boolean)

const onSaveEdit = async () => {
  if (!detail.value || !detail.value.editable) return
  if (!editForm.name.trim() || !editForm.instructions.trim()) {
    ElMessage.warning('技能名称与 Markdown 指令正文不能为空')
    return
  }
  saving.value = true
  try {
    const saved = await saveScribeSkill({
      skillCode: detail.value.skillCode,
      name: editForm.name.trim(),
      description: editForm.description.trim(),
      instructions: editForm.instructions,
      triggerType: editForm.triggerType,
      toolCodes: splitCsv(editForm.toolCodesText),
      mcpServerCodes: splitCsv(editForm.mcpServersText),
      sortNo: editForm.sortNo,
      status: editForm.status,
      remark: editForm.remark.trim(),
    })
    detail.value = saved
    syncEditForm(saved)
    await loadList(saved.skillCode)
    ElMessage.success('已保存至共享表 ai_skill，后台 Manager 与 MCP 实时同步')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存技能失败')
  } finally {
    saving.value = false
  }
}

const onToggleStatus = async (item: ScribeSkillItem, enabled: boolean) => {
  if (!item.editable) return
  togglingCode.value = item.skillCode
  try {
    const updated = await toggleScribeSkillStatus(item.skillCode, enabled ? 1 : 0)
    if (detail.value?.skillCode === updated.skillCode) {
      detail.value = updated
      syncEditForm(updated)
    }
    await loadList(selectedCode.value)
    ElMessage.success(enabled ? `已启用「${updated.name}」` : `已停用「${updated.name}」`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '切换状态失败')
  } finally {
    togglingCode.value = ''
  }
}

const onDeleteSkill = async () => {
  if (!detail.value || !detail.value.editable) return
  deleting.value = true
  try {
    const res = await deleteScribeSkill(detail.value.skillCode)
    ElMessage.success(res.message || '已删除制片技能')
    await loadList()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '删除技能失败')
  } finally {
    deleting.value = false
  }
}

// ----------------------------------------------------------------- 新建技能弹窗

const createOpen = ref(false)
const creating = ref(false)
const createForm = reactive({
  skillCode: 'SCRIBE_',
  name: '',
  description: '',
  triggerType: 'MANUAL' as SkillTriggerType,
  toolCodesText: 'get_episode_pack, select_shot_take',
  sortNo: 60,
  remark: '',
  instructions: '# 新制片技能规范\n\n## 核心步骤\n1. 先读取上下文\n2. 执行质量闸门核查\n',
})

const openCreateDialog = () => {
  createForm.skillCode = 'SCRIBE_'
  createForm.name = ''
  createForm.description = ''
  createForm.triggerType = 'MANUAL'
  createForm.toolCodesText = 'get_episode_pack, select_shot_take'
  createForm.sortNo = 60
  createForm.remark = ''
  createForm.instructions = '# 新制片技能规范\n\n## 核心步骤\n1. 先读取上下文\n2. 执行质量闸门核查\n'
  createOpen.value = true
}

const submitCreate = async () => {
  const code = createForm.skillCode.trim().toUpperCase()
  if (!code.startsWith('SCRIBE_') || code.length <= 'SCRIBE_'.length) {
    ElMessage.warning('技能编码必须以 SCRIBE_ 开头并填写具体后缀')
    return
  }
  if (!createForm.name.trim() || !createForm.instructions.trim()) {
    ElMessage.warning('请填写技能名称和 Markdown 规范正文')
    return
  }
  creating.value = true
  try {
    const created = await saveScribeSkill({
      skillCode: code,
      name: createForm.name.trim(),
      description: createForm.description.trim(),
      instructions: createForm.instructions,
      triggerType: createForm.triggerType,
      toolCodes: splitCsv(createForm.toolCodesText),
      mcpServerCodes: ['nebula-scribe'],
      sortNo: createForm.sortNo,
      status: 1,
      remark: createForm.remark.trim(),
    })
    createOpen.value = false
    await loadList(created.skillCode)
    activeTab.value = 'read'
    ElMessage.success(`已新建技能「${created.name}」并同步至共享 ai_skill`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '新建技能失败')
  } finally {
    creating.value = false
  }
}

// ----------------------------------------------------------------- 导出与外部 AI 安装命令

const originUrl = computed(() =>
  typeof window !== 'undefined' ? window.location.origin : 'https://scribe.orccode.com',
)

const buildSkillMdText = (s: ScribeSkillItem) => {
  const desc = (s.description || s.name || '').replace(/\r?\n/g, ' ').trim()
  return `---\nname: ${s.slug}\ndescription: >-\n  ${desc}\n---\n\n${(s.instructions || '').trim()}\n`
}

const livePublicUrl = computed(() =>
  detail.value ? `${originUrl.value}/api/scribe/skills/public/${detail.value.slug}.md` : '',
)

const mcpResourceUri = computed(() =>
  detail.value ? `scribe://skills/${detail.value.skillCode}` : '',
)

const installCliSnippet = computed(() => {
  if (!detail.value) return ''
  const slug = detail.value.slug
  const url = livePublicUrl.value
  return [
    `# 安装到项目 .agents/skills（Antigravity / Cursor / Codex / Claude Code 通用）`,
    `mkdir -p .agents/skills/${slug}`,
    `curl -fsSL "${url}" -o ".agents/skills/${slug}/SKILL.md"`,
    ``,
    `# 或安装到全局 Codex / Claude Code 用户目录`,
    `mkdir -p ~/.claude/skills/${slug}`,
    `curl -fsSL "${url}" -o "$HOME/.claude/skills/${slug}/SKILL.md"`,
  ].join('\n')
})

const copyText = async (text: string, label: string) => {
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success(`已复制${label}`)
  } catch {
    ElMessage.error('复制失败')
  }
}

const downloadSkillMd = (s: ScribeSkillItem) => {
  const blob = new Blob([buildSkillMdText(s)], { type: 'text/plain;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${s.slug}-SKILL.md`
  a.click()
  URL.revokeObjectURL(url)
}
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1 class="page-title">制片技能（Skills）</h1>
        <p class="page-subtitle">
          沉淀短剧视频工业化生产规范（G1~G4 质量闸门、定妆锁脸、拆镜节奏、首帧审图与 I2V 动静分离运镜）；与后台
          Manager「智能体 → 技能」共用 <code>ai_skill</code> 表，两端修改实时同步并自动暴露为 MCP 只读资源。
        </p>
      </div>
      <div class="head__actions">
        <ElButton type="primary" @click="openCreateDialog">
          <Icon icon="lucide:plus" class="btn-icon" />
          新建制片技能
        </ElButton>
      </div>
    </header>

    <!-- 顶部概览与筛选条 -->
    <section class="filter-bar surface" aria-label="制片技能筛选与统计">
      <div class="kpi-strip">
        <div class="kpi">
          <span class="kpi__label">技能总数</span>
          <strong class="kpi__val">{{ stats.total }}</strong>
        </div>
        <div class="kpi">
          <span class="kpi__label">已启用</span>
          <strong class="kpi__val kpi__val--ok">{{ stats.enabledCount }}</strong>
        </div>
        <div class="kpi">
          <span class="kpi__label">AUTO 常驻</span>
          <strong class="kpi__val kpi__val--brand">{{ stats.autoCount }}</strong>
        </div>
      </div>

      <div class="filter-controls">
        <ElSegmented v-model="filterScope" :options="scopeOptions" size="small" />
        <ElSegmented v-model="filterStatus" :options="statusOptions" size="small" />
        <ElSelect v-model="filterTrigger" size="small" class="filter-select" aria-label="触发方式">
          <ElOption label="全部触发方式" value="ALL" />
          <ElOption label="AUTO 常驻" value="AUTO" />
          <ElOption label="MANUAL 按需" value="MANUAL" />
        </ElSelect>
        <ElInput
          v-model="filterKeyword"
          size="small"
          clearable
          placeholder="搜编码、名称、规范内容…"
          class="filter-search"
        >
          <template #prefix>
            <Icon icon="lucide:search" class="picker-icon" />
          </template>
        </ElInput>
      </div>
    </section>

    <StateBlock v-if="loading && !items.length" state="loading" />
    <StateBlock
      v-else-if="loadFailed"
      state="error"
      description="加载制片技能失败，请检查后端服务状态。"
      action-label="重试"
      @action="loadList()"
    />

    <div v-else class="studio">
      <!-- 左侧技能目录 -->
      <aside class="roster surface" aria-label="技能列表">
        <ElEmpty v-if="items.length === 0" description="当前筛选条件下暂无技能" :image-size="64" />
        <ul v-else class="roster__list">
          <li
            v-for="item in items"
            :key="item.skillCode"
            :class="['roster-item', { 'roster-item--active': item.skillCode === selectedCode }]"
          >
            <div class="roster-item__card" @click="selectSkill(item.skillCode)">
              <div class="roster-item__top">
                <strong>{{ item.name }}</strong>
                <ElSwitch
                  v-if="item.editable"
                  :model-value="item.status === 1"
                  :loading="togglingCode === item.skillCode"
                  size="small"
                  @click.stop
                  @change="(val) => onToggleStatus(item, Boolean(val))"
                />
                <ElTag v-else size="small" :type="item.status === 1 ? 'success' : 'info'" effect="plain">
                  {{ item.status === 1 ? '启用' : '停用' }}
                </ElTag>
              </div>
              <code class="roster-item__code">{{ item.skillCode }}</code>
              <p v-if="item.remark || item.description" class="roster-item__desc">
                {{ item.remark || item.description }}
              </p>
              <div class="roster-item__tags">
                <ElTag
                  size="small"
                  :type="item.triggerType === 'AUTO' ? 'primary' : 'info'"
                  effect="plain"
                >
                  {{ item.triggerType }}
                </ElTag>
                <ElTag v-if="item.toolCodes.length" size="small" effect="plain">
                  {{ item.toolCodes.length }} 个工具
                </ElTag>
                <ElTag v-if="!item.editable" size="small" type="warning" effect="plain">
                  Manager 只读
                </ElTag>
              </div>
            </div>
          </li>
        </ul>
      </aside>

      <!-- 右侧详情工作台 -->
      <section class="workbench surface" aria-label="技能规范与编辑区">
        <StateBlock v-if="detailLoading && !detail" state="loading" />
        <ElEmpty v-else-if="!detail" description="请从左侧选择一条制片技能" :image-size="72" />

        <template v-else>
          <header class="wb-head">
            <div class="wb-head__info">
              <div class="wb-head__title-row">
                <h2>{{ detail.name }}</h2>
                <ElTag size="small" :type="detail.status === 1 ? 'success' : 'info'" effect="plain">
                  {{ detail.status === 1 ? '已启用' : '已停用' }}
                </ElTag>
                <ElTag size="small" :type="detail.triggerType === 'AUTO' ? 'primary' : 'info'" effect="plain">
                  {{ SKILL_TRIGGER_LABEL[detail.triggerType] || detail.triggerType }}
                </ElTag>
                <ElTag size="small" type="info" effect="plain">
                  {{ detail.source === 'database' ? 'ai_skill 已落库' : '内置基线' }}
                </ElTag>
              </div>
              <code class="wb-head__code">{{ detail.skillCode }} · slug: {{ detail.slug }}</code>
            </div>

            <div class="wb-head__ops">
              <ElButton size="small" @click="copyText(buildSkillMdText(detail), '标准 SKILL.md')">
                <Icon icon="lucide:copy" class="btn-icon" />
                复制 SKILL.md
              </ElButton>
              <ElButton size="small" plain @click="downloadSkillMd(detail)">
                <Icon icon="lucide:download" class="btn-icon" />
                下载 .md
              </ElButton>
              <ElPopconfirm
                v-if="detail.editable && detail.source === 'database'"
                :title="`确定删除数据库中的「${detail.name}」？内置基线将恢复默认，自定义技能将永久移除。`"
                confirm-button-text="确认删除"
                cancel-button-text="取消"
                confirm-button-type="danger"
                width="260"
                @confirm="onDeleteSkill"
              >
                <template #reference>
                  <ElButton size="small" type="danger" plain :loading="deleting">
                    <Icon icon="lucide:trash-2" class="btn-icon" />
                    删除
                  </ElButton>
                </template>
              </ElPopconfirm>
            </div>
          </header>

          <ElTabs v-model="activeTab" class="wb-tabs">
            <!-- Tab 1：规范阅读 -->
            <ElTabPane label="规范阅读" name="read">
              <div class="meta-strip">
                <p v-if="detail.description" class="meta-strip__desc">{{ detail.description }}</p>
                <div v-if="detail.toolCodes.length" class="meta-strip__tools">
                  <span class="meta-strip__label">绑定 MCP 工具：</span>
                  <ElTag v-for="t in detail.toolCodes" :key="t" size="small" type="primary" effect="plain">
                    <code>{{ t }}</code>
                  </ElTag>
                </div>
              </div>

              <div class="md-reader">
                <MdPreview :model-value="detail.instructions" :theme="mdTheme" />
              </div>
            </ElTabPane>

            <!-- Tab 2：在线编辑（双向同步 Manager ai_skill） -->
            <ElTabPane label="在线编辑（同步 ai_skill）" name="edit">
              <ElAlert
                v-if="!detail.editable"
                type="info"
                show-icon
                :closable="false"
                title="该技能属于后台其它业务模块（非 SCRIBE_ 前缀），请在 Manager 管理后台的「智能体 → 技能」中进行编辑。"
                class="mb-alert"
              />

              <div class="form-grid">
                <div class="field">
                  <label class="field__label">技能中文名称</label>
                  <ElInput v-model="editForm.name" :disabled="!detail.editable" />
                </div>
                <div class="field">
                  <label class="field__label">触发方式</label>
                  <ElSelect v-model="editForm.triggerType" :disabled="!detail.editable" style="width: 100%">
                    <ElOption label="AUTO · 自动常驻装载" value="AUTO" />
                    <ElOption label="MANUAL · 按需显式调用" value="MANUAL" />
                  </ElSelect>
                </div>
                <div class="field">
                  <label class="field__label">排序号（升序）</label>
                  <ElInputNumber v-model="editForm.sortNo" :min="0" :max="9999" :disabled="!detail.editable" style="width: 100%" />
                </div>
              </div>

              <div class="field field--full">
                <label class="field__label">技能简介与触发场景描述（写入 SKILL.md frontmatter）</label>
                <ElInput v-model="editForm.description" type="textarea" :rows="2" :disabled="!detail.editable" />
              </div>

              <div class="form-grid form-grid--2">
                <div class="field">
                  <label class="field__label">绑定 MCP 工具编码（逗号分隔）</label>
                  <ElInput
                    v-model="editForm.toolCodesText"
                    :disabled="!detail.editable"
                    placeholder="如：get_episode_pack, select_shot_take, upload_storyboard_media"
                  />
                </div>
                <div class="field">
                  <label class="field__label">阶段 / 备注说明</label>
                  <ElInput v-model="editForm.remark" :disabled="!detail.editable" placeholder="如：阶段 2 · 闸门 G3" />
                </div>
              </div>

              <div class="field field--full">
                <label class="field__label">技能指令正文（Markdown）</label>
                <ElInput
                  v-model="editForm.instructions"
                  type="textarea"
                  :rows="14"
                  resize="vertical"
                  :disabled="!detail.editable"
                />
              </div>

              <div v-if="detail.editable" class="save-bar">
                <span class="save-bar__hint">保存后立即写入共享表 <code>ai_skill</code>，后台 Manager 与 MCP 只读资源实时同步生效。</span>
                <ElButton type="primary" :loading="saving" @click="onSaveEdit">
                  保存到 ai_skill
                </ElButton>
              </div>
            </ElTabPane>

            <!-- Tab 3：外部 AI 安装与 MCP 资源接入 -->
            <ElTabPane label="AI 客户端安装与 MCP 接入" name="install">
              <div class="install-block">
                <h3>1. MCP 只读 Resource（连上 MCP 即可直接读取最新库内容）</h3>
                <div class="code-row">
                  <code>{{ mcpResourceUri }}</code>
                  <ElButton size="small" link type="primary" @click="copyText(mcpResourceUri, 'MCP Resource URI')">
                    复制 URI
                  </ElButton>
                </div>
                <p class="install-hint">
                  全量已启用制片技能目录资源：<code>scribe://skills</code>
                </p>
              </div>

              <div class="install-block">
                <h3>2. 免登录实时 UTF-8 直链（与 ai_skill 表实时同步）</h3>
                <div class="code-row">
                  <code>{{ livePublicUrl }}</code>
                  <ElButton size="small" link type="primary" @click="copyText(livePublicUrl, '实时直链')">
                    复制链接
                  </ElButton>
                </div>
              </div>

              <div class="install-block">
                <div class="install-block__head">
                  <h3>3. 一键安装到 Claude Code / Codex / Cursor / Antigravity</h3>
                  <ElButton size="small" type="primary" plain @click="copyText(installCliSnippet, '安装命令')">
                    <Icon icon="lucide:copy" class="btn-icon" />
                    复制命令
                  </ElButton>
                </div>
                <pre class="cli-box">{{ installCliSnippet }}</pre>
              </div>
            </ElTabPane>
          </ElTabs>
        </template>
      </section>
    </div>

    <!-- 新建制片技能弹窗 -->
    <ElDialog v-model="createOpen" title="新建短剧制片技能（写入共享 ai_skill）" width="660px" destroy-on-close>
      <ElForm label-position="top">
        <div class="form-grid form-grid--2">
          <ElFormItem label="技能编码（须以 SCRIBE_ 开头）" required>
            <ElInput v-model="createForm.skillCode" placeholder="如：SCRIBE_AUDIO_MIXING" />
          </ElFormItem>
          <ElFormItem label="技能中文名称" required>
            <ElInput v-model="createForm.name" placeholder="如：短剧配音与音效混音规范" />
          </ElFormItem>
          <ElFormItem label="触发方式">
            <ElSelect v-model="createForm.triggerType" style="width: 100%">
              <ElOption label="MANUAL · 按需调用" value="MANUAL" />
              <ElOption label="AUTO · 自动常驻" value="AUTO" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="排序号">
            <ElInputNumber v-model="createForm.sortNo" :min="0" :max="9999" style="width: 100%" />
          </ElFormItem>
        </div>

        <ElFormItem label="技能简介与触发词">
          <ElInput v-model="createForm.description" type="textarea" :rows="2" placeholder="描述适用阶段、质量目标与触发关键词" />
        </ElFormItem>

        <ElFormItem label="绑定 MCP 工具（逗号分隔）">
          <ElInput v-model="createForm.toolCodesText" placeholder="get_episode_pack, select_shot_take" />
        </ElFormItem>

        <ElFormItem label="规范正文（Markdown）" required>
          <ElInput v-model="createForm.instructions" type="textarea" :rows="8" />
        </ElFormItem>

        <ElFormItem label="备注说明">
          <ElInput v-model="createForm.remark" placeholder="如：阶段 5 · 音画合成规范" />
        </ElFormItem>
      </ElForm>
      <template #footer>
        <ElButton @click="createOpen = false">取消</ElButton>
        <ElButton type="primary" :loading="creating" @click="submitCreate">创建并启用</ElButton>
      </template>
    </ElDialog>
  </div>
</template>

<style scoped lang="scss">
.head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1.1rem;
}

.head__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.btn-icon {
  width: 0.92rem;
  height: 0.92rem;
  margin-right: 0.3rem;
}

.picker-icon {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-text-secondary);
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem 1rem;
  padding: 0.85rem 1rem;
  margin-bottom: 1.1rem;
}

.kpi-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 1.2rem;
}

.kpi {
  display: inline-flex;
  align-items: baseline;
  gap: 0.4rem;
}

.kpi__label {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.kpi__val {
  font-size: 1.05rem;
  font-weight: 700;
  color: var(--color-text-primary);
  font-variant-numeric: tabular-nums;
}

.kpi__val--ok {
  color: var(--color-success);
}

.kpi__val--brand {
  color: var(--color-brand);
}

.filter-controls {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
}

.filter-select {
  width: 8.8rem;
}

.filter-search {
  width: 13.5rem;
}

.studio {
  display: grid;
  grid-template-columns: 19.5rem minmax(0, 1fr);
  gap: 1.1rem;
  align-items: start;
}

.roster {
  padding: 0.75rem;
  position: sticky;
  top: 1rem;
  max-height: calc(100dvh - 10rem);
  overflow-y: auto;
}

.roster__list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.roster-item__card {
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
  padding: 0.65rem 0.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  cursor: pointer;
  transition:
    border-color 0.15s var(--ease-soft),
    background-color 0.15s var(--ease-soft);
}

.roster-item__card:hover {
  border-color: var(--color-border-strong);
}

.roster-item--active .roster-item__card {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
}

.roster-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.45rem;
}

.roster-item__top strong {
  font-size: 0.88rem;
  font-weight: 700;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.roster-item__code {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.roster-item__desc {
  margin: 0;
  font-size: 0.76rem;
  line-height: 1.45;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.roster-item__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.3rem;
}

.workbench {
  padding: 1.1rem 1.25rem;
  min-width: 0;
}

.wb-head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.75rem;
  padding-bottom: 0.85rem;
  border-bottom: 1px solid var(--color-border);
  margin-bottom: 0.65rem;
}

.wb-head__title-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}

.wb-head__title-row h2 {
  font-size: 1.1rem;
  font-weight: 700;
  margin: 0;
}

.wb-head__code {
  display: inline-block;
  margin-top: 0.25rem;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.wb-head__ops {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
}

.meta-strip {
  padding: 0.75rem 0.9rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
  margin-bottom: 0.9rem;
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.meta-strip__desc {
  margin: 0;
  font-size: 0.84rem;
  line-height: 1.55;
  color: var(--color-text-primary);
}

.meta-strip__tools {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.35rem;
}

.meta-strip__label {
  font-size: 0.76rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.md-reader {
  padding: 0.4rem 0.25rem;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  overflow-x: auto;
}

.mb-alert {
  margin-bottom: 0.85rem;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.75rem;
  margin-bottom: 0.85rem;
}

.form-grid--2 {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.field {
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
}

.field--full {
  margin-bottom: 0.85rem;
}

.field__label {
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.save-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.75rem 0.9rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
}

.save-bar__hint {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.install-block {
  padding: 0.85rem 0.95rem;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-canvas);
  margin-bottom: 0.85rem;
}

.install-block h3 {
  margin: 0 0 0.5rem;
  font-size: 0.88rem;
  font-weight: 700;
}

.install-block__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.5rem;
}

.install-block__head h3 {
  margin: 0;
}

.code-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding: 0.5rem 0.7rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  font-size: 0.8rem;
  word-break: break-all;
}

.install-hint {
  margin: 0.45rem 0 0;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.cli-box {
  margin: 0;
  padding: 0.75rem 0.9rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  font-family: var(--font-mono);
  font-size: 0.78rem;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}

@media (max-width: 1120px) {
  .studio {
    grid-template-columns: minmax(0, 1fr);
  }
  .roster {
    position: static;
    max-height: 22rem;
  }
  .form-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 680px) {
  .form-grid,
  .form-grid--2 {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
