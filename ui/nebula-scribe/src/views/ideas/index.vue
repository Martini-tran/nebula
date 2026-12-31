<script setup lang="ts">
/**
 * 灵感池（/ideas）：
 * 承接「从 0 到 1」的创作构思——支持独立脑洞（不绑定作品）与作品内灵感，
 * 以四级成熟度（种子 → 线索 → 场景 → 可写）+ 零摩擦捕获 + AI 追问孵化 + 碰撞串联 + 一键转正打通创作全流程。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDrawer,
  ElDropdown,
  ElDropdownItem,
  ElDropdownMenu,
  ElInput,
  ElMessage,
  ElOption,
  ElSelect,
  ElTag,
} from 'element-plus'
import StateBlock from '../../components/StateBlock.vue'
import IdeaCaptureBar from './components/IdeaCaptureBar.vue'
import IdeaCard from './components/IdeaCard.vue'
import IdeaInspector from './components/IdeaInspector.vue'
import IdeaPromoteDialog from './components/IdeaPromoteDialog.vue'
import { fetchWorks } from '../../api/work'
import { isMockMode } from '../../api/mock'
import { useAuthStore } from '../../stores/auth'
import {
  advanceIdeaMaturity,
  appendIdeaNote,
  createIdea,
  deleteIdea,
  fetchIdeas,
  isIdeasLocalMode,
  mergeIdeas,
  nudgeIdea,
  recordIdeaPromotion,
  removeIdeaNote,
  resetDemoIdeas,
  updateIdea,
} from '../../api/idea'
import type { WorkListItem } from '../../types/work'
import {
  IDEA_KIND_ICON,
  IDEA_KIND_LABEL,
  IDEA_MATURITY_LABEL,
  IDEA_MATURITY_LEVEL,
  IDEA_MATURITY_ORDER,
  type IdeaCreateRequest,
  type IdeaItem,
  type IdeaKind,
  type IdeaMaturity,
  type IdeaMergeRequest,
  type IdeaPromoteTarget,
  type IdeaPromotion,
  type IdeaSortKey,
  type IdeaUpdateRequest,
} from '../../types/idea'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

// ----------------------------------------------------------------- 响应式视口判断

const isCompactInspector = ref(typeof window !== 'undefined' ? window.innerWidth <= 1180 : false)
const drawerOpen = ref(false)

const onResize = () => {
  isCompactInspector.value = window.innerWidth <= 1180
  if (!isCompactInspector.value) {
    drawerOpen.value = false
  }
}

onMounted(() => {
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
})

// ----------------------------------------------------------------- 数据加载

const loading = ref(true)
const ideas = ref<IdeaItem[]>([])
const works = ref<WorkListItem[]>([])
const submittingCapture = ref(false)
const savingInspector = ref(false)
const nudgingId = ref<string | null>(null)

const loadWorks = async () => {
  if (!authStore.isLoggedIn && !isMockMode.value) {
    works.value = []
    return
  }
  try {
    const page = await fetchWorks({ pageNum: 1, pageSize: 100, sort: 'recent' })
    works.value = page.records
  } catch {
    works.value = []
  }
}

const loadIdeas = async () => {
  loading.value = true
  try {
    ideas.value = await fetchIdeas()
    if (!selectedId.value && ideas.value.length) {
      selectedId.value = ideas.value[0]!.id
    }
  } finally {
    loading.value = false
  }
}

const localMode = computed(() => isIdeasLocalMode())

watch(
  () => [authStore.isLoggedIn, isMockMode.value],
  () => {
    void loadWorks()
    void loadIdeas()
  },
  { immediate: true },
)

// ----------------------------------------------------------------- 筛选维度

type ScopeFilter = 'all' | 'standalone' | string
type SpecialView = 'active' | 'stale' | 'used' | 'archived'

const scopeFilter = ref<ScopeFilter>('all')
const specialView = ref<SpecialView>('active')
const maturityFilter = ref<IdeaMaturity | ''>('')
const kindFilter = ref<IdeaKind | ''>('')
const keyword = ref('')
const sortKey = ref<IdeaSortKey>('recent')

// 从路由 ?workId= 同步初始归属筛选
watch(
  () => route.query.workId,
  (val) => {
    if (typeof val === 'string' && val) {
      scopeFilter.value = val
    }
  },
  { immediate: true },
)

const defaultCaptureWorkId = computed(() => {
  if (scopeFilter.value === 'all' || scopeFilter.value === 'standalone') return null
  return scopeFilter.value
})

const isStaleSeed = (item: IdeaItem): boolean => {
  if (item.status !== 'active' || item.maturity !== 'seed') return false
  const ts = new Date(item.createTime).getTime()
  return !Number.isNaN(ts) && Date.now() - ts >= 14 * 86_400_000
}

/** 仅按归属范围过滤后的基线集合（供左侧统计计数使用） */
const scopedIdeas = computed(() => {
  return ideas.value.filter((item) => {
    if (scopeFilter.value === 'standalone') return item.workId == null || item.workId === ''
    if (scopeFilter.value !== 'all') return String(item.workId ?? '') === scopeFilter.value
    return true
  })
})

const activeScoped = computed(() => scopedIdeas.value.filter((i) => i.status === 'active'))

const counts = computed(() => {
  const byMaturity: Record<IdeaMaturity, number> = { seed: 0, clue: 0, scene: 0, ready: 0 }
  const byKind: Record<IdeaKind, number> = {
    premise: 0,
    plot: 0,
    character: 0,
    dialogue: 0,
    world: 0,
    memo: 0,
  }
  let stale = 0
  for (const item of activeScoped.value) {
    byMaturity[item.maturity] += 1
    byKind[item.kind] += 1
    if (isStaleSeed(item)) stale += 1
  }
  return {
    active: activeScoped.value.length,
    stale,
    used: scopedIdeas.value.filter((i) => i.status === 'used').length,
    archived: scopedIdeas.value.filter((i) => i.status === 'archived').length,
    byMaturity,
    byKind,
  }
})

const filteredIdeas = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  const list = scopedIdeas.value.filter((item) => {
    if (specialView.value === 'active' && item.status !== 'active') return false
    if (specialView.value === 'stale' && !isStaleSeed(item)) return false
    if (specialView.value === 'used' && item.status !== 'used') return false
    if (specialView.value === 'archived' && item.status !== 'archived') return false
    if (maturityFilter.value && item.maturity !== maturityFilter.value) return false
    if (kindFilter.value && item.kind !== kindFilter.value) return false
    if (kw) {
      const hay = [
        item.title ?? '',
        item.content,
        item.workTitle ?? '',
        ...item.tags,
        ...item.notes.map((n) => n.content),
      ]
        .join(' ')
        .toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })

  return [...list].sort((a, b) => {
    if (a.pinned !== b.pinned) return a.pinned ? -1 : 1
    if (sortKey.value === 'maturity') {
      const diff = IDEA_MATURITY_LEVEL[b.maturity] - IDEA_MATURITY_LEVEL[a.maturity]
      if (diff !== 0) return diff
      return b.updateTime.localeCompare(a.updateTime)
    }
    if (sortKey.value === 'oldest') {
      return a.createTime.localeCompare(b.createTime)
    }
    return b.updateTime.localeCompare(a.updateTime)
  })
})

const kindOptions = Object.entries(IDEA_KIND_LABEL) as Array<[IdeaKind, string]>

const sortOptions: Array<{ label: string; value: IdeaSortKey }> = [
  { label: '最近更新', value: 'recent' },
  { label: '成熟度优先', value: 'maturity' },
  { label: '放得最久', value: 'oldest' },
]

const selectMaturity = (m: IdeaMaturity | '') => {
  specialView.value = 'active'
  maturityFilter.value = m
}

const selectKind = (k: IdeaKind | '') => {
  specialView.value = 'active'
  kindFilter.value = kindFilter.value === k ? '' : k
}

const selectSpecial = (view: SpecialView) => {
  specialView.value = view
  maturityFilter.value = ''
  kindFilter.value = ''
}

const onScopeChange = (val: string) => {
  scopeFilter.value = val || 'all'
  const nextQuery = { ...route.query }
  if (scopeFilter.value !== 'all' && scopeFilter.value !== 'standalone') {
    nextQuery.workId = scopeFilter.value
  } else {
    delete nextQuery.workId
  }
  void router.replace({ query: nextQuery })
}

// ----------------------------------------------------------------- 选中、孵化面板与碰撞多选

const selectedId = ref<string | null>(null)
const inspectorTab = ref<'detail' | 'merge'>('detail')
const mergeIds = ref<string[]>([])

const selectedIdea = computed(
  () => ideas.value.find((item) => item.id === selectedId.value) ?? null,
)

const mergeItems = computed(() =>
  mergeIds.value
    .map((id) => ideas.value.find((item) => item.id === id))
    .filter((item): item is IdeaItem => Boolean(item)),
)

const onSelectCard = (id: string) => {
  selectedId.value = id
  inspectorTab.value = 'detail'
  if (isCompactInspector.value) {
    drawerOpen.value = true
  }
}

const onToggleMerge = (id: string) => {
  if (mergeIds.value.includes(id)) {
    mergeIds.value = mergeIds.value.filter((item) => item !== id)
  } else {
    mergeIds.value = [...mergeIds.value, id]
    if (mergeIds.value.length >= 2) {
      inspectorTab.value = 'merge'
      if (isCompactInspector.value) {
        drawerOpen.value = true
      }
    }
  }
}

const openMergePanel = () => {
  inspectorTab.value = 'merge'
  if (isCompactInspector.value) {
    drawerOpen.value = true
  }
}

// ----------------------------------------------------------------- 业务交互

const replaceIdea = (updated: IdeaItem) => {
  const idx = ideas.value.findIndex((i) => i.id === updated.id)
  if (idx >= 0) {
    ideas.value.splice(idx, 1, updated)
  } else {
    ideas.value.unshift(updated)
  }
}

const onCaptureSubmit = async (payload: IdeaCreateRequest) => {
  submittingCapture.value = true
  try {
    const created = await createIdea(payload)
    ideas.value.unshift(created)
    selectedId.value = created.id
    if (specialView.value !== 'active') {
      specialView.value = 'active'
      maturityFilter.value = ''
      kindFilter.value = ''
    }
    ElMessage.success('已存入灵感池（种子）')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    submittingCapture.value = false
  }
}

const onSaveIdea = async (id: string, patch: IdeaUpdateRequest) => {
  savingInspector.value = true
  try {
    const updated = await updateIdea(id, patch)
    replaceIdea(updated)
    ElMessage.success('修改已保存')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    savingInspector.value = false
  }
}

const onAdvanceMaturity = async (id: string) => {
  try {
    const updated = await advanceIdeaMaturity(id)
    replaceIdea(updated)
    ElMessage.success(`成熟度已推进至「${IDEA_MATURITY_LABEL[updated.maturity]}」`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '操作失败')
  }
}

const onNudge = async (idea: IdeaItem) => {
  nudgingId.value = idea.id
  try {
    const updated = await nudgeIdea(idea)
    replaceIdea(updated)
    selectedId.value = updated.id
    inspectorTab.value = 'detail'
    if (isCompactInspector.value) {
      drawerOpen.value = true
    }
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '生成 AI 追问失败')
  } finally {
    nudgingId.value = null
  }
}

const onAddNote = async (id: string, content: string, autoAdvance: boolean) => {
  try {
    const updated = await appendIdeaNote(id, 'user', content, autoAdvance)
    replaceIdea(updated)
    ElMessage.success(
      autoAdvance
        ? `已追加记录，当前成熟度「${IDEA_MATURITY_LABEL[updated.maturity]}」`
        : '已追加孵化记录',
    )
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '追加失败')
  }
}

const onRemoveNote = async (ideaId: string, noteId: string) => {
  const updated = await removeIdeaNote(ideaId, noteId)
  replaceIdea(updated)
}

const onTogglePin = async (idea: IdeaItem) => {
  const updated = await updateIdea(idea.id, { pinned: !idea.pinned })
  replaceIdea(updated)
}

const onToggleArchive = async (idea: IdeaItem) => {
  const nextStatus = idea.status === 'archived' ? 'active' : 'archived'
  const updated = await updateIdea(idea.id, { status: nextStatus })
  replaceIdea(updated)
  ElMessage.success(nextStatus === 'archived' ? '已归档' : '已恢复养护')
}

const onDeleteIdea = async (id: string) => {
  await deleteIdea(id)
  ideas.value = ideas.value.filter((i) => i.id !== id)
  mergeIds.value = mergeIds.value.filter((m) => m !== id)
  if (selectedId.value === id) {
    selectedId.value = filteredIdeas.value[0]?.id ?? null
  }
  ElMessage.success('已删除')
}

const onMergeIdeas = async (payload: IdeaMergeRequest) => {
  const created = await mergeIdeas(payload)
  ideas.value = await fetchIdeas()
  selectedId.value = created.id
  mergeIds.value = []
  inspectorTab.value = 'detail'
  ElMessage.success('灵感碰撞完成，已生成新想法')
}

// ----------------------------------------------------------------- 转正弹窗

const promoteOpen = ref(false)
const promoteIdea = ref<IdeaItem | null>(null)
const promoteTarget = ref<IdeaPromoteTarget>('work')

const onOpenPromote = (idea: IdeaItem, target: IdeaPromoteTarget) => {
  promoteIdea.value = idea
  promoteTarget.value = target
  promoteOpen.value = true
}

const onPromoted = async (ideaId: string, record: Omit<IdeaPromotion, 'id' | 'promotedAt'>) => {
  const updated = await recordIdeaPromotion(ideaId, record)
  replaceIdea(updated)
}

const onToolbarCommand = async (cmd: string | number | Record<string, unknown>) => {
  if (cmd === 'reset-demo') {
    ideas.value = await resetDemoIdeas()
    selectedId.value = ideas.value[0]?.id ?? null
    mergeIds.value = []
    ElMessage.success('已恢复演示灵感数据')
  }
}

const currentCrumb = computed(() => {
  if (specialView.value === 'stale') return '放太久的种子（≥14 天）'
  if (specialView.value === 'used') return '已采用'
  if (specialView.value === 'archived') return '已归档'
  const parts: string[] = []
  if (maturityFilter.value) parts.push(IDEA_MATURITY_LABEL[maturityFilter.value])
  if (kindFilter.value) parts.push(IDEA_KIND_LABEL[kindFilter.value])
  return parts.length ? parts.join(' · ') : '全部养护中'
})
</script>

<template>
  <div class="ideas-page">
    <!-- 左栏：维度筛选与统计 -->
    <aside class="ideas-rail" aria-label="灵感筛选导航">
      <header class="ideas-rail__head">
        <div class="ideas-rail__title">
          <Icon icon="lucide:lightbulb" />
          <h1>灵感池</h1>
        </div>
        <p class="ideas-rail__meta">
          {{ counts.active }} 条养护中 ·
          <span class="ideas-rail__ready">{{ counts.byMaturity.ready }} 条可写</span>
        </p>

        <ElSelect
          :model-value="scopeFilter"
          size="small"
          class="ideas-rail__scope"
          @update:model-value="onScopeChange"
        >
          <ElOption label="全部灵感" value="all" />
          <ElOption label="仅独立脑洞（开书前）" value="standalone" />
          <ElOption
            v-for="w in works"
            :key="String(w.id)"
            :label="`《${w.title}》`"
            :value="String(w.id)"
          />
        </ElSelect>
      </header>

      <div class="ideas-rail__body">
        <!-- 按成熟度 -->
        <section class="filter-group">
          <div class="filter-group__title">按成熟度</div>
          <button
            type="button"
            :class="[
              'filter-item',
              { 'filter-item--active': specialView === 'active' && !maturityFilter },
            ]"
            @click="selectMaturity('')"
          >
            <span>全部养护中</span>
            <span class="filter-item__count">{{ counts.active }}</span>
          </button>
          <button
            v-for="m in [...IDEA_MATURITY_ORDER].reverse()"
            :key="m"
            type="button"
            :class="[
              'filter-item',
              { 'filter-item--active': specialView === 'active' && maturityFilter === m },
            ]"
            @click="selectMaturity(m)"
          >
            <span class="filter-item__label">
              <i :class="['stage-dot', `stage-dot--${m}`]" />
              {{ IDEA_MATURITY_LABEL[m] }}
            </span>
            <span
              :class="['filter-item__count', { 'filter-item__count--accent': m === 'ready' && counts.byMaturity[m] > 0 }]"
            >
              {{ counts.byMaturity[m] }}
            </span>
          </button>
        </section>

        <!-- 按类型 -->
        <section class="filter-group">
          <div class="filter-group__title">按类型</div>
          <button
            v-for="[val, label] in kindOptions"
            :key="val"
            type="button"
            :class="[
              'filter-item',
              { 'filter-item--active': specialView === 'active' && kindFilter === val },
            ]"
            @click="selectKind(val)"
          >
            <span class="filter-item__label">
              <Icon :icon="IDEA_KIND_ICON[val]" class="filter-item__icon" />
              {{ label }}
            </span>
            <span class="filter-item__count">{{ counts.byKind[val] }}</span>
          </button>
        </section>

        <!-- 沉淀与状态 -->
        <section class="filter-group">
          <div class="filter-group__title">状态视图</div>
          <button
            type="button"
            :class="['filter-item', { 'filter-item--active': specialView === 'stale' }]"
            @click="selectSpecial('stale')"
          >
            <span class="filter-item__label">
              <Icon icon="lucide:clock-alert" class="filter-item__icon" />
              放太久了
            </span>
            <span
              :class="['filter-item__count', { 'filter-item__count--warn': counts.stale > 0 }]"
            >
              {{ counts.stale }}
            </span>
          </button>
          <button
            type="button"
            :class="['filter-item', { 'filter-item--active': specialView === 'used' }]"
            @click="selectSpecial('used')"
          >
            <span class="filter-item__label">
              <Icon icon="lucide:check-circle-2" class="filter-item__icon" />
              已采用
            </span>
            <span class="filter-item__count">{{ counts.used }}</span>
          </button>
          <button
            type="button"
            :class="['filter-item', { 'filter-item--active': specialView === 'archived' }]"
            @click="selectSpecial('archived')"
          >
            <span class="filter-item__label">
              <Icon icon="lucide:archive" class="filter-item__icon" />
              已归档
            </span>
            <span class="filter-item__count">{{ counts.archived }}</span>
          </button>
        </section>
      </div>

      <footer class="ideas-rail__foot">
        <ElButton size="small" plain style="width: 100%" @click="openMergePanel">
          <Icon icon="lucide:combine" class="btn-ic" />
          碰撞串联
          <ElTag v-if="mergeIds.length" size="small" effect="plain" class="merge-badge">
            {{ mergeIds.length }}
          </ElTag>
        </ElButton>
      </footer>
    </aside>

    <!-- 中栏：顶部工具栏 + 灵感流 + 底部悬浮捕获条 -->
    <section class="ideas-stage">
      <header class="stage-bar">
        <div class="stage-bar__left">
          <span class="stage-bar__crumb">
            灵感池 / <strong>{{ currentCrumb }}</strong>
          </span>
          <ElTag v-if="mergeIds.length" size="small" type="primary" effect="light" closable @close="mergeIds = []">
            已选 {{ mergeIds.length }} 条待碰撞
          </ElTag>
        </div>

        <div class="stage-bar__right">
          <ElInput
            v-model="keyword"
            size="small"
            clearable
            placeholder="搜想法、标签、笔记…"
            class="stage-bar__search"
          >
            <template #prefix>
              <Icon icon="lucide:search" class="search-ic" />
            </template>
          </ElInput>

          <ElSelect v-model="sortKey" size="small" class="stage-bar__sort">
            <ElOption
              v-for="opt in sortOptions"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </ElSelect>

          <ElButton
            v-if="isCompactInspector"
            size="small"
            plain
            @click="drawerOpen = true"
          >
            <Icon icon="lucide:panel-right-open" class="btn-ic" />
            孵化面板
          </ElButton>

          <ElDropdown v-if="localMode" trigger="click" @command="onToolbarCommand">
            <ElButton size="small" plain circle aria-label="更多操作">
              <Icon icon="lucide:more-horizontal" />
            </ElButton>
            <template #dropdown>
              <ElDropdownMenu>
                <ElDropdownItem command="reset-demo">
                  <Icon icon="lucide:rotate-ccw" class="drop-ic" />
                  恢复示例灵感数据
                </ElDropdownItem>
              </ElDropdownMenu>
            </template>
          </ElDropdown>
        </div>
      </header>

      <!-- 窄屏快捷筛选条（隐藏左侧栏时显示） -->
      <div class="mobile-filters">
        <ElSelect
          :model-value="scopeFilter"
          size="small"
          style="width: 9.5rem"
          @update:model-value="onScopeChange"
        >
          <ElOption label="全部灵感" value="all" />
          <ElOption label="仅独立脑洞" value="standalone" />
          <ElOption
            v-for="w in works"
            :key="String(w.id)"
            :label="`《${w.title}》`"
            :value="String(w.id)"
          />
        </ElSelect>
        <ElSelect
          v-model="maturityFilter"
          size="small"
          clearable
          placeholder="成熟度"
          style="width: 6.5rem"
          @change="specialView = 'active'"
        >
          <ElOption
            v-for="m in IDEA_MATURITY_ORDER"
            :key="m"
            :label="IDEA_MATURITY_LABEL[m]"
            :value="m"
          />
        </ElSelect>
        <ElSelect
          v-model="kindFilter"
          size="small"
          clearable
          placeholder="类型"
          style="width: 7rem"
          @change="specialView = 'active'"
        >
          <ElOption
            v-for="[val, label] in kindOptions"
            :key="val"
            :label="label"
            :value="val"
          />
        </ElSelect>
      </div>

      <!-- 灵感列表滚动区 -->
      <div class="stage-scroll">
        <div class="stage-stream">
          <StateBlock v-if="loading" state="loading" title="正在翻开灵感手记…" />

          <StateBlock
            v-else-if="!filteredIdeas.length"
            state="empty"
            title="这里还没有想法"
            description="在最下方输入框随手敲一句闪念，回车就会立刻存成一颗「种子」。"
          />

          <template v-else>
            <IdeaCard
              v-for="item in filteredIdeas"
              :key="item.id"
              :idea="item"
              :selected="item.id === selectedId"
              :merge-checked="mergeIds.includes(item.id)"
              :nudging="nudgingId === item.id"
              @select="onSelectCard"
              @toggle-merge="onToggleMerge"
              @advance="onAdvanceMaturity"
              @nudge="onNudge"
              @promote="onOpenPromote"
              @toggle-pin="onTogglePin"
              @toggle-archive="onToggleArchive"
              @delete="onDeleteIdea"
            />
          </template>
        </div>

        <!-- 底部悬浮零摩擦捕获条 -->
        <IdeaCaptureBar
          :works="works"
          :default-work-id="defaultCaptureWorkId"
          :submitting="submittingCapture"
          @submit="onCaptureSubmit"
        />
      </div>
    </section>

    <!-- 右栏：详情与孵化面板（桌面端常驻） -->
    <aside v-if="!isCompactInspector" class="ideas-inspector" aria-label="灵感孵化面板">
      <IdeaInspector
        v-model:active-tab="inspectorTab"
        :idea="selectedIdea"
        :works="works"
        :merge-items="mergeItems"
        :nudging="Boolean(selectedIdea && nudgingId === selectedIdea.id)"
        :saving="savingInspector"
        @save="onSaveIdea"
        @add-note="onAddNote"
        @remove-note="onRemoveNote"
        @nudge="onNudge"
        @promote="onOpenPromote"
        @remove-merge-item="onToggleMerge"
        @clear-merge="mergeIds = []"
        @merge="onMergeIdeas"
      />
    </aside>

    <!-- 窄屏孵化抽屉 -->
    <ElDrawer
      v-model="drawerOpen"
      direction="rtl"
      size="min(92vw, 24rem)"
      :with-header="false"
      class="inspector-drawer"
    >
      <IdeaInspector
        v-model:active-tab="inspectorTab"
        :idea="selectedIdea"
        :works="works"
        :merge-items="mergeItems"
        :nudging="Boolean(selectedIdea && nudgingId === selectedIdea.id)"
        :saving="savingInspector"
        @save="onSaveIdea"
        @add-note="onAddNote"
        @remove-note="onRemoveNote"
        @nudge="onNudge"
        @promote="onOpenPromote"
        @remove-merge-item="onToggleMerge"
        @clear-merge="mergeIds = []"
        @merge="onMergeIdeas"
      />
    </ElDrawer>

    <!-- 一键转正弹窗 -->
    <IdeaPromoteDialog
      v-model:visible="promoteOpen"
      :idea="promoteIdea"
      :initial-target="promoteTarget"
      :works="works"
      @promoted="onPromoted"
      @works-changed="loadWorks"
    />
  </div>
</template>

<style scoped lang="scss">
.ideas-page {
  display: grid;
  grid-template-columns: 14rem minmax(0, 1fr) 22.5rem;
  height: 100%;
  min-height: calc(100dvh - var(--nebula-titlebar-height, 0px));
  background: var(--color-bg-canvas);
}

/* ── 左栏 ── */
.ideas-rail {
  display: flex;
  flex-direction: column;
  min-height: 0;
  border-right: 1px solid var(--color-border);
  background: var(--color-bg-surface);
}

.ideas-rail__head {
  padding: 1rem 0.9rem 0.8rem;
  border-bottom: 1px solid var(--color-border);
  flex-shrink: 0;
}

.ideas-rail__title {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  margin-bottom: 0.25rem;
  color: var(--color-text-primary);
}

.ideas-rail__title svg {
  width: 1.05rem;
  height: 1.05rem;
  color: var(--color-brand);
}

.ideas-rail__title h1 {
  margin: 0;
  font-family: var(--font-serif);
  font-size: 1.05rem;
  font-weight: 700;
}

.ideas-rail__meta {
  margin: 0 0 0.7rem;
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.ideas-rail__ready {
  color: var(--color-accent-text);
  font-weight: 600;
}

.ideas-rail__scope {
  width: 100%;
}

.ideas-rail__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0.65rem 0.55rem;
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.ideas-rail__foot {
  padding: 0.65rem 0.75rem;
  border-top: 1px solid var(--color-border);
  flex-shrink: 0;
}

.filter-group {
  display: flex;
  flex-direction: column;
  gap: 0.14rem;
}

.filter-group__title {
  padding: 0.2rem 0.5rem 0.3rem;
  font-size: 0.72rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--color-text-secondary);
}

.filter-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
  width: 100%;
  padding: 0.4rem 0.55rem;
  border: 0;
  border-left: 2px solid transparent;
  border-radius: var(--radius-md);
  background: transparent;
  font-size: 0.83rem;
  color: var(--color-text-primary);
  cursor: pointer;
  text-align: left;
  transition:
    background 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft);
}

.filter-item:hover {
  background: var(--color-bg-soft);
}

.filter-item--active {
  background: var(--color-brand-soft);
  border-left-color: var(--color-brand);
  color: var(--color-brand);
  font-weight: 600;
}

.filter-item__label {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  min-width: 0;
}

.filter-item__icon {
  width: 0.85rem;
  height: 0.85rem;
  opacity: 0.8;
}

.filter-item__count {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.filter-item__count--accent {
  color: var(--color-accent-text);
  font-weight: 700;
}

.filter-item__count--warn {
  color: var(--color-warning);
  font-weight: 700;
}

.stage-dot {
  width: 0.45rem;
  height: 0.45rem;
  border-radius: 50%;
  display: inline-block;
}

.stage-dot--seed {
  background: var(--color-border-strong);
}

.stage-dot--clue {
  background: var(--color-text-secondary);
}

.stage-dot--scene {
  background: var(--color-brand);
}

.stage-dot--ready {
  background: var(--color-accent);
}

.merge-badge {
  margin-left: 0.35rem;
}

/* ── 中栏 ── */
.ideas-stage {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  position: relative;
}

.stage-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.65rem 1.25rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  flex-shrink: 0;
  flex-wrap: wrap;
}

.stage-bar__left {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  min-width: 0;
}

.stage-bar__crumb {
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}

.stage-bar__crumb strong {
  color: var(--color-text-primary);
  font-weight: 700;
}

.stage-bar__right {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  flex-wrap: wrap;
}

.stage-bar__search {
  width: 13.5rem;
}

.stage-bar__sort {
  width: 7.5rem;
}

.search-ic {
  width: 0.85rem;
  height: 0.85rem;
}

.mobile-filters {
  display: none;
  align-items: center;
  gap: 0.45rem;
  padding: 0.55rem 0.9rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  flex-wrap: wrap;
}

.stage-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
}

.stage-stream {
  flex: 1;
  width: 100%;
  max-width: 48.5rem;
  margin: 0 auto;
  padding: 1.15rem 1.25rem 1.5rem;
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

/* ── 右栏 ── */
.ideas-inspector {
  min-height: 0;
  border-left: 1px solid var(--color-border);
  overflow: hidden;
}

.btn-ic {
  width: 0.85rem;
  height: 0.85rem;
  margin-right: 0.3rem;
}

.drop-ic {
  width: 0.85rem;
  height: 0.85rem;
  margin-right: 0.38rem;
}

/* ── 响应式 ── */
@media (max-width: 1180px) {
  .ideas-page {
    grid-template-columns: 13.5rem minmax(0, 1fr);
  }
}

@media (max-width: 820px) {
  .ideas-page {
    grid-template-columns: minmax(0, 1fr);
  }

  .ideas-rail {
    display: none;
  }

  .mobile-filters {
    display: flex;
  }

  .stage-bar {
    padding: 0.6rem 0.9rem;
  }

  .stage-bar__search {
    width: 10.5rem;
  }

  .stage-stream {
    padding: 0.85rem 0.9rem 1.25rem;
  }
}
</style>
