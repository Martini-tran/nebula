<script setup lang="ts">
/**
 * 提示词工坊（/prompts）：
 * 面向短剧与小说全流程的提示词治理工作台，打通「多维分类 → 不可变版本与 Diff 回滚 → 采纳/精修反馈归因 → AI 自动生成优化版与好词提炼」。
 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElCollapse,
  ElCollapseItem,
  ElDialog,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElSegmented,
  ElSelect,
  ElTabPane,
  ElTabs,
  ElTag,
  ElTimeline,
  ElTimelineItem,
} from 'element-plus'
import StateBlock from '../../components/StateBlock.vue'
import {
  activatePromptVersion,
  autoClassifyPrompt,
  distillPromptTemplate,
  fetchPromptWorkshopDetail,
  fetchPromptWorkshopList,
  optimizePromptWithAi,
  previewRenderPrompt,
  recordPromptFeedback,
  savePromptWorkshopItem,
} from '../../api/promptWorkshop'
import {
  PROMPT_FEEDBACK_TYPE_LABEL,
  PROMPT_ISSUE_TAG_LABEL,
  PROMPT_MODEL_LABEL,
  PROMPT_ORIGIN_LABEL,
  PROMPT_STAGE_LABEL,
  PROMPT_STYLE_LABEL,
  type PromptDistillResult,
  type PromptFeedbackType,
  type PromptIssueTag,
  type PromptModelFamily,
  type PromptStage,
  type PromptStyle,
  type PromptVersionItem,
  type PromptWorkshopItem,
  type PromptWorkshopStats,
} from '../../types/promptWorkshop'

// ----------------------------------------------------------------- 筛选字典

const stageOptions = [
  { label: '全部阶段', value: 'all' },
  { label: '定妆', value: 'casting' },
  { label: '分镜', value: 'storyboard' },
  { label: '视频', value: 'video' },
  { label: '封面', value: 'cover' },
  { label: '写作', value: 'writing' },
  { label: '记忆', value: 'memory' },
  { label: '评审', value: 'review' },
]

const stageSelectList = Object.entries(PROMPT_STAGE_LABEL) as Array<[PromptStage, string]>
const styleSelectList = Object.entries(PROMPT_STYLE_LABEL) as Array<[PromptStyle, string]>
const modelSelectList = Object.entries(PROMPT_MODEL_LABEL) as Array<[PromptModelFamily, string]>
const issueTagList = Object.entries(PROMPT_ISSUE_TAG_LABEL) as Array<[PromptIssueTag, string]>
const feedbackTypeList = Object.entries(PROMPT_FEEDBACK_TYPE_LABEL) as Array<[PromptFeedbackType, string]>

const filterStage = ref('all')
const filterStyle = ref('all')
const filterModel = ref('all')
const filterKeyword = ref('')

// ----------------------------------------------------------------- 列表与选中详情状态

const loading = ref(true)
const loadFailed = ref(false)
const items = ref<PromptWorkshopItem[]>([])
const stats = ref<PromptWorkshopStats>({
  total: 0,
  filtered: 0,
  attentionCount: 0,
  draftCount: 0,
  byStage: {},
})

const selectedCode = ref('')
const detailLoading = ref(false)
const detail = ref<PromptWorkshopItem | null>(null)
const activeTab = ref<'editor' | 'versions' | 'optimize'>('editor')

const loadList = async (keepCode?: string) => {
  loading.value = true
  loadFailed.value = false
  try {
    const res = await fetchPromptWorkshopList({
      stage: filterStage.value !== 'all' ? filterStage.value : undefined,
      style: filterStyle.value !== 'all' ? filterStyle.value : undefined,
      modelFamily: filterModel.value !== 'all' ? filterModel.value : undefined,
      keyword: filterKeyword.value.trim() || undefined,
    })
    items.value = res.items ?? []
    stats.value = res.stats ?? { total: 0, filtered: 0, attentionCount: 0, draftCount: 0, byStage: {} }

    const target =
      (keepCode && items.value.some((i) => i.promptCode === keepCode) && keepCode) ||
      (selectedCode.value && items.value.some((i) => i.promptCode === selectedCode.value) && selectedCode.value) ||
      items.value[0]?.promptCode ||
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
    const data = await fetchPromptWorkshopDetail(code)
    detail.value = data
    syncEditFormFromDetail(data)
    initDiffSelection(data.versions ?? [])
  } catch {
    ElMessage.error('加载提示词详情失败')
  } finally {
    detailLoading.value = false
  }
}

const selectPrompt = (code: string) => {
  if (code === selectedCode.value && detail.value?.promptCode === code) return
  selectedCode.value = code
  void loadDetail(code)
}

watch([filterStage, filterStyle, filterModel], () => {
  void loadList()
})

let kwTimer: ReturnType<typeof setTimeout> | null = null
watch(filterKeyword, () => {
  if (kwTimer) clearTimeout(kwTimer)
  kwTimer = setTimeout(() => {
    void loadList()
  }, 260)
})

onMounted(() => {
  void loadList()
})

// ----------------------------------------------------------------- 模板编辑与实时渲染

const editForm = reactive({
  name: '',
  role: 'user',
  stage: 'general' as PromptStage,
  style: 'general' as PromptStyle,
  modelFamily: 'general' as PromptModelFamily,
  tagsText: '',
  content: '',
  negativePrompt: '',
  remark: '',
  changeLog: '',
})

const saving = ref(false)
const classifying = ref(false)
const renderCollapse = ref<string[]>([])
const previewVarValues = ref<Record<string, string>>({})
const renderedOutput = ref('')
const rendering = ref(false)

const syncEditFormFromDetail = (d: PromptWorkshopItem) => {
  editForm.name = d.name || ''
  editForm.role = d.role || 'user'
  editForm.stage = d.stage || 'general'
  editForm.style = d.style || 'general'
  editForm.modelFamily = d.modelFamily || 'general'
  editForm.tagsText = (d.tags ?? []).join('，')
  editForm.content = d.content || ''
  editForm.negativePrompt = d.negativePrompt || ''
  editForm.remark = d.remark || ''
  editForm.changeLog = ''

  const vars: Record<string, string> = {}
  for (const v of d.variables ?? []) {
    vars[v.name] = previewVarValues.value[v.name] ?? ''
  }
  previewVarValues.value = vars
  renderedOutput.value = ''
}

const parseTagsInput = (raw: string) =>
  raw
    .split(/[,，、\s]+/)
    .map((s) => s.trim())
    .filter(Boolean)
    .slice(0, 8)

const onSaveEdit = async (saveAsDraft: boolean) => {
  if (!detail.value) return
  if (!editForm.content.trim()) {
    ElMessage.warning('提示词正文不能为空')
    return
  }
  saving.value = true
  try {
    const updated = await savePromptWorkshopItem({
      promptCode: detail.value.promptCode,
      name: editForm.name.trim() || detail.value.promptCode,
      role: editForm.role,
      stage: editForm.stage,
      style: editForm.style,
      modelFamily: editForm.modelFamily,
      tags: parseTagsInput(editForm.tagsText),
      content: editForm.content,
      negativePrompt: editForm.negativePrompt,
      remark: editForm.remark,
      changeLog: editForm.changeLog.trim() || (saveAsDraft ? '保存为待审候选草稿' : '人工编辑并发布生效'),
      origin: 'manual',
      saveAsDraft,
    })
    detail.value = updated
    syncEditFormFromDetail(updated)
    initDiffSelection(updated.versions ?? [])
    await loadList(updated.promptCode)
    ElMessage.success(saveAsDraft ? '已保存为候选草稿（线上生效版不受影响）' : `已发布生效（v${updated.activeVersion}），实时同步 MCP`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

const onAutoClassify = async () => {
  if (!detail.value) return
  classifying.value = true
  try {
    const updated = await autoClassifyPrompt(detail.value.promptCode)
    detail.value = updated
    syncEditFormFromDetail(updated)
    await loadList(updated.promptCode)
    ElMessage.success('已完成 AI 自动归类与标签补全')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '自动归类失败')
  } finally {
    classifying.value = false
  }
}

const onPreviewRender = async () => {
  if (!detail.value) return
  rendering.value = true
  try {
    const res = await previewRenderPrompt(detail.value.promptCode, previewVarValues.value)
    renderedOutput.value = res.renderedContent
  } catch {
    ElMessage.error('预览渲染失败')
  } finally {
    rendering.value = false
  }
}

const copyText = async (text: string, label: string) => {
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success(`已复制${label}`)
  } catch {
    ElMessage.error('复制失败')
  }
}

// ----------------------------------------------------------------- 版本历史、Diff 对比与一键发布/回滚

const diffLeftVer = ref<number | null>(null)
const diffRightVer = ref<number | null>(null)
const activatingVer = ref<number | null>(null)

const initDiffSelection = (versions: PromptVersionItem[]) => {
  if (!versions.length) {
    diffLeftVer.value = null
    diffRightVer.value = null
    return
  }
  const active = versions.find((v) => v.status === 'active') ?? versions[versions.length - 1]!
  const newest = versions[0]!
  if (newest.versionNo !== active.versionNo) {
    diffLeftVer.value = active.versionNo
    diffRightVer.value = newest.versionNo
  } else if (versions.length >= 2) {
    diffLeftVer.value = versions[1]!.versionNo
    diffRightVer.value = versions[0]!.versionNo
  } else {
    diffLeftVer.value = active.versionNo
    diffRightVer.value = active.versionNo
  }
}

const versionByNo = (no: number | null) =>
  (detail.value?.versions ?? []).find((v) => v.versionNo === no) ?? null

interface DiffLine {
  kind: 'same' | 'added' | 'removed'
  text: string
}

const diffLines = computed<DiffLine[]>(() => {
  const left = versionByNo(diffLeftVer.value)?.content ?? ''
  const right = versionByNo(diffRightVer.value)?.content ?? ''
  const a = left.split(/\r?\n/)
  const b = right.split(/\r?\n/)
  const bSet = new Set(b)
  const aSet = new Set(a)
  const out: DiffLine[] = []
  let i = 0
  let j = 0
  while (i < a.length || j < b.length) {
    if (i < a.length && j < b.length && a[i] === b[j]) {
      out.push({ kind: 'same', text: a[i]! })
      i++
      j++
    } else if (j < b.length && !aSet.has(b[j]!)) {
      out.push({ kind: 'added', text: b[j]! })
      j++
    } else if (i < a.length && !bSet.has(a[i]!)) {
      out.push({ kind: 'removed', text: a[i]! })
      i++
    } else {
      if (i < a.length) {
        out.push({ kind: 'removed', text: a[i]! })
        i++
      }
      if (j < b.length) {
        out.push({ kind: 'added', text: b[j]! })
        j++
      }
    }
  }
  return out
})

const onActivateVersion = async (versionNo: number) => {
  if (!detail.value) return
  activatingVer.value = versionNo
  try {
    const updated = await activatePromptVersion(detail.value.promptCode, versionNo)
    detail.value = updated
    syncEditFormFromDetail(updated)
    initDiffSelection(updated.versions ?? [])
    await loadList(updated.promptCode)
    ElMessage.success(`已将 v${versionNo} 发布为线上生效版本，MCP 与站内实时同步`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '版本切换失败')
  } finally {
    activatingVer.value = null
  }
}

// ----------------------------------------------------------------- 效果反馈与 AI 生成优化版

const optimizeGoal = ref('')
const optimizeGuidance = ref('')
const optimizing = ref(false)
const latestOptimizedDraft = ref<PromptVersionItem | null>(null)

const fbType = ref<PromptFeedbackType>('refine_issue')
const fbIssueTag = ref<string>('')
const fbText = ref('')
const submittingFb = ref(false)

const onSubmitFeedback = async () => {
  if (!detail.value) return
  if (fbType.value !== 'adopted' && !fbText.value.trim()) {
    ElMessage.warning('请填写具体反馈内容或精修问题')
    return
  }
  submittingFb.value = true
  try {
    await recordPromptFeedback(detail.value.promptCode, {
      feedbackType: fbType.value,
      issueTag: fbIssueTag.value || undefined,
      feedbackText: fbText.value.trim() || undefined,
    })
    fbText.value = ''
    fbIssueTag.value = ''
    await loadList(detail.value.promptCode)
    ElMessage.success('反馈已记录，已同步更新模板采纳率与缺陷画像')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '记录反馈失败')
  } finally {
    submittingFb.value = false
  }
}

const onOptimizeWithAi = async () => {
  if (!detail.value) return
  optimizing.value = true
  latestOptimizedDraft.value = null
  try {
    const draft = await optimizePromptWithAi(detail.value.promptCode, {
      goal: optimizeGoal.value.trim() || undefined,
      extraGuidance: optimizeGuidance.value.trim() || undefined,
      autoClassify: true,
    })
    latestOptimizedDraft.value = draft
    const code = detail.value.promptCode
    await loadList(code)
    diffLeftVer.value = detail.value?.activeVersion ?? 1
    diffRightVer.value = draft.versionNo
    ElMessage.success(`已生成候选优化草稿 v${draft.versionNo}（未影响线上版本），请对比确认后发布`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : 'AI 优化失败')
  } finally {
    optimizing.value = false
  }
}

const jumpToDiffForDraft = (verNo: number) => {
  if (detail.value) {
    diffLeftVer.value = detail.value.activeVersion
    diffRightVer.value = verNo
  }
  activeTab.value = 'versions'
}

// ----------------------------------------------------------------- 新建模板弹窗

const createOpen = ref(false)
const creating = ref(false)
const createForm = reactive({
  promptCode: 'scribe.custom.',
  name: '',
  role: 'user',
  stage: 'storyboard' as PromptStage,
  style: 'general' as PromptStyle,
  modelFamily: 'gemini_image' as PromptModelFamily,
  tagsText: '',
  content: '',
  negativePrompt: '',
  remark: '',
})

const openCreateDialog = () => {
  createForm.promptCode = 'scribe.custom.'
  createForm.name = ''
  createForm.role = 'user'
  createForm.stage = 'storyboard'
  createForm.style = 'general'
  createForm.modelFamily = 'gemini_image'
  createForm.tagsText = ''
  createForm.content = ''
  createForm.negativePrompt = ''
  createForm.remark = ''
  createOpen.value = true
}

const submitCreate = async () => {
  const code = createForm.promptCode.trim()
  if (!code.startsWith('scribe.') || code.length <= 'scribe.'.length) {
    ElMessage.warning('提示词编码必须以 scribe. 开头并填写具体后缀')
    return
  }
  if (!createForm.content.trim()) {
    ElMessage.warning('请填写提示词模板正文')
    return
  }
  creating.value = true
  try {
    const created = await savePromptWorkshopItem({
      promptCode: code,
      name: createForm.name.trim() || code,
      role: createForm.role,
      stage: createForm.stage,
      style: createForm.style,
      modelFamily: createForm.modelFamily,
      tags: parseTagsInput(createForm.tagsText),
      content: createForm.content,
      negativePrompt: createForm.negativePrompt,
      remark: createForm.remark,
      changeLog: '新建提示词模板',
      origin: 'manual',
      saveAsDraft: false,
    })
    createOpen.value = false
    await loadList(created.promptCode)
    ElMessage.success(`已新建并发布模板「${created.name}」`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '新建模板失败')
  } finally {
    creating.value = false
  }
}

// ----------------------------------------------------------------- 好词一键提炼成模板弹窗

const distillOpen = ref(false)
const distilling = ref(false)
const distillRaw = ref('')
const distillInstruction = ref('')
const distillTargetCode = ref('')
const distillTargetName = ref('')
const distillResult = ref<PromptDistillResult | null>(null)

const openDistillDialog = () => {
  distillRaw.value = ''
  distillInstruction.value = ''
  distillTargetCode.value = ''
  distillTargetName.value = ''
  distillResult.value = null
  distillOpen.value = true
}

const runDistill = async (saveAsDraft: boolean) => {
  if (!distillRaw.value.trim()) {
    ElMessage.warning('请先粘贴一段效果出色的原始提示词')
    return
  }
  distilling.value = true
  try {
    const res = await distillPromptTemplate({
      rawPrompt: distillRaw.value,
      instruction: distillInstruction.value.trim() || undefined,
      targetPromptCode: distillTargetCode.value.trim() || undefined,
      targetName: distillTargetName.value.trim() || undefined,
      saveAsDraft,
    })
    distillResult.value = res
    if (saveAsDraft && res.saved) {
      distillOpen.value = false
      await loadList(res.saved.promptCode)
      ElMessage.success(`已提炼并入库模板「${res.saved.name}」`)
    } else {
      ElMessage.success('已提炼参数化模板，请检查后点击入库')
    }
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '提炼失败')
  } finally {
    distilling.value = false
  }
}

const healthTagType = (status: PromptWorkshopItem['healthStatus']) => {
  if (status === 'attention') return 'warning'
  if (status === 'healthy') return 'success'
  return 'info'
}

const healthLabel = (item: PromptWorkshopItem) => {
  if (item.healthStatus === 'attention') {
    return item.adoptionRate != null ? `建议优化 · 采纳 ${item.adoptionRate}%` : `建议优化 · 精修 ${item.refineCount} 次`
  }
  if (item.adoptionRate != null) return `采纳率 ${item.adoptionRate}%`
  if (item.refineCount > 0) return `精修 ${item.refineCount} 次`
  return '待积累样本'
}

const versionStatusType = (status: PromptVersionItem['status']) => {
  if (status === 'active') return 'success'
  if (status === 'draft') return 'warning'
  return 'info'
}

const versionStatusLabel = (status: PromptVersionItem['status']) => {
  if (status === 'active') return '线上生效'
  if (status === 'draft') return '待审草稿'
  return '历史归档'
}
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1 class="page-title">提示词工坊</h1>
        <p class="page-subtitle">
          按创作阶段、画风与模型多维分类沉淀提示词，自动保留不可变版本快照、采集精修反馈，并支持 AI 持续诊断生成优化候选版（实时同步 MCP 原生 Prompts）。
        </p>
      </div>
      <div class="head__actions">
        <ElButton @click="openDistillDialog">
          <Icon icon="lucide:wand-sparkles" class="btn-icon" />
          好词提炼成模板
        </ElButton>
        <ElButton type="primary" @click="openCreateDialog">
          <Icon icon="lucide:plus" class="btn-icon" />
          新建提示词
        </ElButton>
      </div>
    </header>

    <!-- 顶部概览与多维筛选栏 -->
    <section class="filter-bar surface" aria-label="提示词分类筛选与健康度概览">
      <div class="filter-bar__top">
        <div class="kpi-strip">
          <div class="kpi">
            <span class="kpi__label">模板总数</span>
            <strong class="kpi__val">{{ stats.total }}</strong>
          </div>
          <div class="kpi">
            <span class="kpi__label">建议优化</span>
            <strong :class="['kpi__val', { 'kpi__val--warn': stats.attentionCount > 0 }]">
              {{ stats.attentionCount }}
            </strong>
          </div>
          <div class="kpi">
            <span class="kpi__label">待审草稿</span>
            <strong :class="['kpi__val', { 'kpi__val--brand': stats.draftCount > 0 }]">
              {{ stats.draftCount }}
            </strong>
          </div>
        </div>

        <div class="filter-controls">
          <ElSelect v-model="filterStyle" size="small" class="filter-select" aria-label="画风筛选">
            <ElOption label="全部画风" value="all" />
            <ElOption v-for="[val, label] in styleSelectList" :key="val" :label="label" :value="val" />
          </ElSelect>

          <ElSelect v-model="filterModel" size="small" class="filter-select" aria-label="模型筛选">
            <ElOption label="全部模型" value="all" />
            <ElOption v-for="[val, label] in modelSelectList" :key="val" :label="label" :value="val" />
          </ElSelect>

          <ElInput
            v-model="filterKeyword"
            size="small"
            clearable
            placeholder="搜编码、名称、标签或正文…"
            class="filter-search"
          >
            <template #prefix>
              <Icon icon="lucide:search" class="picker-icon" />
            </template>
          </ElInput>
        </div>
      </div>

      <div class="filter-bar__stages">
        <ElSegmented v-model="filterStage" :options="stageOptions" size="small" />
      </div>
    </section>

    <StateBlock v-if="loading && !items.length" state="loading" />
    <StateBlock
      v-else-if="loadFailed"
      state="error"
      description="加载提示词工坊失败，请检查后端服务状态。"
      action-label="重试"
      @action="loadList()"
    />

    <!-- 主工作区：左侧模板花名册 + 右侧编辑/版本/优化工作台 -->
    <div v-else class="studio">
      <aside class="roster surface" aria-label="提示词列表">
        <ElEmpty v-if="items.length === 0" description="当前筛选条件下暂无提示词模板" :image-size="64" />
        <ul v-else class="roster__list">
          <li
            v-for="item in items"
            :key="item.promptCode"
            :class="['roster-item', { 'roster-item--active': item.promptCode === selectedCode }]"
          >
            <button type="button" class="roster-item__btn" @click="selectPrompt(item.promptCode)">
              <div class="roster-item__top">
                <strong>{{ item.name || item.promptCode }}</strong>
                <span class="ver-pill">v{{ item.activeVersion }}</span>
              </div>
              <code class="roster-item__code">{{ item.promptCode }}</code>
              <div class="roster-item__tags">
                <ElTag size="small" type="info" effect="plain">
                  {{ PROMPT_STAGE_LABEL[item.stage] || item.stage }}
                </ElTag>
                <ElTag size="small" effect="plain">
                  {{ PROMPT_MODEL_LABEL[item.modelFamily] || item.modelFamily }}
                </ElTag>
                <ElTag v-if="item.latestDraftVersion" size="small" type="warning" effect="dark">
                  草稿 v{{ item.latestDraftVersion }}
                </ElTag>
              </div>
              <div class="roster-item__foot">
                <ElTag size="small" :type="healthTagType(item.healthStatus)" effect="plain">
                  {{ healthLabel(item) }}
                </ElTag>
                <span class="roster-item__meta">{{ item.versionCount }} 个版本</span>
              </div>
            </button>
          </li>
        </ul>
      </aside>

      <section class="workbench surface" aria-label="提示词详情工作台">
        <StateBlock v-if="detailLoading && !detail" state="loading" />
        <ElEmpty v-else-if="!detail" description="请从左侧选择一条提示词模板" :image-size="72" />

        <template v-else>
          <header class="wb-head">
            <div class="wb-head__info">
              <div class="wb-head__title-row">
                <h2>{{ detail.name }}</h2>
                <ElTag size="small" type="success" effect="plain">生效中 v{{ detail.activeVersion }}</ElTag>
                <ElTag
                  v-if="detail.latestDraftVersion"
                  size="small"
                  type="warning"
                  effect="dark"
                  class="clickable-tag"
                  @click="jumpToDiffForDraft(detail.latestDraftVersion)"
                >
                  待审草稿 v{{ detail.latestDraftVersion }}（点击对比）
                </ElTag>
                <ElTag size="small" :type="healthTagType(detail.healthStatus)" effect="plain">
                  {{ healthLabel(detail) }}
                </ElTag>
              </div>
              <code class="wb-head__code">{{ detail.promptCode }}</code>
            </div>

            <div class="wb-head__ops">
              <ElButton size="small" :loading="classifying" @click="onAutoClassify">
                <Icon icon="lucide:tags" class="btn-icon" />
                AI 自动归类打标
              </ElButton>
              <ElButton size="small" type="primary" plain @click="activeTab = 'optimize'">
                <Icon icon="lucide:sparkles" class="btn-icon" />
                AI 诊断优化
              </ElButton>
            </div>
          </header>

          <ElTabs v-model="activeTab" class="wb-tabs">
            <!-- Tab 1：模板编辑与实时预览 -->
            <ElTabPane label="模板编辑与渲染预览" name="editor">
              <div class="form-grid">
                <div class="field">
                  <label class="field__label">模板中文名称</label>
                  <ElInput v-model="editForm.name" placeholder="如：短剧分镜首帧生图提示词模板" />
                </div>

                <div class="field">
                  <label class="field__label">消息角色</label>
                  <ElSelect v-model="editForm.role" style="width: 100%">
                    <ElOption label="user（用户指令/生图模板）" value="user" />
                    <ElOption label="system（系统角色约束）" value="system" />
                    <ElOption label="assistant（示例回复）" value="assistant" />
                  </ElSelect>
                </div>

                <div class="field">
                  <label class="field__label">创作阶段</label>
                  <ElSelect v-model="editForm.stage" style="width: 100%">
                    <ElOption v-for="[val, label] in stageSelectList" :key="val" :label="label" :value="val" />
                  </ElSelect>
                </div>

                <div class="field">
                  <label class="field__label">适配画风 / 题材</label>
                  <ElSelect v-model="editForm.style" style="width: 100%">
                    <ElOption v-for="[val, label] in styleSelectList" :key="val" :label="label" :value="val" />
                  </ElSelect>
                </div>

                <div class="field">
                  <label class="field__label">适配模型家族</label>
                  <ElSelect v-model="editForm.modelFamily" style="width: 100%">
                    <ElOption v-for="[val, label] in modelSelectList" :key="val" :label="label" :value="val" />
                  </ElSelect>
                </div>

                <div class="field">
                  <label class="field__label">分类标签（逗号分隔）</label>
                  <ElInput v-model="editForm.tagsText" placeholder="如：古风电影，角色一致性，竖屏9:16" />
                </div>
              </div>

              <div class="field field--full">
                <div class="field__head">
                  <label class="field__label">提示词正文模板（支持 &#123;&#123;变量名&#125;&#125; 占位符）</label>
                  <ElButton size="small" link type="primary" @click="copyText(editForm.content, '模板正文')">
                    <Icon icon="lucide:copy" class="btn-icon" />
                    复制正文
                  </ElButton>
                </div>
                <ElInput
                  v-model="editForm.content"
                  type="textarea"
                  :rows="9"
                  resize="vertical"
                  placeholder="编写模板正文，系统会自动识别 {{变量名}} 占位符…"
                />
              </div>

              <div class="form-grid form-grid--2">
                <div class="field">
                  <label class="field__label">默认负向排除词（生图 / 视频适用）</label>
                  <ElInput
                    v-model="editForm.negativePrompt"
                    type="textarea"
                    :rows="3"
                    placeholder="如：多手指, 肢体畸变, 画面文字, 水印"
                  />
                </div>
                <div class="field">
                  <label class="field__label">适用场景备注</label>
                  <ElInput
                    v-model="editForm.remark"
                    type="textarea"
                    :rows="3"
                    placeholder="说明适用环节与注意事项，同步展示给 MCP 客户端"
                  />
                </div>
              </div>

              <div class="save-bar">
                <ElInput
                  v-model="editForm.changeLog"
                  placeholder="本次修改变更说明（选填，记入不可变版本历史）"
                  class="save-bar__log"
                />
                <div class="save-bar__btns">
                  <ElButton :loading="saving" @click="onSaveEdit(true)">
                    存为候选草稿
                  </ElButton>
                  <ElButton type="primary" :loading="saving" @click="onSaveEdit(false)">
                    发布为新版本
                  </ElButton>
                </div>
              </div>

              <!-- 实时变量渲染预览 -->
              <ElCollapse v-model="renderCollapse" class="render-collapse">
                <ElCollapseItem title="实时变量测试与渲染预览" name="preview">
                  <div v-if="(detail.variables ?? []).length" class="var-grid">
                    <div v-for="v in detail.variables" :key="v.name" class="field">
                      <label class="field__label">
                        <code>{{ v.name }}</code>
                        <span v-if="v.description" class="field__hint">{{ v.description }}</span>
                      </label>
                      <ElInput v-model="previewVarValues[v.name]" size="small" :placeholder="`输入 ${v.name} 测试值`" />
                    </div>
                  </div>
                  <p v-else class="muted-note">当前模板未声明动态变量，可直接渲染预览。</p>

                  <div class="render-actions">
                    <ElButton size="small" type="primary" plain :loading="rendering" @click="onPreviewRender">
                      <Icon icon="lucide:play" class="btn-icon" />
                      渲染预览
                    </ElButton>
                    <ElButton
                      v-if="renderedOutput"
                      size="small"
                      link
                      type="primary"
                      @click="copyText(renderedOutput, '渲染成品')"
                    >
                      复制渲染结果
                    </ElButton>
                  </div>

                  <pre v-if="renderedOutput" class="rendered-box">{{ renderedOutput }}</pre>
                </ElCollapseItem>
              </ElCollapse>
            </ElTabPane>

            <!-- Tab 2：不可变版本历史与行级 Diff 回滚 -->
            <ElTabPane :label="`版本历史与对比 (${detail.versions?.length ?? 1})`" name="versions">
              <div class="diff-toolbar">
                <div class="diff-pickers">
                  <span class="diff-label">对照基准 A：</span>
                  <ElSelect v-model="diffLeftVer" size="small" style="width: 10.5rem">
                    <ElOption
                      v-for="v in detail.versions ?? []"
                      :key="v.versionNo"
                      :label="`v${v.versionNo} · ${versionStatusLabel(v.status)}`"
                      :value="v.versionNo"
                    />
                  </ElSelect>

                  <span class="diff-label">目标版本 B：</span>
                  <ElSelect v-model="diffRightVer" size="small" style="width: 10.5rem">
                    <ElOption
                      v-for="v in detail.versions ?? []"
                      :key="v.versionNo"
                      :label="`v${v.versionNo} · ${versionStatusLabel(v.status)}`"
                      :value="v.versionNo"
                    />
                  </ElSelect>
                </div>

                <ElPopconfirm
                  v-if="diffRightVer && diffRightVer !== detail.activeVersion"
                  :title="`确认将 v${diffRightVer} 发布为线上生效版本？将立即同步站内与 MCP。`"
                  confirm-button-text="确认发布"
                  cancel-button-text="取消"
                  @confirm="onActivateVersion(diffRightVer)"
                >
                  <template #reference>
                    <ElButton size="small" type="primary" :loading="activatingVer === diffRightVer">
                      将 v{{ diffRightVer }} 发布为生效版
                    </ElButton>
                  </template>
                </ElPopconfirm>
              </div>

              <div class="diff-box" aria-label="双版本文本差异对比">
                <div
                  v-for="(line, idx) in diffLines"
                  :key="idx"
                  :class="['diff-line', `diff-line--${line.kind}`]"
                >
                  <span class="diff-line__sign">
                    {{ line.kind === 'added' ? '+' : line.kind === 'removed' ? '-' : ' ' }}
                  </span>
                  <span class="diff-line__text">{{ line.text || ' ' }}</span>
                </div>
              </div>

              <h3 class="section-subhead">版本快照时间线</h3>
              <ElTimeline class="ver-timeline">
                <ElTimelineItem
                  v-for="ver in detail.versions ?? []"
                  :key="ver.versionNo"
                  :type="ver.status === 'active' ? 'success' : ver.status === 'draft' ? 'warning' : 'info'"
                  :timestamp="ver.createTime ? ver.createTime.replace('T', ' ').slice(0, 19) : '基线版本'"
                  placement="top"
                >
                  <div class="ver-card">
                    <div class="ver-card__top">
                      <div class="ver-card__badges">
                        <strong>v{{ ver.versionNo }}</strong>
                        <ElTag size="small" :type="versionStatusType(ver.status)" effect="plain">
                          {{ versionStatusLabel(ver.status) }}
                        </ElTag>
                        <ElTag size="small" type="info" effect="plain">
                          {{ PROMPT_ORIGIN_LABEL[ver.origin] || ver.origin }}
                        </ElTag>
                      </div>
                      <div class="ver-card__ops">
                        <ElButton size="small" link @click="diffLeftVer = ver.versionNo">设为 A</ElButton>
                        <ElButton size="small" link @click="diffRightVer = ver.versionNo">设为 B</ElButton>
                        <ElPopconfirm
                          v-if="ver.status !== 'active'"
                          :title="`确定切换线上生效版本为 v${ver.versionNo}？`"
                          confirm-button-text="确认切换"
                          cancel-button-text="取消"
                          @confirm="onActivateVersion(ver.versionNo)"
                        >
                          <template #reference>
                            <ElButton size="small" type="primary" link :loading="activatingVer === ver.versionNo">
                              {{ ver.status === 'draft' ? '发布生效' : '回滚到此版' }}
                            </ElButton>
                          </template>
                        </ElPopconfirm>
                      </div>
                    </div>
                    <p class="ver-card__log">{{ ver.changeLog || '无变更说明' }}</p>
                    <p v-if="ver.negativePrompt" class="ver-card__neg">
                      <span>负向词：</span>{{ ver.negativePrompt }}
                    </p>
                  </div>
                </ElTimelineItem>
              </ElTimeline>
            </ElTabPane>

            <!-- Tab 3：效果反馈归因与 AI 持续优化 -->
            <ElTabPane :label="`效果反馈与 AI 优化 (${detail.feedbacks?.length ?? 0})`" name="optimize">
              <div class="metric-cards">
                <div class="metric-card">
                  <span class="metric-card__label">选定采纳</span>
                  <strong class="metric-card__val metric-card__val--ok">{{ detail.adoptedCount }}</strong>
                </div>
                <div class="metric-card">
                  <span class="metric-card__label">淘汰重抽</span>
                  <strong class="metric-card__val">{{ detail.rejectedCount }}</strong>
                </div>
                <div class="metric-card">
                  <span class="metric-card__label">精修改图次数</span>
                  <strong class="metric-card__val metric-card__val--warn">{{ detail.refineCount }}</strong>
                </div>
                <div class="metric-card">
                  <span class="metric-card__label">首抽采纳率</span>
                  <strong class="metric-card__val">
                    {{ detail.adoptionRate != null ? `${detail.adoptionRate}%` : '—' }}
                  </strong>
                </div>
              </div>

              <div v-if="detail.issueTagCounts && Object.keys(detail.issueTagCounts).length" class="issue-bar">
                <span class="issue-bar__label">高频缺陷分布：</span>
                <ElTag
                  v-for="(cnt, tag) in detail.issueTagCounts"
                  :key="tag"
                  size="small"
                  type="warning"
                  effect="plain"
                >
                  {{ PROMPT_ISSUE_TAG_LABEL[tag as PromptIssueTag] || tag }} × {{ cnt }}
                </ElTag>
              </div>

              <!-- AI 自动诊断优化卡 -->
              <section class="ai-opt-card">
                <div class="ai-opt-card__head">
                  <div>
                    <h3>
                      <Icon icon="lucide:sparkles" class="btn-icon" />
                      AI 诊断反馈并生成 vNext 候选优化版
                    </h3>
                    <p>
                      综合当前生效模板与最近精修缺陷样本，自动修补常见翻车点并保留全部占位符。结果仅存为
                      <strong>待审草稿</strong>，绝不静默覆盖线上版。
                    </p>
                  </div>
                </div>

                <div class="ai-opt-card__form">
                  <ElInput
                    v-model="optimizeGoal"
                    placeholder="本次优化目标（可选，如：强化五指自然结构、提升古风电影布光质感）"
                  />
                  <ElInput
                    v-model="optimizeGuidance"
                    type="textarea"
                    :rows="2"
                    placeholder="补充约束或参考好词（可选）"
                  />
                  <div>
                    <ElButton type="primary" :loading="optimizing" @click="onOptimizeWithAi">
                      <Icon icon="lucide:wand-sparkles" class="btn-icon" />
                      立即生成 vNext 优化草稿
                    </ElButton>
                  </div>
                </div>

                <ElAlert
                  v-if="latestOptimizedDraft"
                  type="success"
                  show-icon
                  :closable="false"
                  class="opt-result-alert"
                >
                  <template #title>
                    已生成优化草稿 v{{ latestOptimizedDraft.versionNo }}：{{ latestOptimizedDraft.changeLog }}
                  </template>
                  <div class="opt-result-ops">
                    <ElButton size="small" plain @click="jumpToDiffForDraft(latestOptimizedDraft.versionNo)">
                      查看版本 Diff 对比
                    </ElButton>
                    <ElButton
                      size="small"
                      type="primary"
                      @click="onActivateVersion(latestOptimizedDraft.versionNo)"
                    >
                      直接发布为生效版
                    </ElButton>
                  </div>
                </ElAlert>
              </section>

              <!-- 人工记录反馈 -->
              <section class="fb-section">
                <h3 class="section-subhead">记录使用反馈（分镜精修改图也会自动回流至此）</h3>
                <div class="fb-form">
                  <ElSelect v-model="fbType" size="small" style="width: 8.5rem">
                    <ElOption v-for="[val, label] in feedbackTypeList" :key="val" :label="label" :value="val" />
                  </ElSelect>
                  <ElSelect
                    v-if="fbType === 'refine_issue' || fbType === 'rejected'"
                    v-model="fbIssueTag"
                    size="small"
                    clearable
                    placeholder="缺陷分类（可自动识别）"
                    style="width: 11.5rem"
                  >
                    <ElOption v-for="[val, label] in issueTagList" :key="val" :label="label" :value="val" />
                  </ElSelect>
                  <ElInput
                    v-model="fbText"
                    size="small"
                    placeholder="填写具体现象或精修指令，如：左手多了一根手指 / 眼神不够聚焦…"
                    style="flex: 1"
                  />
                  <ElButton size="small" type="primary" plain :loading="submittingFb" @click="onSubmitFeedback">
                    记录反馈
                  </ElButton>
                </div>

                <ElEmpty
                  v-if="!(detail.feedbacks && detail.feedbacks.length)"
                  description="还没有反馈样本。你在分镜台 / 定妆库进行精修改图，或通过 MCP 审图时，反馈会自动汇聚在这里。"
                  :image-size="60"
                />
                <ul v-else class="fb-list">
                  <li v-for="fb in detail.feedbacks" :key="fb.id" class="fb-item">
                    <div class="fb-item__top">
                      <ElTag
                        size="small"
                        :type="
                          fb.feedbackType === 'adopted'
                            ? 'success'
                            : fb.feedbackType === 'refine_issue'
                              ? 'warning'
                              : fb.feedbackType === 'rejected'
                                ? 'danger'
                                : 'info'
                        "
                        effect="plain"
                      >
                        {{ PROMPT_FEEDBACK_TYPE_LABEL[fb.feedbackType] || fb.feedbackType }}
                      </ElTag>
                      <ElTag v-if="fb.issueTag" size="small" type="info" effect="plain">
                        {{ PROMPT_ISSUE_TAG_LABEL[fb.issueTag as PromptIssueTag] || fb.issueTag }}
                      </ElTag>
                      <span v-if="fb.versionNo" class="fb-item__ver">v{{ fb.versionNo }}</span>
                      <span class="fb-item__time">
                        {{ fb.createTime ? fb.createTime.replace('T', ' ').slice(0, 16) : '' }}
                      </span>
                    </div>
                    <p v-if="fb.feedbackText" class="fb-item__text">{{ fb.feedbackText }}</p>
                  </li>
                </ul>
              </section>
            </ElTabPane>
          </ElTabs>
        </template>
      </section>
    </div>

    <!-- 新建提示词弹窗 -->
    <ElDialog v-model="createOpen" title="新建提示词模板" width="640px" destroy-on-close>
      <ElForm label-position="top">
        <div class="form-grid form-grid--2">
          <ElFormItem label="提示词编码（须以 scribe. 开头）" required>
            <ElInput v-model="createForm.promptCode" placeholder="如：scribe.image.casting.guofeng" />
          </ElFormItem>
          <ElFormItem label="模板中文名称" required>
            <ElInput v-model="createForm.name" placeholder="如：古风电影人物特写定妆模板" />
          </ElFormItem>
          <ElFormItem label="创作阶段">
            <ElSelect v-model="createForm.stage" style="width: 100%">
              <ElOption v-for="[val, label] in stageSelectList" :key="val" :label="label" :value="val" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="适配画风">
            <ElSelect v-model="createForm.style" style="width: 100%">
              <ElOption v-for="[val, label] in styleSelectList" :key="val" :label="label" :value="val" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="适配模型家族">
            <ElSelect v-model="createForm.modelFamily" style="width: 100%">
              <ElOption v-for="[val, label] in modelSelectList" :key="val" :label="label" :value="val" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="分类标签（逗号分隔）">
            <ElInput v-model="createForm.tagsText" placeholder="如：古风，特写，电影光影" />
          </ElFormItem>
        </div>

        <ElFormItem label="提示词正文（支持 {{变量名}} 占位符）" required>
          <ElInput v-model="createForm.content" type="textarea" :rows="6" placeholder="输入模板正文…" />
        </ElFormItem>

        <ElFormItem label="默认负向排除词（可选）">
          <ElInput v-model="createForm.negativePrompt" placeholder="如：多手指, 水印, 画面文字" />
        </ElFormItem>

        <ElFormItem label="备注说明（可选）">
          <ElInput v-model="createForm.remark" placeholder="一句话说明适用场景" />
        </ElFormItem>
      </ElForm>
      <template #footer>
        <ElButton @click="createOpen = false">取消</ElButton>
        <ElButton type="primary" :loading="creating" @click="submitCreate">创建并发布</ElButton>
      </template>
    </ElDialog>

    <!-- 好词一键提炼成模板弹窗 -->
    <ElDialog v-model="distillOpen" title="好词一键提炼成可复用模板" width="680px" destroy-on-close>
      <ElForm label-position="top">
        <ElFormItem label="粘贴本次效果出色的具体提示词" required>
          <ElInput
            v-model="distillRaw"
            type="textarea"
            :rows="5"
            placeholder="例如某次分镜首帧或定妆照中表现极佳的完整 Prompt，AI 会自动把具体人名/场景抽成 {{变量}}…"
          />
        </ElFormItem>
        <ElFormItem label="补充精修经验或关键技巧（可选）">
          <ElInput
            v-model="distillInstruction"
            placeholder="例如：侧逆光轮廓光 + 强调自然五指结构，人物眼睛更有神"
          />
        </ElFormItem>
        <div class="form-grid form-grid--2">
          <ElFormItem label="目标编码（留空自动生成）">
            <ElInput v-model="distillTargetCode" placeholder="scribe.custom.xxx" />
          </ElFormItem>
          <ElFormItem label="目标中文名（留空由 AI 命名）">
            <ElInput v-model="distillTargetName" placeholder="如：雨夜悬疑近景首帧模板" />
          </ElFormItem>
        </div>
      </ElForm>

      <div v-if="distillResult" class="distill-preview">
        <div class="distill-preview__head">
          <strong>{{ distillResult.name }}</strong>
          <code>{{ distillResult.promptCode }}</code>
          <ElTag size="small" type="info" effect="plain">
            {{ PROMPT_STAGE_LABEL[distillResult.stage] }} · {{ PROMPT_STYLE_LABEL[distillResult.style] }}
          </ElTag>
        </div>
        <pre class="rendered-box">{{ distillResult.content }}</pre>
        <p v-if="distillResult.negativePrompt" class="ver-card__neg">
          <span>建议负向词：</span>{{ distillResult.negativePrompt }}
        </p>
      </div>

      <template #footer>
        <ElButton @click="distillOpen = false">关闭</ElButton>
        <ElButton :loading="distilling" @click="runDistill(false)">
          AI 提炼预览
        </ElButton>
        <ElButton type="primary" :loading="distilling" @click="runDistill(true)">
          提炼并存入工坊
        </ElButton>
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
  margin-bottom: 1.15rem;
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
  flex-direction: column;
  gap: 0.75rem;
  padding: 0.85rem 1rem;
  margin-bottom: 1.1rem;
}

.filter-bar__top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
}

.kpi-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 1.25rem;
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

.kpi__val--warn {
  color: var(--color-warning);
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
  width: 14rem;
}

.filter-bar__stages {
  overflow-x: auto;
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
  gap: 0.4rem;
}

.roster-item__btn {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
  padding: 0.65rem 0.7rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  text-align: left;
  cursor: pointer;
  transition:
    border-color 0.15s var(--ease-soft),
    background-color 0.15s var(--ease-soft);
}

.roster-item__btn:hover {
  border-color: var(--color-border-strong);
}

.roster-item--active .roster-item__btn {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
}

.roster-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
}

.roster-item__top strong {
  font-size: 0.88rem;
  font-weight: 700;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ver-pill {
  font-size: 0.72rem;
  font-weight: 700;
  padding: 0.08rem 0.4rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.roster-item__code {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
  word-break: break-all;
}

.roster-item__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.3rem;
}

.roster-item__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 0.1rem;
}

.roster-item__meta {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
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

.clickable-tag {
  cursor: pointer;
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

.field__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.field__label {
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-secondary);
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
}

.field__hint {
  font-weight: 400;
  opacity: 0.8;
}

.save-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.6rem;
  padding: 0.75rem 0.85rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
  margin-bottom: 0.9rem;
}

.save-bar__log {
  flex: 1;
  min-width: 14rem;
}

.save-bar__btns {
  display: inline-flex;
  gap: 0.45rem;
}

.render-collapse {
  margin-top: 0.5rem;
}

.var-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.65rem;
  margin-bottom: 0.75rem;
}

.muted-note {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
  margin-bottom: 0.6rem;
}

.render-actions {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  margin-bottom: 0.65rem;
}

.rendered-box {
  margin: 0;
  padding: 0.75rem 0.9rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
  font-family: var(--font-mono);
  font-size: 0.8rem;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--color-text-primary);
}

/* ── 版本与 Diff ── */
.diff-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.65rem;
  margin-bottom: 0.75rem;
}

.diff-pickers {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}

.diff-label {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.diff-box {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  overflow: auto;
  max-height: 22rem;
  font-family: var(--font-mono);
  font-size: 0.78rem;
  line-height: 1.55;
  margin-bottom: 1.15rem;
}

.diff-line {
  display: flex;
  gap: 0.5rem;
  padding: 0.12rem 0.65rem;
  white-space: pre-wrap;
  word-break: break-word;
}

.diff-line--added {
  background: color-mix(in srgb, var(--color-success) 14%, transparent);
  color: var(--color-text-primary);
}

.diff-line--removed {
  background: color-mix(in srgb, var(--color-danger) 14%, transparent);
  color: var(--color-text-secondary);
  text-decoration: line-through;
}

.diff-line__sign {
  width: 0.9rem;
  flex-shrink: 0;
  font-weight: 700;
  opacity: 0.75;
}

.section-subhead {
  font-size: 0.88rem;
  font-weight: 700;
  margin: 0 0 0.7rem;
  color: var(--color-text-primary);
}

.ver-timeline {
  padding-left: 0.25rem;
}

.ver-card {
  padding: 0.65rem 0.8rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.ver-card__top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.35rem;
}

.ver-card__badges,
.ver-card__ops {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
}

.ver-card__log {
  margin: 0;
  font-size: 0.82rem;
  color: var(--color-text-primary);
  line-height: 1.5;
}

.ver-card__neg {
  margin: 0.35rem 0 0;
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.ver-card__neg span {
  font-weight: 600;
}

/* ── 效果反馈与 AI 优化 ── */
.metric-cards {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.7rem;
  margin-bottom: 0.85rem;
}

.metric-card {
  padding: 0.75rem 0.85rem;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-canvas);
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
}

.metric-card__label {
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.metric-card__val {
  font-size: 1.25rem;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.metric-card__val--ok {
  color: var(--color-success);
}

.metric-card__val--warn {
  color: var(--color-warning);
}

.issue-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.4rem;
  margin-bottom: 0.9rem;
}

.issue-bar__label {
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.ai-opt-card {
  padding: 0.95rem 1rem;
  border-radius: var(--radius-md);
  border: 1px solid color-mix(in srgb, var(--color-brand) 38%, var(--color-border));
  background: color-mix(in srgb, var(--color-brand-soft) 55%, var(--color-bg-canvas));
  margin-bottom: 1.1rem;
}

.ai-opt-card__head h3 {
  display: inline-flex;
  align-items: center;
  font-size: 0.94rem;
  font-weight: 700;
  margin: 0 0 0.25rem;
}

.ai-opt-card__head p {
  margin: 0 0 0.75rem;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
  line-height: 1.5;
}

.ai-opt-card__form {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.opt-result-alert {
  margin-top: 0.75rem;
}

.opt-result-ops {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  margin-top: 0.45rem;
}

.fb-section {
  margin-top: 0.85rem;
}

.fb-form {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
  margin-bottom: 0.85rem;
}

.fb-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.fb-item {
  padding: 0.65rem 0.8rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.fb-item__top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.4rem;
}

.fb-item__ver,
.fb-item__time {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.fb-item__time {
  margin-left: auto;
}

.fb-item__text {
  margin: 0.35rem 0 0;
  font-size: 0.82rem;
  color: var(--color-text-primary);
  line-height: 1.55;
}

.distill-preview {
  margin-top: 0.8rem;
  padding: 0.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.distill-preview__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
  margin-bottom: 0.5rem;
}

@media (max-width: 1120px) {
  .studio {
    grid-template-columns: minmax(0, 1fr);
  }
  .roster {
    position: static;
    max-height: 22rem;
  }
  .form-grid,
  .metric-cards {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 680px) {
  .form-grid,
  .form-grid--2,
  .var-grid,
  .metric-cards {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
