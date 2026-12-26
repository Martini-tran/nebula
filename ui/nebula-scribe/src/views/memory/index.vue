<script setup lang="ts">
/**
 * 作品 4 层记忆工作台（/memory）：
 * L0 文风与硬规则 + L1 单章记忆卡 + L2 伏笔账本 & 角色实体状态快照 + L3 召回测试与上下文预览。
 * 供站内 AI 写作辅助与外部 MCP 客户端（get_writing_context）共享同一套人类可编辑记忆底座。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElDialog,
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
} from 'element-plus'
import StateBlock from '../../components/StateBlock.vue'
import { fetchChapters, fetchWorks } from '../../api/work'
import { fetchLoreEntries } from '../../api/lore'
import {
  createForeshadowing,
  deleteEntityState,
  deleteForeshadowing,
  extractChapterMemory,
  fetchChapterMemories,
  fetchEntityStates,
  fetchForeshadowings,
  fetchWritingContextPack,
  fetchWritingStyle,
  saveChapterMemory,
  saveEntityState,
  saveWritingStyle,
  searchWorkMemory,
  updateForeshadowing,
} from '../../api/memory'
import type { ChapterListItem, EntityId, WorkListItem } from '../../types/work'
import type { LoreEntry } from '../../types/lore'
import {
  FORESHADOWING_PRIORITY_LABEL,
  FORESHADOWING_STATUS_LABEL,
  type ChapterMemory,
  type EntityStateSnapshot,
  type ForeshadowingItem,
  type ForeshadowingPriority,
  type ForeshadowingStatus,
  type MemoryRecallHit,
  type WritingContextPack,
} from '../../types/memory'

const loading = ref(true)
const works = ref<WorkListItem[]>([])
const activeWorkId = ref<EntityId | ''>('')
const activeTab = ref<'style' | 'chapters' | 'foreshadow' | 'states' | 'context'>('style')

const chapters = ref<ChapterListItem[]>([])
const loreList = ref<LoreEntry[]>([])
const chapterMemories = ref<ChapterMemory[]>([])
const foreshadowings = ref<ForeshadowingItem[]>([])
const entityStates = ref<EntityStateSnapshot[]>([])

// ── L0 文风表单
const styleSaving = ref(false)
const styleForm = ref({
  pov: '',
  tenseAndTone: '',
  pacingRule: '',
  tabooText: '',
  promptRules: '',
})

// ── L1 单章记忆卡弹窗
const chapterDialogOpen = ref(false)
const chapterSaving = ref(false)
const extractingChapterId = ref<string | null>(null)
const editingChapterId = ref<EntityId | null>(null)
const editingChapterTitle = ref('')
const chapterForm = ref({
  summary: '',
  keyEventsText: '',
  featuredLoreIds: [] as EntityId[],
  endingHook: '',
})

// ── L2 伏笔筛选与弹窗
const foreshadowFilter = ref<'all' | ForeshadowingStatus>('all')
const foreshadowDialogOpen = ref(false)
const foreshadowSaving = ref(false)
const editingForeshadowId = ref<EntityId | null>(null)
const foreshadowForm = ref({
  title: '',
  detail: '',
  status: 'open' as ForeshadowingStatus,
  priority: 'medium' as ForeshadowingPriority,
  plantedChapterId: '' as EntityId | '',
  payoffChapterId: '' as EntityId | '',
  payoffHint: '',
  relatedLoreIds: [] as EntityId[],
})

// ── L2 实体状态弹窗
const stateDialogOpen = ref(false)
const stateSaving = ref(false)
const stateForm = ref({
  loreEntryId: '' as EntityId | '',
  asOfChapterId: '' as EntityId | '',
  currentLocation: '',
  statusSummary: '',
  possessionsText: '',
  activeGoals: '',
  secretKnowledge: '',
})

// ── L3 召回与写作上下文预览
const recallQuery = ref('')
const recallChapterId = ref<EntityId | ''>('')
const recallLoading = ref(false)
const recallHits = ref<MemoryRecallHit[]>([])
const contextPack = ref<WritingContextPack | null>(null)

const foreshadowFilterOptions = [
  { label: '全部', value: 'all' },
  { label: '未回收', value: 'open' },
  { label: '已回收', value: 'paid_off' },
  { label: '已废弃', value: 'abandoned' },
]

const activeWork = computed(() =>
  works.value.find((w) => String(w.id) === String(activeWorkId.value)) ?? null,
)

const chapterMemoryMap = computed(() => {
  const m = new Map<string, ChapterMemory>()
  chapterMemories.value.forEach((cm) => m.set(String(cm.chapterId), cm))
  return m
})

const chapterTitleMap = computed(() => {
  const m = new Map<string, string>()
  chapters.value.forEach((c) => m.set(String(c.id), c.title))
  return m
})

const loreMap = computed(() => {
  const m = new Map<string, LoreEntry>()
  loreList.value.forEach((l) => m.set(String(l.id), l))
  return m
})

const filteredForeshadowings = computed(() =>
  foreshadowings.value.filter(
    (f) => foreshadowFilter.value === 'all' || f.status === foreshadowFilter.value,
  ),
)

const openForeshadowCount = computed(
  () => foreshadowings.value.filter((f) => f.status === 'open').length,
)

const splitLines = (text: string) =>
  text
    .split(/[\n；;]+/)
    .map((s) => s.trim())
    .filter(Boolean)

const loadWorkMemory = async (workId: EntityId) => {
  loading.value = true
  try {
    const [style, chList, lore, chMems, fsList, states] = await Promise.all([
      fetchWritingStyle(workId),
      fetchChapters(workId),
      fetchLoreEntries(workId),
      fetchChapterMemories(workId),
      fetchForeshadowings(workId),
      fetchEntityStates(workId),
    ])
    chapters.value = chList
    loreList.value = lore
    chapterMemories.value = chMems
    foreshadowings.value = fsList
    entityStates.value = states

    styleForm.value = {
      pov: style.pov ?? '',
      tenseAndTone: style.tenseAndTone ?? '',
      pacingRule: style.pacingRule ?? '',
      tabooText: (style.tabooRules ?? []).join('\n'),
      promptRules: style.promptRules ?? '',
    }

    contextPack.value = await fetchWritingContextPack(
      workId,
      { sceneHint: recallQuery.value || undefined },
      activeWork.value?.title,
    )
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  try {
    const page = await fetchWorks({ pageNum: 1, pageSize: 50, sort: 'recent' })
    works.value = page.records
    const first = works.value[0]
    if (first) {
      activeWorkId.value = first.id
    } else {
      loading.value = false
    }
  } catch {
    loading.value = false
  }
})

watch(activeWorkId, (id) => {
  if (id !== '') {
    void loadWorkMemory(id)
  }
})

// ── L0 保存
const onSaveStyle = async () => {
  if (activeWorkId.value === '') return
  styleSaving.value = true
  try {
    await saveWritingStyle(activeWorkId.value, {
      pov: styleForm.value.pov,
      tenseAndTone: styleForm.value.tenseAndTone,
      pacingRule: styleForm.value.pacingRule,
      tabooRules: splitLines(styleForm.value.tabooText),
      promptRules: styleForm.value.promptRules,
    })
    ElMessage.success('L0 文风与硬规则记忆已保存')
  } finally {
    styleSaving.value = false
  }
}

// ── L1 单章记忆卡操作
const openChapterMemoryDialog = (ch: ChapterListItem) => {
  editingChapterId.value = ch.id
  editingChapterTitle.value = ch.title
  const existing = chapterMemoryMap.value.get(String(ch.id))
  chapterForm.value = {
    summary: existing?.summary ?? ch.synopsis ?? '',
    keyEventsText: (existing?.keyEvents ?? []).join('\n'),
    featuredLoreIds: existing?.featuredLoreIds ? [...existing.featuredLoreIds] : [],
    endingHook: existing?.endingHook ?? '',
  }
  chapterDialogOpen.value = true
}

const onSaveChapterMemory = async () => {
  if (activeWorkId.value === '' || editingChapterId.value === null) return
  if (!chapterForm.value.summary.trim()) {
    ElMessage.warning('请填写本章核心剧情摘要')
    return
  }
  chapterSaving.value = true
  try {
    const saved = await saveChapterMemory(
      activeWorkId.value,
      editingChapterId.value,
      {
        summary: chapterForm.value.summary,
        keyEvents: splitLines(chapterForm.value.keyEventsText),
        featuredLoreIds: chapterForm.value.featuredLoreIds,
        endingHook: chapterForm.value.endingHook,
      },
      editingChapterTitle.value,
    )
    const idx = chapterMemories.value.findIndex((m) => String(m.chapterId) === String(saved.chapterId))
    if (idx === -1) chapterMemories.value.push(saved)
    else chapterMemories.value.splice(idx, 1, saved)
    chapterDialogOpen.value = false
    ElMessage.success('单章记忆卡已更新')
  } finally {
    chapterSaving.value = false
  }
}

const onExtractChapterMemory = async (ch: ChapterListItem) => {
  if (activeWorkId.value === '') return
  extractingChapterId.value = String(ch.id)
  try {
    const res = await extractChapterMemory(activeWorkId.value, ch.id, ch.title, true)
    const idx = chapterMemories.value.findIndex(
      (m) => String(m.chapterId) === String(res.chapterMemory.chapterId),
    )
    if (idx === -1) chapterMemories.value.push(res.chapterMemory)
    else chapterMemories.value.splice(idx, 1, res.chapterMemory)
    if (res.extractedForeshadowings.length > 0) {
      foreshadowings.value.unshift(...res.extractedForeshadowings)
    }
    if (res.updatedEntityStates.length > 0) {
      res.updatedEntityStates.forEach((st) => {
        const sIdx = entityStates.value.findIndex(
          (item) => String(item.loreEntryId) === String(st.loreEntryId),
        )
        if (sIdx === -1) entityStates.value.unshift(st)
        else entityStates.value.splice(sIdx, 1, st)
      })
    }
    const modeLabel = res.mode === 'ai' ? 'AI 模型提炼' : '本地启发式提炼'
    ElMessage.success(
      `${modeLabel}完成：已更新单章记忆卡（伏笔 +${res.extractedForeshadowings.length}，状态更新 ${res.updatedEntityStates.length}）`,
    )
  } finally {
    extractingChapterId.value = null
  }
}

// ── L2 伏笔操作
const openForeshadowDialog = (item?: ForeshadowingItem) => {
  if (item) {
    editingForeshadowId.value = item.id
    foreshadowForm.value = {
      title: item.title,
      detail: item.detail,
      status: item.status,
      priority: item.priority,
      plantedChapterId: item.plantedChapterId ?? '',
      payoffChapterId: item.payoffChapterId ?? '',
      payoffHint: item.payoffHint ?? '',
      relatedLoreIds: [...item.relatedLoreIds],
    }
  } else {
    editingForeshadowId.value = null
    foreshadowForm.value = {
      title: '',
      detail: '',
      status: 'open',
      priority: 'medium',
      plantedChapterId: chapters.value[0]?.id ?? '',
      payoffChapterId: '',
      payoffHint: '',
      relatedLoreIds: [],
    }
  }
  foreshadowDialogOpen.value = true
}

const onSaveForeshadow = async () => {
  if (activeWorkId.value === '') return
  if (!foreshadowForm.value.title.trim() || !foreshadowForm.value.detail.trim()) {
    ElMessage.warning('请填写伏笔标题和埋设细节')
    return
  }
  foreshadowSaving.value = true
  try {
    const payload = {
      title: foreshadowForm.value.title,
      detail: foreshadowForm.value.detail,
      status: foreshadowForm.value.status,
      priority: foreshadowForm.value.priority,
      plantedChapterId: foreshadowForm.value.plantedChapterId || null,
      payoffChapterId: foreshadowForm.value.payoffChapterId || null,
      payoffHint: foreshadowForm.value.payoffHint,
      relatedLoreIds: foreshadowForm.value.relatedLoreIds,
    }
    if (editingForeshadowId.value === null) {
      const created = await createForeshadowing(activeWorkId.value, payload)
      foreshadowings.value.unshift(created)
    } else {
      const updated = await updateForeshadowing(activeWorkId.value, editingForeshadowId.value, payload)
      const idx = foreshadowings.value.findIndex((f) => String(f.id) === String(updated.id))
      if (idx !== -1) foreshadowings.value.splice(idx, 1, updated)
    }
    foreshadowDialogOpen.value = false
    ElMessage.success('伏笔账本已保存')
  } finally {
    foreshadowSaving.value = false
  }
}

const onQuickPayoff = async (item: ForeshadowingItem) => {
  if (activeWorkId.value === '') return
  const updated = await updateForeshadowing(activeWorkId.value, item.id, {
    title: item.title,
    detail: item.detail,
    status: 'paid_off',
    priority: item.priority,
    plantedChapterId: item.plantedChapterId ?? null,
    payoffChapterId: chapters.value[chapters.value.length - 1]?.id ?? null,
    payoffHint: item.payoffHint ?? undefined,
    relatedLoreIds: item.relatedLoreIds,
  })
  const idx = foreshadowings.value.findIndex((f) => String(f.id) === String(updated.id))
  if (idx !== -1) foreshadowings.value.splice(idx, 1, updated)
  ElMessage.success(`已将「${item.title}」标记为已回收`)
}

const onDeleteForeshadow = async (id: EntityId) => {
  if (activeWorkId.value === '') return
  await deleteForeshadowing(activeWorkId.value, id)
  foreshadowings.value = foreshadowings.value.filter((f) => String(f.id) !== String(id))
  ElMessage.success('已删除伏笔')
}

// ── L2 实体状态操作
const openStateDialog = (snap?: EntityStateSnapshot) => {
  if (snap) {
    stateForm.value = {
      loreEntryId: snap.loreEntryId,
      asOfChapterId: snap.asOfChapterId ?? '',
      currentLocation: snap.currentLocation ?? '',
      statusSummary: snap.statusSummary,
      possessionsText: (snap.possessions ?? []).join('\n'),
      activeGoals: snap.activeGoals ?? '',
      secretKnowledge: snap.secretKnowledge ?? '',
    }
  } else {
    stateForm.value = {
      loreEntryId: loreList.value[0]?.id ?? '',
      asOfChapterId: chapters.value[chapters.value.length - 1]?.id ?? '',
      currentLocation: '',
      statusSummary: '',
      possessionsText: '',
      activeGoals: '',
      secretKnowledge: '',
    }
  }
  stateDialogOpen.value = true
}

const onSaveEntityState = async () => {
  if (activeWorkId.value === '' || !stateForm.value.loreEntryId) {
    ElMessage.warning('请选择角色或设定条目')
    return
  }
  if (!stateForm.value.statusSummary.trim()) {
    ElMessage.warning('请填写当前最新核心状态')
    return
  }
  stateSaving.value = true
  try {
    const lore = loreMap.value.get(String(stateForm.value.loreEntryId))
    const saved = await saveEntityState(
      activeWorkId.value,
      stateForm.value.loreEntryId,
      {
        asOfChapterId: stateForm.value.asOfChapterId || null,
        currentLocation: stateForm.value.currentLocation,
        statusSummary: stateForm.value.statusSummary,
        possessions: splitLines(stateForm.value.possessionsText),
        activeGoals: stateForm.value.activeGoals,
        secretKnowledge: stateForm.value.secretKnowledge,
      },
      lore ? { name: lore.name, kind: lore.kind } : undefined,
    )
    const idx = entityStates.value.findIndex((s) => String(s.loreEntryId) === String(saved.loreEntryId))
    if (idx === -1) entityStates.value.unshift(saved)
    else entityStates.value.splice(idx, 1, saved)
    stateDialogOpen.value = false
    ElMessage.success('实体最新状态快照已保存')
  } finally {
    stateSaving.value = false
  }
}

const onDeleteEntityState = async (loreEntryId: EntityId) => {
  if (activeWorkId.value === '') return
  await deleteEntityState(activeWorkId.value, loreEntryId)
  entityStates.value = entityStates.value.filter((s) => String(s.loreEntryId) !== String(loreEntryId))
  ElMessage.success('已移除状态快照')
}

// ── L3 召回与上下文预览
const onRefreshContext = async () => {
  if (activeWorkId.value === '') return
  recallLoading.value = true
  try {
    const [hits, pack] = await Promise.all([
      recallQuery.value.trim() ? searchWorkMemory(activeWorkId.value, recallQuery.value, 8) : Promise.resolve([]),
      fetchWritingContextPack(
        activeWorkId.value,
        {
          chapterId: recallChapterId.value || null,
          sceneHint: recallQuery.value || undefined,
          maxRecallHits: 6,
        },
        activeWork.value?.title,
      ),
    ])
    recallHits.value = hits
    contextPack.value = pack
  } finally {
    recallLoading.value = false
  }
}

const copyPrompt = async () => {
  const text = contextPack.value?.renderedPrompt
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制 4 层写作记忆 Prompt')
  } catch {
    ElMessage.warning('剪贴板不可用，请手动选中复制')
  }
}

const priorityTagType = (p: ForeshadowingPriority): 'danger' | 'warning' | 'info' => {
  if (p === 'high') return 'danger'
  if (p === 'medium') return 'warning'
  return 'info'
}

const statusTagType = (s: ForeshadowingStatus): 'warning' | 'success' | 'info' => {
  if (s === 'open') return 'warning'
  if (s === 'paid_off') return 'success'
  return 'info'
}
</script>

<template>
  <div class="mem-page">
    <header class="mem-head">
      <div>
        <div class="mem-head__tags">
          <ElTag type="primary" effect="light" size="small">4 层小说记忆架构</ElTag>
          <ElTag type="success" effect="plain" size="small">站内 AI 与 MCP 共用</ElTag>
          <ElTag type="info" effect="plain" size="small">
            L3 引擎：{{ contextPack?.retrieverType === 'vector_rag' ? '向量 RAG' : '关键词/实体（可插拔升级 RAG）' }}
          </ElTag>
        </div>
        <h1>作品记忆中心</h1>
        <p class="mem-head__sub">
          通过 L0 文风硬规则、L1 单章记忆卡、L2 伏笔账本与角色状态快照，让站内 AI 与外部 MCP 客户端写百章长篇不吃书、不 OOC、不错漏伏笔。
        </p>
      </div>
      <div class="mem-head__controls">
        <ElSelect v-model="activeWorkId" placeholder="选择作品" class="work-picker">
          <ElOption v-for="w in works" :key="String(w.id)" :label="w.title" :value="w.id" />
        </ElSelect>
      </div>
    </header>

    <StateBlock v-if="!loading && works.length === 0" state="empty" title="还没有作品" description="先去「我的作品」创建一部小说，即可启用 4 层记忆系统。" />

    <template v-else>
      <!-- 四层记忆健康指标栏 -->
      <section class="mem-stats" aria-label="记忆覆盖概览">
        <article class="stat-card">
          <span class="stat-card__layer">L0 文风与红线</span>
          <strong>{{ styleForm.pov || styleForm.tenseAndTone ? '已配置' : '待完善' }}</strong>
          <small>{{ splitLines(styleForm.tabooText).length }} 条红线 · 每次写作常驻注入</small>
        </article>
        <article class="stat-card">
          <span class="stat-card__layer">L1 单章记忆卡</span>
          <strong>{{ chapterMemories.length }} / {{ chapters.length }} 章</strong>
          <small>压缩历史章节，滑动窗口控 Token</small>
        </article>
        <article class="stat-card">
          <span class="stat-card__layer">L2 待回收伏笔</span>
          <strong>{{ openForeshadowCount }} 条</strong>
          <small>共 {{ foreshadowings.length }} 条伏笔 · 防挖坑忘填</small>
        </article>
        <article class="stat-card">
          <span class="stat-card__layer">L2 实体状态快照</span>
          <strong>{{ entityStates.length }} 个</strong>
          <small>记录最新位置、伤势、物品与情报边界</small>
        </article>
      </section>

      <section class="mem-panel">
        <ElTabs v-model="activeTab">
          <!-- L0 文风与硬规则 -->
          <ElTabPane label="L0 文风与规则" name="style">
            <ElAlert
              title="L0 记忆在每次站内 AI 生成和 MCP get_writing_context 中强制常驻"
              type="info"
              :closable="false"
              show-icon
              class="panel-alert"
            />
            <ElForm label-position="top" class="style-form">
              <div class="form-grid">
                <ElFormItem label="叙事视角与人称规范">
                  <ElInput v-model="styleForm.pov" placeholder="例：第三人称有限视角，紧跟主角，禁止上帝视角剧透" />
                </ElFormItem>
                <ElFormItem label="节奏与断章规范">
                  <ElInput v-model="styleForm.pacingRule" placeholder="例：每 500 字推进一个冲突，章尾留悬念卡点" />
                </ElFormItem>
              </div>
              <ElFormItem label="语言基调与文风要求">
                <ElInput
                  v-model="styleForm.tenseAndTone"
                  type="textarea"
                  :rows="2"
                  placeholder="例：冷峻克制、古风白描、短句推动节奏，突出声景与器物特写"
                />
              </ElFormItem>
              <ElFormItem label="忌讳词与红线规则（每行一条）">
                <ElInput
                  v-model="styleForm.tabooText"
                  type="textarea"
                  :rows="3"
                  placeholder="禁止现代网络热词&#10;禁止角色说出尚不知晓的秘密&#10;禁止无铺垫机械降神"
                />
              </ElFormItem>
              <ElFormItem label="补充常驻写作提示词">
                <ElInput
                  v-model="styleForm.promptRules"
                  type="textarea"
                  :rows="3"
                  placeholder="补充对白风格、打斗描写或短剧适配要求…"
                />
              </ElFormItem>
              <ElButton type="primary" :loading="styleSaving" @click="onSaveStyle">
                保存 L0 文风与硬规则
              </ElButton>
            </ElForm>
          </ElTabPane>

          <!-- L1 单章记忆卡 -->
          <ElTabPane :label="`L1 单章记忆卡 (${chapterMemories.length})`" name="chapters">
            <div v-if="chapters.length === 0" class="empty-hint">
              当前作品还没有章节，新建章节或通过 MCP 上传正文后即可为每章沉淀记忆卡。
            </div>
            <div v-else class="card-list">
              <article v-for="ch in chapters" :key="String(ch.id)" class="mem-card">
                <div class="mem-card__head">
                  <div class="mem-card__title-row">
                    <strong>{{ ch.title }}</strong>
                    <ElTag
                      v-if="!chapterMemoryMap.get(String(ch.id))"
                      type="info"
                      size="small"
                      effect="plain"
                    >
                      未建记忆卡
                    </ElTag>
                    <ElTag
                      v-else-if="chapterMemoryMap.get(String(ch.id))?.stale"
                      type="warning"
                      size="small"
                      effect="light"
                    >
                      正文已变更 · 建议刷新
                    </ElTag>
                    <ElTag v-else type="success" size="small" effect="light">已同步</ElTag>
                  </div>
                  <div class="card-actions">
                    <ElButton
                      size="small"
                      type="primary"
                      plain
                      :loading="extractingChapterId === String(ch.id)"
                      @click="onExtractChapterMemory(ch)"
                    >
                      一键提炼
                    </ElButton>
                    <ElButton size="small" plain @click="openChapterMemoryDialog(ch)">
                      {{ chapterMemoryMap.get(String(ch.id)) ? '编辑记忆卡' : '填写记忆卡' }}
                    </ElButton>
                  </div>
                </div>
                <template v-if="chapterMemoryMap.get(String(ch.id))">
                  <p class="mem-card__body">{{ chapterMemoryMap.get(String(ch.id))?.summary }}</p>
                  <div
                    v-if="(chapterMemoryMap.get(String(ch.id))?.keyEvents ?? []).length > 0"
                    class="mem-card__tags"
                  >
                    <ElTag
                      v-for="ev in chapterMemoryMap.get(String(ch.id))?.keyEvents"
                      :key="ev"
                      size="small"
                      type="info"
                      effect="plain"
                    >
                      {{ ev }}
                    </ElTag>
                  </div>
                  <p v-if="chapterMemoryMap.get(String(ch.id))?.endingHook" class="mem-card__meta">
                    <Icon icon="lucide:anchor" /> 章尾钩子：{{ chapterMemoryMap.get(String(ch.id))?.endingHook }}
                  </p>
                </template>
                <p v-else class="mem-card__empty">
                  暂无浓缩记忆卡（可手动填写，或让本地 AI 写完章节后调 MCP <code>save_chapter_memory</code> 自动沉淀）。
                </p>
              </article>
            </div>
          </ElTabPane>

          <!-- L2 伏笔账本 -->
          <ElTabPane :label="`L2 伏笔账本 (${openForeshadowCount})`" name="foreshadow">
            <div class="toolbar">
              <ElSegmented v-model="foreshadowFilter" :options="foreshadowFilterOptions" />
              <ElButton type="primary" @click="openForeshadowDialog()">
                <Icon icon="lucide:plus" class="btn-icon" />
                登记新伏笔
              </ElButton>
            </div>

            <div v-if="filteredForeshadowings.length === 0" class="empty-hint">
              当前筛选下没有伏笔记录。
            </div>
            <div v-else class="card-list">
              <article v-for="item in filteredForeshadowings" :key="String(item.id)" class="mem-card">
                <div class="mem-card__head">
                  <div class="mem-card__title-row">
                    <strong>{{ item.title }}</strong>
                    <ElTag :type="statusTagType(item.status)" size="small" effect="light">
                      {{ FORESHADOWING_STATUS_LABEL[item.status] }}
                    </ElTag>
                    <ElTag :type="priorityTagType(item.priority)" size="small" effect="plain">
                      {{ FORESHADOWING_PRIORITY_LABEL[item.priority] }}
                    </ElTag>
                  </div>
                  <div class="card-actions">
                    <ElButton
                      v-if="item.status === 'open'"
                      size="small"
                      type="success"
                      plain
                      @click="onQuickPayoff(item)"
                    >
                      标记已回收
                    </ElButton>
                    <ElButton size="small" plain @click="openForeshadowDialog(item)">编辑</ElButton>
                    <ElPopconfirm title="确认删除这条伏笔记录？" @confirm="onDeleteForeshadow(item.id)">
                      <template #reference>
                        <ElButton size="small" type="danger" text>删除</ElButton>
                      </template>
                    </ElPopconfirm>
                  </div>
                </div>
                <p class="mem-card__body">{{ item.detail }}</p>
                <div class="mem-card__footer">
                  <span v-if="item.plantedChapterId">
                    埋设：{{ chapterTitleMap.get(String(item.plantedChapterId)) ?? `#${item.plantedChapterId}` }}
                  </span>
                  <span v-if="item.payoffChapterId">
                    回收：{{ chapterTitleMap.get(String(item.payoffChapterId)) ?? `#${item.payoffChapterId}` }}
                  </span>
                  <span v-if="item.payoffHint">回收提示：{{ item.payoffHint }}</span>
                </div>
              </article>
            </div>
          </ElTabPane>

          <!-- L2 实体状态快照 -->
          <ElTabPane :label="`L2 角色与实体状态 (${entityStates.length})`" name="states">
            <div class="toolbar">
              <span class="toolbar__hint">记录每个角色/道具截至当前章的最新真相，写新章时自动覆盖旧状态，防止吃书。</span>
              <ElButton type="primary" @click="openStateDialog()">
                <Icon icon="lucide:plus" class="btn-icon" />
                新增/更新状态快照
              </ElButton>
            </div>

            <div v-if="entityStates.length === 0" class="empty-hint">
              暂未记录角色或关键道具状态快照。
            </div>
            <div v-else class="state-grid">
              <article v-for="st in entityStates" :key="String(st.loreEntryId)" class="mem-card">
                <div class="mem-card__head">
                  <div class="mem-card__title-row">
                    <strong>{{ st.loreName ?? loreMap.get(String(st.loreEntryId))?.name ?? `#${st.loreEntryId}` }}</strong>
                    <ElTag v-if="st.currentLocation" type="info" size="small" effect="plain">
                      {{ st.currentLocation }}
                    </ElTag>
                  </div>
                  <div class="card-actions">
                    <ElButton size="small" plain @click="openStateDialog(st)">更新</ElButton>
                    <ElPopconfirm title="移除该状态快照？" @confirm="onDeleteEntityState(st.loreEntryId)">
                      <template #reference>
                        <ElButton size="small" type="danger" text>删除</ElButton>
                      </template>
                    </ElPopconfirm>
                  </div>
                </div>
                <p class="mem-card__body">{{ st.statusSummary }}</p>
                <div v-if="st.possessions.length > 0" class="mem-card__tags">
                  <ElTag v-for="p in st.possessions" :key="p" size="small" type="success" effect="plain">
                    持有：{{ p }}
                  </ElTag>
                </div>
                <p v-if="st.activeGoals" class="mem-card__meta">目标：{{ st.activeGoals }}</p>
                <p v-if="st.secretKnowledge" class="mem-card__meta">情报边界：{{ st.secretKnowledge }}</p>
              </article>
            </div>
          </ElTabPane>

          <!-- L3 召回测试 & 写作上下文预览 -->
          <ElTabPane label="L3 召回与上下文预览" name="context">
            <div class="context-bar">
              <ElSelect
                v-model="recallChapterId"
                clearable
                placeholder="聚焦章节（可选，用于防剧透截断）"
                class="ctx-chapter"
              >
                <ElOption v-for="c in chapters" :key="String(c.id)" :label="c.title" :value="c.id" />
              </ElSelect>
              <ElInput
                v-model="recallQuery"
                placeholder="输入本场剧情关键词或人物名（如：断刀 柳三娘）测试 L3 召回…"
                clearable
                @keyup.enter="onRefreshContext"
              />
              <ElButton type="primary" :loading="recallLoading" @click="onRefreshContext">
                重新装配预览
              </ElButton>
              <ElButton plain :disabled="!contextPack?.renderedPrompt" @click="copyPrompt">
                复制 Prompt
              </ElButton>
            </div>

            <div v-if="recallHits.length > 0" class="recall-box">
              <h3>L3 召回命中（{{ recallHits.length }} 条）</h3>
              <div class="recall-list">
                <div v-for="hit in recallHits" :key="`${hit.sourceType}-${hit.sourceId}`" class="recall-item">
                  <div class="recall-item__head">
                    <strong>{{ hit.title }}</strong>
                    <ElTag size="small" type="primary" effect="plain">相关度 {{ hit.score }}</ElTag>
                  </div>
                  <p>{{ hit.snippet }}</p>
                </div>
              </div>
            </div>

            <div v-if="contextPack" class="prompt-preview">
              <div class="prompt-preview__bar">
                <span>
                  即将注入 AI / MCP <code>get_writing_context</code> 的完整记忆包
                </span>
                <ElTag size="small" type="info" effect="plain">
                  估算约 {{ contextPack.estimatedTokens }} Tokens · 引擎 {{ contextPack.retrieverType }}
                </ElTag>
              </div>
              <pre><code>{{ contextPack.renderedPrompt }}</code></pre>
            </div>
          </ElTabPane>
        </ElTabs>
      </section>
    </template>

    <!-- L1 单章记忆卡编辑弹窗 -->
    <ElDialog v-model="chapterDialogOpen" :title="`编辑单章记忆卡 · ${editingChapterTitle}`" width="580px">
      <ElForm label-position="top">
        <ElFormItem label="本章核心剧情摘要" required>
          <ElInput v-model="chapterForm.summary" type="textarea" :rows="4" placeholder="150~400 字浓缩本章发生的核心事件与冲突结果" />
        </ElFormItem>
        <ElFormItem label="关键事实与转折（每行一条）">
          <ElInput v-model="chapterForm.keyEventsText" type="textarea" :rows="3" placeholder="例：主角缴获半枚镇妖令&#10;发现窗台朝外的湿脚印" />
        </ElFormItem>
        <ElFormItem label="出场角色 / 场景 / 道具">
          <ElSelect v-model="chapterForm.featuredLoreIds" multiple filterable placeholder="选择本章关联设定" style="width: 100%">
            <ElOption v-for="l in loreList" :key="String(l.id)" :label="l.name" :value="l.id" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="章尾状态与悬念钩子">
          <ElInput v-model="chapterForm.endingHook" placeholder="供下一章无缝衔接的画面或悬念" />
        </ElFormItem>
      </ElForm>
      <template #footer>
        <ElButton @click="chapterDialogOpen = false">取消</ElButton>
        <ElButton type="primary" :loading="chapterSaving" @click="onSaveChapterMemory">保存记忆卡</ElButton>
      </template>
    </ElDialog>

    <!-- L2 伏笔编辑弹窗 -->
    <ElDialog v-model="foreshadowDialogOpen" :title="editingForeshadowId ? '编辑伏笔' : '登记新伏笔'" width="580px">
      <ElForm label-position="top">
        <ElFormItem label="伏笔标题" required>
          <ElInput v-model="foreshadowForm.title" placeholder="简明概括这个伏笔" />
        </ElFormItem>
        <ElFormItem label="埋设细节" required>
          <ElInput v-model="foreshadowForm.detail" type="textarea" :rows="3" placeholder="记录伏笔埋下的具体线索、物件或台词" />
        </ElFormItem>
        <div class="form-grid">
          <ElFormItem label="回收状态">
            <ElSelect v-model="foreshadowForm.status" style="width: 100%">
              <ElOption label="未回收" value="open" />
              <ElOption label="已回收" value="paid_off" />
              <ElOption label="已废弃" value="abandoned" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="重要度">
            <ElSelect v-model="foreshadowForm.priority" style="width: 100%">
              <ElOption label="高优主线" value="high" />
              <ElOption label="常规伏笔" value="medium" />
              <ElOption label="细节彩蛋" value="low" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="首次埋设章节">
            <ElSelect v-model="foreshadowForm.plantedChapterId" clearable style="width: 100%">
              <ElOption v-for="c in chapters" :key="String(c.id)" :label="c.title" :value="c.id" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="实际回收章节">
            <ElSelect v-model="foreshadowForm.payoffChapterId" clearable style="width: 100%">
              <ElOption v-for="c in chapters" :key="String(c.id)" :label="c.title" :value="c.id" />
            </ElSelect>
          </ElFormItem>
        </div>
        <ElFormItem label="计划回收提示">
          <ElInput v-model="foreshadowForm.payoffHint" placeholder="计划在何处、以何种方式回收" />
        </ElFormItem>
        <ElFormItem label="关联人物 / 道具">
          <ElSelect v-model="foreshadowForm.relatedLoreIds" multiple filterable style="width: 100%">
            <ElOption v-for="l in loreList" :key="String(l.id)" :label="l.name" :value="l.id" />
          </ElSelect>
        </ElFormItem>
      </ElForm>
      <template #footer>
        <ElButton @click="foreshadowDialogOpen = false">取消</ElButton>
        <ElButton type="primary" :loading="foreshadowSaving" @click="onSaveForeshadow">保存伏笔</ElButton>
      </template>
    </ElDialog>

    <!-- L2 实体状态快照弹窗 -->
    <ElDialog v-model="stateDialogOpen" title="更新角色 / 实体最新状态快照" width="580px">
      <ElForm label-position="top">
        <div class="form-grid">
          <ElFormItem label="目标设定条目" required>
            <ElSelect v-model="stateForm.loreEntryId" filterable style="width: 100%">
              <ElOption v-for="l in loreList" :key="String(l.id)" :label="`${l.name} (${l.kind})`" :value="l.id" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="截至章节">
            <ElSelect v-model="stateForm.asOfChapterId" clearable style="width: 100%">
              <ElOption v-for="c in chapters" :key="String(c.id)" :label="c.title" :value="c.id" />
            </ElSelect>
          </ElFormItem>
        </div>
        <ElFormItem label="当前所处位置">
          <ElInput v-model="stateForm.currentLocation" placeholder="例：城南旧当铺 / 京兆府大牢" />
        </ElFormItem>
        <ElFormItem label="当前核心状态（伤势、修为、身份暴露度、物品完好度）" required>
          <ElInput v-model="stateForm.statusSummary" type="textarea" :rows="2" placeholder="例：左肩轻伤已包扎，身份尚未暴露" />
        </ElFormItem>
        <ElFormItem label="当前持有物品或线索（每行一项）">
          <ElInput v-model="stateForm.possessionsText" type="textarea" :rows="2" placeholder="断刀&#10;半枚镇妖令" />
        </ElFormItem>
        <ElFormItem label="当前阶段目标">
          <ElInput v-model="stateForm.activeGoals" placeholder="当前驱动角色行动的核心目标" />
        </ElFormItem>
        <ElFormItem label="秘密知情边界（防止信息越权吃书）">
          <ElInput v-model="stateForm.secretKnowledge" placeholder="例：已知漏更司存在；尚不知柳三娘当夜来过当铺" />
        </ElFormItem>
      </ElForm>
      <template #footer>
        <ElButton @click="stateDialogOpen = false">取消</ElButton>
        <ElButton type="primary" :loading="stateSaving" @click="onSaveEntityState">保存快照</ElButton>
      </template>
    </ElDialog>
  </div>
</template>

<style scoped lang="scss">
.mem-page {
  max-width: 1120px;
  margin: 0 auto;
  padding: 1.75rem 1.75rem 3.5rem;
  display: flex;
  flex-direction: column;
  gap: 1.35rem;
}

.mem-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
}

.mem-head__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
  margin-bottom: 0.5rem;
}

.mem-head h1 {
  margin: 0 0 0.4rem;
  font-family: var(--font-serif);
  font-size: 1.65rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.mem-head__sub {
  margin: 0;
  max-width: 46rem;
  font-size: 0.9rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.work-picker {
  width: 15rem;
}

.mem-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.9rem;
}

.stat-card {
  padding: 0.95rem 1.1rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
}

.stat-card__layer {
  font-size: 0.76rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.stat-card strong {
  font-size: 1.25rem;
  color: var(--color-text-primary);
}

.stat-card small {
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.mem-panel {
  padding: 1.15rem 1.35rem 1.5rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
}

.panel-alert {
  margin-bottom: 1rem;
}

.style-form {
  max-width: 52rem;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.85rem;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.85rem;
  flex-wrap: wrap;
  margin-bottom: 1rem;
}

.toolbar__hint {
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}

.btn-icon {
  width: 0.9rem;
  height: 0.9rem;
  margin-right: 0.3rem;
}

.card-list {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.state-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.9rem;
}

.mem-card {
  padding: 1rem 1.1rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.mem-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
}

.mem-card__title-row {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.mem-card__title-row strong {
  font-size: 0.95rem;
  color: var(--color-text-primary);
}

.card-actions {
  display: flex;
  align-items: center;
  gap: 0.35rem;
}

.mem-card__body {
  margin: 0;
  font-size: 0.87rem;
  line-height: 1.6;
  color: var(--color-text-primary);
}

.mem-card__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
}

.mem-card__meta,
.mem-card__footer,
.mem-card__empty {
  margin: 0;
  font-size: 0.8rem;
  line-height: 1.5;
  color: var(--color-text-secondary);
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.context-bar {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  flex-wrap: wrap;
  margin-bottom: 1rem;
}

.ctx-chapter {
  width: 15rem;
}

.context-bar > :nth-child(2) {
  flex: 1;
  min-width: 16rem;
}

.recall-box {
  margin-bottom: 1rem;
  padding: 0.9rem 1rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
}

.recall-box h3 {
  margin: 0 0 0.6rem;
  font-size: 0.9rem;
  color: var(--color-text-primary);
}

.recall-list {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.recall-item {
  padding: 0.6rem 0.75rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
}

.recall-item__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.25rem;
  font-size: 0.85rem;
  color: var(--color-text-primary);
}

.recall-item p {
  margin: 0;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.prompt-preview {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  overflow: hidden;
}

.prompt-preview__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
  padding: 0.55rem 0.85rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-soft);
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.prompt-preview pre {
  margin: 0;
  padding: 1rem;
  overflow-x: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: var(--font-mono);
  font-size: 0.82rem;
  line-height: 1.65;
  color: var(--color-text-primary);
}

.empty-hint {
  padding: 2rem 1rem;
  text-align: center;
  font-size: 0.86rem;
  color: var(--color-text-secondary);
}

@media (max-width: 960px) {
  .mem-stats,
  .state-grid,
  .form-grid {
    grid-template-columns: 1fr;
  }

  .mem-page {
    padding: 1.15rem 1rem 2.5rem;
  }
}
</style>
