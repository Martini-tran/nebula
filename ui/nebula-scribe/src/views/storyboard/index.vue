<script setup lang="ts">
/**
 * 短剧分镜台（/storyboard）：
 * 打通「小说章节原文 ↔ 时间线剧情走势 ↔ 视觉定妆多图资产 ↔ 生视频任务单」。
 *
 * - 顶部：ECharts 本集张力走势曲线 + 资深 AI 编导节奏体检条
 * - 左侧（可折叠）：小说原文对照栏，支持划段一键转镜头 / 全章智能拆镜
 * - 右侧：故事板卡片 / 导演分镜表 / 动态预演（Animatic）三视图
 * - 抽屉精修：镜间连续性、台词语速测算、角色/场景定妆组绑定、一键拼装 Prompt 与多版本抽卡池（Takes）
 */
import { computed, defineAsyncComponent, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElImageViewer,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElSegmented,
  ElSelect,
  ElTag,
  ElTooltip,
} from 'element-plus'
import { fetchChapter, fetchToc, fetchWorks } from '../../api/work'
import { fetchLoreEntries } from '../../api/lore'
import { fetchTimelineEvents } from '../../api/timeline'
import {
  fetchCharacterImageGroups,
  fetchCharacterVoices,
  fetchWorkStyleBible,
  getCharacterPrimaryImageUrl,
} from '../../api/casting'
import {
  assembleShotImagePrompt,
  assembleShotVideoPrompt,
  createStoryboardEpisode,
  deleteStoryboardEpisode,
  estimateDialogueSeconds,
  fetchStoryboardEpisodeDetail,
  fetchStoryboardEpisodesLite,
  formatShotCode,
  getSelectedTake,
  runPacingDiagnostics,
  saveEpisodeShots,
  updateStoryboardEpisode,
} from '../../api/storyboard'
import StateBlock from '../../components/StateBlock.vue'
import type {
  ImageRefineApplyPayload,
  RefineExtraReference,
} from '../../components/ImageRefineDialog.vue'
import type { BatchKeyframeGeneratedEvent } from './components/BatchGenerateKeyframesDialog.vue'
import type { OverviewDensity } from './components/StoryboardOverviewGrid.vue'
import { fetchWorkDistributionConfig } from '../../api/episode'
import type { ChapterDetail, ChapterListItem, EntityId, WorkListItem } from '../../types/work'
import type { LoreEntry } from '../../types/lore'
import type { TimelineEvent } from '../../types/timeline'
import type {
  CharacterImageGroup,
  CharacterVoiceProfile,
  WorkStyleBible,
} from '../../types/casting'
import {
  CAMERA_MOVE_LABEL,
  CONTINUITY_LABEL,
  PLOT_BEAT_LABEL,
  SHOT_SIZE_LABEL,
  SHOT_STATUS_LABEL,
  VOICE_MODE_LABEL,
  type EpisodeSaveRequest,
  type PlotBeatType,
  type ShotCharacterBinding,
  type ShotStatus,
  type StoryboardEpisode,
  type StoryboardShot,
} from '../../types/storyboard'

// 异步按需拆分重型图表、抽屉、弹窗与次视图，缩小分镜台首屏 JS 体积
const PlotArcChart = defineAsyncComponent(() => import('./components/PlotArcChart.vue'))
const NovelSourcePanel = defineAsyncComponent(() => import('./components/NovelSourcePanel.vue'))
const StoryboardOverviewGrid = defineAsyncComponent(() => import('./components/StoryboardOverviewGrid.vue'))
const StoryboardTableView = defineAsyncComponent(() => import('./components/StoryboardTableView.vue'))
const AnimaticPlayer = defineAsyncComponent(() => import('./components/AnimaticPlayer.vue'))
const ShotInspectorDrawer = defineAsyncComponent(() => import('./components/ShotInspectorDrawer.vue'))
const EpisodeFormDialog = defineAsyncComponent(() => import('./components/EpisodeFormDialog.vue'))
const StoryboardExportDialog = defineAsyncComponent(() => import('./components/StoryboardExportDialog.vue'))
const ProductionCostDialog = defineAsyncComponent(() => import('./components/ProductionCostDialog.vue'))
const BatchGenerateKeyframesDialog = defineAsyncComponent(
  () => import('./components/BatchGenerateKeyframesDialog.vue'),
)
const ImageRefineDialog = defineAsyncComponent(() => import('../../components/ImageRefineDialog.vue'))

const route = useRoute()
const router = useRouter()

const LAST_WORK_KEY = 'nebula-scribe:storyboard-work'
const queryOf = (key: string) => (typeof route.query[key] === 'string' ? route.query[key] : '')

const readRememberedWorkId = () => {
  if (typeof window === 'undefined') return ''
  try {
    return localStorage.getItem(LAST_WORK_KEY) ?? ''
  } catch {
    return ''
  }
}

const rememberedWorkId = ref(readRememberedWorkId())
/** 优先取路由 workId，其次立即复用本地记忆作品ID，实现与作品列表并行加载，消除串行瀑布 */
const workId = computed(() => queryOf('workId') || rememberedWorkId.value)
const queryEpisodeId = computed(() => queryOf('episodeId'))
const queryShotId = computed(() => queryOf('shotId'))

// ----------------------------------------------------------------- 作品选择

const works = ref<WorkListItem[]>([])
const worksLoading = ref(true)
const worksFailed = ref(false)

const currentWork = computed(() => works.value.find((w) => String(w.id) === workId.value) ?? null)

const ensureWork = () => {
  if (!works.value.length) return
  const routeWorkId = queryOf('workId')
  if (routeWorkId && works.value.some((w) => String(w.id) === routeWorkId)) {
    rememberedWorkId.value = routeWorkId
    try {
      localStorage.setItem(LAST_WORK_KEY, routeWorkId)
    } catch {
      // ignore
    }
    return
  }
  const remembered = readRememberedWorkId()
  const fallback = works.value.find((w) => String(w.id) === remembered) ?? works.value[0]!
  const nextId = String(fallback.id)
  rememberedWorkId.value = nextId
  try {
    localStorage.setItem(LAST_WORK_KEY, nextId)
  } catch {
    // ignore
  }
  if (routeWorkId !== nextId) {
    router.replace({ query: { ...route.query, workId: nextId } })
  }
}

const loadWorks = async () => {
  worksLoading.value = true
  worksFailed.value = false
  try {
    const page = await fetchWorks({ pageNum: 1, pageSize: 100, sort: 'recent' })
    works.value = page.records
    ensureWork()
  } catch {
    worksFailed.value = true
  } finally {
    worksLoading.value = false
  }
}

const onPickWork = (nextId: string) => {
  if (!nextId || nextId === workId.value) return
  rememberedWorkId.value = nextId
  try {
    localStorage.setItem(LAST_WORK_KEY, nextId)
  } catch {
    // ignore
  }
  router.replace({ query: { workId: nextId } })
}

// ----------------------------------------------------------------- 全量关联数据（分阶段渐进加载）

const episodes = ref<StoryboardEpisode[]>([])
const chapters = ref<ChapterListItem[]>([])
const loreEntries = ref<LoreEntry[]>([])
const timelineEvents = ref<TimelineEvent[]>([])
const castingGroups = ref<CharacterImageGroup[]>([])
const voices = ref<CharacterVoiceProfile[]>([])
const styleBible = ref<WorkStyleBible | null>(null)
const plannedEpisodes = ref(24)
const distConfigLoadedForWork = ref('')

const loading = ref(false)
const loadFailed = ref(false)
const episodeLoading = ref(false)

const selectedEpisodeId = ref('')
const selectedShotId = ref('')
let lastLoadedWorkId = ''

type StoryboardViewMode = 'overview' | 'board' | 'table' | 'animatic'
type ShotFilterMode =
  | 'all'
  | ShotStatus
  | 'missing_image'
  | 'overrun'

const VIEW_MODE_KEY = 'nebula-scribe:storyboard-view-mode'
const DENSITY_KEY = 'nebula-scribe:storyboard-overview-density'
const HEADER_COLLAPSED_KEY = 'nebula-scribe:storyboard-header-collapsed'

const readViewMode = (): StoryboardViewMode => {
  if (typeof window === 'undefined') return 'board'
  try {
    const v = localStorage.getItem(VIEW_MODE_KEY)
    if (v === 'overview' || v === 'board' || v === 'table' || v === 'animatic') return v
  } catch {
    // ignore
  }
  return 'board'
}

const readDensity = (): OverviewDensity => {
  if (typeof window === 'undefined') return 'medium'
  try {
    const v = localStorage.getItem(DENSITY_KEY)
    if (v === 'compact' || v === 'medium' || v === 'comfortable') return v
  } catch {
    // ignore
  }
  return 'medium'
}

const readHeaderCollapsed = () => {
  if (typeof window === 'undefined') return false
  try {
    return localStorage.getItem(HEADER_COLLAPSED_KEY) === '1'
  } catch {
    return false
  }
}

const viewMode = ref<StoryboardViewMode>(readViewMode())
const overviewDensity = ref<OverviewDensity>(readDensity())
const headerCollapsed = ref(readHeaderCollapsed())
const shotFilter = ref<ShotFilterMode>('all')

watch(viewMode, (v) => {
  try {
    localStorage.setItem(VIEW_MODE_KEY, v)
  } catch {
    // ignore
  }
})

watch(overviewDensity, (v) => {
  try {
    localStorage.setItem(DENSITY_KEY, v)
  } catch {
    // ignore
  }
})

watch(headerCollapsed, (v) => {
  try {
    localStorage.setItem(HEADER_COLLAPSED_KEY, v ? '1' : '0')
  } catch {
    // ignore
  }
})

const viewModeOptions = [
  { label: '全貌总览', value: 'overview' },
  { label: '故事板', value: 'board' },
  { label: '导演分镜表', value: 'table' },
  { label: '动态预演', value: 'animatic' },
]

const densityOptions: Array<{ label: string; value: OverviewDensity }> = [
  { label: '紧凑', value: 'compact' },
  { label: '适中', value: 'medium' },
  { label: '舒适', value: 'comfortable' },
]

const showNovelPanel = ref(typeof window !== 'undefined' ? window.innerWidth > 1180 : true)

const loreMap = computed(() => new Map(loreEntries.value.map((e) => [String(e.id), e])))
const groupMap = computed(() => new Map(castingGroups.value.map((g) => [g.id, g])))
const timelineMap = computed(() => new Map(timelineEvents.value.map((t) => [String(t.id), t])))
const chapterMap = computed(() => new Map(chapters.value.map((c) => [String(c.id), c])))

/** 预构建资产主参考图索引，避免卡片渲染期 O(N*M) 重复遍历定妆组 */
const characterPrimaryImageMap = computed(() => {
  const map = new Map<string, string>()
  const byChar = new Map<string, CharacterImageGroup[]>()
  for (const g of castingGroups.value) {
    const key = String(g.characterId)
    const list = byChar.get(key)
    if (list) list.push(g)
    else byChar.set(key, [g])
  }
  byChar.forEach((groups, charKey) => {
    const sorted = groups.length > 1
      ? groups.slice().sort((a, b) => Number(Boolean(b.isDefault)) - Number(Boolean(a.isDefault)))
      : groups
    for (const grp of sorted) {
      const img = grp.images.find((i) => i.isPrimary) ?? grp.images[0]
      if (img?.url) {
        map.set(charKey, img.url)
        break
      }
    }
  })
  return map
})

const episodeTabItems = computed(() =>
  episodes.value.map((ep) => {
    const loaded = ep.shotsLoaded !== false
    return {
      ep,
      shotCount: loaded ? ep.shots.length : (ep.shotCount ?? ep.shots.length),
      durationSec: loaded
        ? ep.shots.reduce((sum, s) => sum + s.durationSec, 0)
        : (ep.totalDurationSec ?? 0),
    }
  }),
)

const activeEpisode = computed(
  () => episodes.value.find((ep) => ep.id === selectedEpisodeId.value) ?? null,
)

const activeShots = computed(() => activeEpisode.value?.shots ?? [])

/** 预计算故事板卡片渲染所需的派生态，消除模板中重复调用 getSelectedTake / speechCheckOf */
const shotCardItems = computed(() =>
  activeShots.value.map((shot, idx) => ({
    shot,
    idx,
    code: formatShotCode(idx),
    selectedTake: getSelectedTake(shot),
    speechCheck: estimateDialogueSeconds(shot, voices.value),
  })),
)

const shotStatusStats = computed(() => {
  const counts = {
    total: shotCardItems.value.length,
    draft: 0,
    keyframe_ready: 0,
    video_ready: 0,
    approved: 0,
    missing_image: 0,
    overrun: 0,
  }
  for (const item of shotCardItems.value) {
    counts[item.shot.status] += 1
    if (!item.selectedTake?.imageUrl) counts.missing_image += 1
    if (item.speechCheck.isOverrun) counts.overrun += 1
  }
  return counts
})

const filteredShotCardItems = computed(() => {
  const f = shotFilter.value
  if (f === 'all') return shotCardItems.value
  if (f === 'missing_image') return shotCardItems.value.filter((i) => !i.selectedTake?.imageUrl)
  if (f === 'overrun') return shotCardItems.value.filter((i) => i.speechCheck.isOverrun)
  return shotCardItems.value.filter((i) => i.shot.status === f)
})

const overviewEntries = computed(() =>
  filteredShotCardItems.value.map((item) => ({
    shot: item.shot,
    originalIndex: item.idx,
  })),
)

const filteredShots = computed(() => filteredShotCardItems.value.map((i) => i.shot))

const shotCodeMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {}
  for (const item of shotCardItems.value) {
    map[item.shot.id] = item.code
  }
  return map
})

const filterChips = computed<Array<{ value: ShotFilterMode; label: string; count: number; tone?: string }>>(() => {
  const s = shotStatusStats.value
  const list: Array<{ value: ShotFilterMode; label: string; count: number; tone?: string }> = [
    { value: 'all', label: '全部', count: s.total },
    { value: 'draft', label: '草稿', count: s.draft, tone: 'muted' },
    { value: 'keyframe_ready', label: '首帧就绪', count: s.keyframe_ready, tone: 'warning' },
    { value: 'video_ready', label: '视频就绪', count: s.video_ready, tone: 'brand' },
    { value: 'approved', label: '已定稿', count: s.approved, tone: 'success' },
  ]
  if (s.missing_image > 0) {
    list.push({ value: 'missing_image', label: '待生图', count: s.missing_image, tone: 'muted' })
  }
  if (s.overrun > 0) {
    list.push({ value: 'overrun', label: '语速超标', count: s.overrun, tone: 'danger' })
  }
  return list
})

const diagnosticSummary = computed(() => {
  let ok = 0
  let warn = 0
  let error = 0
  for (const d of diagnostics.value) {
    if (d.level === 'ok') ok += 1
    else if (d.level === 'error') error += 1
    else warn += 1
  }
  return { ok, warn, error }
})

watch(selectedEpisodeId, () => {
  shotFilter.value = 'all'
})

const diagnostics = computed(() =>
  activeEpisode.value && activeEpisode.value.shotsLoaded !== false
    ? runPacingDiagnostics(activeEpisode.value, voices.value)
    : [],
)

const totalDurationSec = computed(() =>
  activeShots.value.reduce((sum, s) => sum + s.durationSec, 0),
)

// ----------------------------------------------------------------- 左侧原文章节加载（仅展开时按需拉取并缓存）

const activeChapterId = ref<EntityId | null>(null)
const chapterDetail = ref<ChapterDetail | null>(null)
const chapterLoading = ref(false)
const chapterCache = new Map<string, ChapterDetail>()

const shouldLoadChapter = computed(
  () => showNovelPanel.value && viewMode.value !== 'animatic',
)

const syncDefaultChapter = () => {
  const ep = activeEpisode.value
  const preferred = ep?.chapterIds[0] ?? chapters.value[0]?.id ?? null
  if (preferred && String(preferred) !== String(activeChapterId.value ?? '')) {
    activeChapterId.value = preferred
  }
}

watch(
  [workId, activeChapterId, shouldLoadChapter],
  async ([wId, cId, needLoad]) => {
    if (!wId || !cId) {
      chapterDetail.value = null
      return
    }
    const cacheKey = `${wId}:${cId}`
    const cached = chapterCache.get(cacheKey)
    if (cached) {
      chapterDetail.value = cached
      return
    }
    if (!needLoad) {
      return
    }
    chapterLoading.value = true
    try {
      const detail = await fetchChapter(wId, cId)
      chapterCache.set(cacheKey, detail)
      if (workId.value === wId && String(activeChapterId.value ?? '') === String(cId)) {
        chapterDetail.value = detail
      }
    } catch {
      if (workId.value === wId && String(activeChapterId.value ?? '') === String(cId)) {
        chapterDetail.value = null
      }
    } finally {
      if (workId.value === wId && String(activeChapterId.value ?? '') === String(cId)) {
        chapterLoading.value = false
      }
    }
  },
  { immediate: true },
)

/**
 * 渐进式加载当前作品数据：
 * - 第一阶段（关键路径）：仅等待精简分镜集（活跃集带镜头明细，其余集仅统计），立刻解除首屏加载态
 * - 第二阶段（并行无阻塞）：目录、设定、时间线、定妆、音色与画风圣经同步回填，不拖慢首帧可见时间
 * - 第三阶段（按需懒加载）：发行配置仅在打开成本估算弹窗时请求；章节正文仅在展开原文栏时请求
 */
const loadBundle = async (force = false) => {
  const id = workId.value
  if (!id) return
  if (!force && id === lastLoadedWorkId && (loading.value || episodes.value.length > 0)) {
    return
  }
  lastLoadedWorkId = id
  loading.value = true
  loadFailed.value = false
  episodeLoading.value = false
  distConfigLoadedForWork.value = ''

  // 立即并行触发第二阶段辅助元数据，不阻塞首屏分镜墙渲染
  void fetchToc(id)
    .then((toc) => {
      if (workId.value !== id) return
      chapters.value = toc.chapters
      syncDefaultChapter()
    })
    .catch(() => {
      if (workId.value === id) chapters.value = []
    })

  void fetchLoreEntries(id)
    .then((lore) => {
      if (workId.value === id) loreEntries.value = lore
    })
    .catch(() => {
      if (workId.value === id) loreEntries.value = []
    })

  void fetchTimelineEvents(id)
    .then((tls) => {
      if (workId.value === id) timelineEvents.value = tls
    })
    .catch(() => {
      if (workId.value === id) timelineEvents.value = []
    })

  void fetchCharacterImageGroups(id)
    .then((groups) => {
      if (workId.value === id) castingGroups.value = groups
    })
    .catch(() => {
      if (workId.value === id) castingGroups.value = []
    })

  void fetchCharacterVoices(id)
    .then((voiceList) => {
      if (workId.value === id) voices.value = voiceList
    })
    .catch(() => {
      if (workId.value === id) voices.value = []
    })

  void fetchWorkStyleBible(id)
    .then((bible) => {
      if (workId.value === id) styleBible.value = bible
    })
    .catch(() => {
      if (workId.value === id) styleBible.value = null
    })

  try {
    const eps = await fetchStoryboardEpisodesLite(id, queryEpisodeId.value || undefined)
    if (workId.value !== id) return
    episodes.value = eps

    const epTarget =
      queryEpisodeId.value && eps.some((e) => e.id === queryEpisodeId.value)
        ? queryEpisodeId.value
        : eps[0]?.id ?? ''
    selectedEpisodeId.value = epTarget

    const ep = eps.find((e) => e.id === epTarget)
    selectedShotId.value =
      queryShotId.value && ep?.shots.some((s) => s.id === queryShotId.value)
        ? queryShotId.value
        : ep?.shots[0]?.id ?? ''

    if (queryOf('openInspector') === '1' && selectedShotId.value) {
      inspectorInitialTab.value = queryOf('tab') === 'visual' ? 'visual' : 'script'
      inspectorMounted.value = true
      inspectorOpen.value = true
    }

    syncDefaultChapter()
  } catch {
    if (workId.value === id) {
      lastLoadedWorkId = ''
      loadFailed.value = true
    }
  } finally {
    if (workId.value === id) loading.value = false
  }
}

/** 切换至尚未展开镜头明细的分镜集时按需拉取单集完整镜头 */
const ensureEpisodeShotsLoaded = async (ep: StoryboardEpisode) => {
  if (ep.shotsLoaded !== false) return
  const targetWorkId = workId.value
  const targetEpId = ep.id
  if (!targetWorkId || !targetEpId) return
  episodeLoading.value = true
  try {
    const full = await fetchStoryboardEpisodeDetail(targetWorkId, targetEpId)
    if (workId.value !== targetWorkId) return
    replaceEpisodeInState(full)
    if (selectedEpisodeId.value === targetEpId) {
      selectedShotId.value = full.shots[0]?.id ?? ''
    }
  } catch {
    if (workId.value === targetWorkId && selectedEpisodeId.value === targetEpId) {
      ElMessage.error(`加载「${ep.title}」镜头失败`)
    }
  } finally {
    if (selectedEpisodeId.value === targetEpId || workId.value !== targetWorkId) {
      episodeLoading.value = false
    }
  }
}

watch(selectedEpisodeId, () => {
  const ep = activeEpisode.value
  if (!ep) {
    selectedShotId.value = ''
    episodeLoading.value = false
    return
  }
  if (ep.shotsLoaded === false) {
    selectedShotId.value = ''
    void ensureEpisodeShotsLoaded(ep)
  } else {
    episodeLoading.value = false
    if (!ep.shots.some((s) => s.id === selectedShotId.value)) {
      selectedShotId.value = ep.shots[0]?.id ?? ''
    }
  }
  syncDefaultChapter()
})

watch(
  workId,
  (nextId) => {
    if (!nextId) return
    ensureWork()
    void loadBundle()
  },
  { immediate: true },
)

void loadWorks()

// ----------------------------------------------------------------- 分镜集 CRUD

const epDialogOpen = ref(false)
const epDialogMounted = ref(false)
const epSaving = ref(false)
const editingEpisode = ref<StoryboardEpisode | null>(null)

const nextEpisodeNo = computed(() =>
  episodes.value.reduce((max, ep) => Math.max(max, ep.episodeNo), 0) + 1,
)

const openCreateEpisode = () => {
  editingEpisode.value = null
  epDialogMounted.value = true
  epDialogOpen.value = true
}

const openEditEpisode = (ep: StoryboardEpisode) => {
  editingEpisode.value = ep
  epDialogMounted.value = true
  epDialogOpen.value = true
}

const replaceEpisodeInState = (updated: StoryboardEpisode) => {
  const normalized: StoryboardEpisode = {
    ...updated,
    shotCount: updated.shotsLoaded === false ? updated.shotCount : updated.shots.length,
    totalDurationSec:
      updated.shotsLoaded === false
        ? updated.totalDurationSec
        : updated.shots.reduce((sum, s) => sum + s.durationSec, 0),
    shotsLoaded: updated.shotsLoaded ?? true,
  }
  const idx = episodes.value.findIndex((e) => e.id === normalized.id)
  if (idx === -1) episodes.value.push(normalized)
  else episodes.value.splice(idx, 1, normalized)
  episodes.value.sort((a, b) => a.episodeNo - b.episodeNo)
}

const submitEpisodeForm = async (payload: EpisodeSaveRequest) => {
  epSaving.value = true
  try {
    if (editingEpisode.value) {
      const updated = await updateStoryboardEpisode(workId.value, editingEpisode.value.id, payload)
      replaceEpisodeInState(updated)
      ElMessage.success(`已更新「${updated.title}」`)
    } else {
      const created = await createStoryboardEpisode(workId.value, payload)
      replaceEpisodeInState(created)
      selectedEpisodeId.value = created.id
      ElMessage.success(`已创建「${created.title}」，现在可以从左侧原文划段拆镜`)
    }
    epDialogOpen.value = false
  } catch {
    ElMessage.error('保存分镜集失败')
  } finally {
    epSaving.value = false
  }
}

const removeEpisode = async (ep: StoryboardEpisode) => {
  try {
    await deleteStoryboardEpisode(workId.value, ep.id)
    episodes.value = episodes.value.filter((e) => e.id !== ep.id)
    selectedEpisodeId.value = episodes.value[0]?.id ?? ''
    ElMessage.success(`已删除「${ep.title}」`)
  } catch {
    ElMessage.error('删除失败')
  }
}

// ----------------------------------------------------------------- 镜头操作 & 智能拆镜

const persistShots = async (nextShots: StoryboardShot[], focusShotId?: string) => {
  if (!activeEpisode.value) return
  try {
    const updated = await saveEpisodeShots(workId.value, activeEpisode.value.id, nextShots)
    replaceEpisodeInState(updated)
    if (focusShotId) selectedShotId.value = focusShotId
  } catch {
    ElMessage.error('保存镜头变更失败')
  }
}

/** 从一段小说文本自动识别人物（并继承上一镜或默认定妆组）、地点、道具与对白 */
const buildShotFromText = (params: {
  chapterId?: EntityId | null
  paragraphIndexes: number[]
  text: string
  previousShot?: StoryboardShot | null
  beatType?: PlotBeatType
}): StoryboardShot => {
  const { chapterId, paragraphIndexes, text, previousShot, beatType } = params
  const characters = loreEntries.value.filter((e) => e.kind === 'character')
  const locations = loreEntries.value.filter((e) => e.kind === 'location')
  const items = loreEntries.value.filter((e) => e.kind === 'item')

  const matchedChars = characters.filter((c) => {
    const keys = [c.name, ...(c.aliases ?? [])].filter(Boolean)
    return keys.some((k) => text.includes(k))
  })

  const bindings: ShotCharacterBinding[] = matchedChars.map((c) => {
    // 优先继承上一镜同一角色的造型组，保持服化道连续性；其次使用默认出片组
    const prev = previousShot?.characterBindings.find(
      (b) => String(b.characterId) === String(c.id),
    )
    if (prev?.groupId) return { characterId: c.id, groupId: prev.groupId }
    const groups = castingGroups.value.filter((g) => String(g.characterId) === String(c.id))
    const def = groups.find((g) => g.isDefault) ?? groups[0]
    return { characterId: c.id, groupId: def?.id ?? null }
  })

  const matchedLoc = locations.find((l) => text.includes(l.name))
  const locationId = matchedLoc?.id ?? previousShot?.locationId ?? null
  let locationGroupId = previousShot?.locationGroupId ?? null
  if (matchedLoc) {
    const locGroups = castingGroups.value.filter(
      (g) => String(g.characterId) === String(matchedLoc.id),
    )
    locationGroupId = (locGroups.find((g) => g.isDefault) ?? locGroups[0])?.id ?? null
  }

  const matchedItemIds = items.filter((it) => text.includes(it.name)).map((it) => it.id)

  // 提取中文或英文引号内的对白
  const quoteMatches = Array.from(text.matchAll(/[“"]([^”"]+)[”"]/g))
    .map((m) => m[1]?.trim())
    .filter(Boolean)
  const dialogue = quoteMatches.join(' ')
  const hasDialogue = dialogue.length > 0
  const estSec = hasDialogue ? Math.min(8, Math.max(3, Math.ceil(dialogue.length / 4.2))) : 4

  const shot: StoryboardShot = {
    id: `shot-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    sortOrder: 0,
    durationSec: estSec,
    shotSize: hasDialogue ? 'medium_close' : 'medium',
    cameraMove: hasDialogue ? 'static' : 'push_in',
    cameraAngle: 'eye',
    continuity: previousShot ? 'cut' : 'cut',
    sourceChapterId: chapterId ?? null,
    sourceParagraphs: [...paragraphIndexes],
    sourceQuote: text.slice(0, 220),
    timelineEventId: activeEpisode.value?.timelineEventIds[0] ?? null,
    beatType: beatType ?? (hasDialogue ? 'conflict' : 'setup'),
    tension: hasDialogue ? 4 : 3,
    characterBindings: bindings,
    locationId,
    locationGroupId,
    itemIds: matchedItemIds,
    visualAction: text.slice(0, 140),
    dialogue: hasDialogue ? dialogue : null,
    speakerId: hasDialogue ? matchedChars[0]?.id ?? null : null,
    voiceMode: hasDialogue ? 'lipsync' : 'silent',
    sfx: '',
    imagePrompt: '',
    videoPrompt: '',
    videoConfig: null,
    status: 'draft',
    takes: [],
    updateTime: new Date().toISOString(),
  }

  shot.imagePrompt = assembleShotImagePrompt({
    shot,
    styleBible: styleBible.value,
    loreMap: loreMap.value,
    groupMap: groupMap.value,
  })
  shot.videoPrompt = assembleShotVideoPrompt({
    shot,
    styleBible: styleBible.value,
    loreMap: loreMap.value,
    groupMap: groupMap.value,
  })
  return shot
}

const onCreateShotFromParagraphs = async (payload: {
  chapterId: EntityId
  paragraphIndexes: number[]
  text: string
}) => {
  if (!activeEpisode.value) return
  const prev = activeShots.value[activeShots.value.length - 1] ?? null
  const isFirst = activeShots.value.length === 0
  const created = buildShotFromText({
    chapterId: payload.chapterId,
    paragraphIndexes: payload.paragraphIndexes,
    text: payload.text,
    previousShot: prev,
    beatType: isFirst ? 'hook' : undefined,
  })
  await persistShots([...activeShots.value, created], created.id)
  ElMessage.success(
    `已从第 ${payload.paragraphIndexes.join('、')} 段生成镜头 ${formatShotCode(activeShots.value.length - 1)}，并自动绑定定妆资产`,
  )
}

const onAutoSplitChapter = async (payload: { chapterId: EntityId; paragraphs: string[] }) => {
  if (!activeEpisode.value) return
  const built: StoryboardShot[] = []
  let prev = activeShots.value[activeShots.value.length - 1] ?? null
  payload.paragraphs.forEach((text, idx) => {
    const beat: PlotBeatType =
      idx === 0
        ? 'hook'
        : idx === payload.paragraphs.length - 1
          ? 'cliffhanger'
          : idx === payload.paragraphs.length - 2
            ? 'climax'
            : idx % 2 === 1
              ? 'setup'
              : 'conflict'
    const shot = buildShotFromText({
      chapterId: payload.chapterId,
      paragraphIndexes: [idx + 1],
      text,
      previousShot: prev,
      beatType: beat,
    })
    built.push(shot)
    prev = shot
  })
  await persistShots([...activeShots.value, ...built], built[0]?.id)
  ElMessage.success(`已智能拆出 ${built.length} 个分镜，并自动关联原文与视觉定妆组`)
}

const addBlankShot = async () => {
  if (!activeEpisode.value) return
  const prev = activeShots.value[activeShots.value.length - 1] ?? null
  const created: StoryboardShot = {
    id: `shot-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
    sortOrder: 0,
    durationSec: 4,
    shotSize: 'medium',
    cameraMove: 'static',
    cameraAngle: 'eye',
    continuity: prev ? 'cut' : 'cut',
    sourceChapterId: activeChapterId.value,
    sourceParagraphs: [],
    sourceQuote: null,
    timelineEventId: prev?.timelineEventId ?? activeEpisode.value.timelineEventIds[0] ?? null,
    beatType: activeShots.value.length === 0 ? 'hook' : 'setup',
    tension: 3,
    characterBindings: prev ? prev.characterBindings.map((b) => ({ ...b })) : [],
    locationId: prev?.locationId ?? null,
    locationGroupId: prev?.locationGroupId ?? null,
    itemIds: [],
    visualAction: '',
    dialogue: null,
    speakerId: null,
    voiceMode: 'silent',
    sfx: '',
    imagePrompt: '',
    videoPrompt: '',
    videoConfig: null,
    status: 'draft',
    takes: [],
    updateTime: new Date().toISOString(),
  }
  await persistShots([...activeShots.value, created], created.id)
  openInspector(created.id)
}

const moveShot = async (index: number, offset: -1 | 1) => {
  const target = index + offset
  if (target < 0 || target >= activeShots.value.length) return
  const next = activeShots.value.slice()
  const [moved] = next.splice(index, 1)
  next.splice(target, 0, moved!)
  await persistShots(next, moved!.id)
}

const removeShot = async (shotId: string) => {
  const next = activeShots.value.filter((s) => s.id !== shotId)
  await persistShots(next, next[0]?.id ?? '')
  ElMessage.success('已移除镜头')
}

// ----------------------------------------------------------------- 精修抽屉 & 导出

const inspectorOpen = ref(false)
const inspectorMounted = ref(false)

const inspectedIndex = computed(() =>
  activeShots.value.findIndex((s) => s.id === selectedShotId.value),
)
const inspectedShot = computed(() =>
  inspectedIndex.value >= 0 ? activeShots.value[inspectedIndex.value] ?? null : null,
)
const inspectedCode = computed(() =>
  inspectedIndex.value >= 0 ? formatShotCode(inspectedIndex.value) : '',
)

const inspectorInitialTab = ref<'script' | 'visual'>('script')

const openInspector = (shotId: string, tab: 'script' | 'visual' = 'script') => {
  selectedShotId.value = shotId
  inspectorInitialTab.value = tab
  inspectorMounted.value = true
  inspectorOpen.value = true
}

const onShotSyncedFromServer = async (syncedShot?: StoryboardShot) => {
  const ep = activeEpisode.value
  if (!ep) return
  if (syncedShot) {
    replaceEpisodeInState({
      ...ep,
      shots: ep.shots.map((s) => (s.id === syncedShot.id ? syncedShot : s)),
    })
    return
  }
  if (!workId.value) return
  try {
    const refreshed = await fetchStoryboardEpisodeDetail(workId.value, ep.id)
    replaceEpisodeInState(refreshed)
  } catch {
    // 忽略静默刷新失败
  }
}

const onSaveShot = async (updated: StoryboardShot) => {
  const next = activeShots.value.map((s) => (s.id === updated.id ? updated : s))
  await persistShots(next, updated.id)
  ElMessage.success(`已保存 ${inspectedCode.value}`)
}

const exportOpen = ref(false)
const exportMounted = ref(false)
const costOpen = ref(false)
const costMounted = ref(false)
const batchGenOpen = ref(false)
const batchGenMounted = ref(false)

const openExportDialog = () => {
  exportMounted.value = true
  exportOpen.value = true
}

const openCostDialog = () => {
  costMounted.value = true
  costOpen.value = true
  const id = workId.value
  if (id && distConfigLoadedForWork.value !== id) {
    distConfigLoadedForWork.value = id
    void fetchWorkDistributionConfig(id)
      .then((cfg) => {
        if (workId.value === id && cfg?.plannedTotalEpisodes) {
          plannedEpisodes.value = cfg.plannedTotalEpisodes
        }
      })
      .catch(() => {
        // 保持默认值
      })
  }
}

const openBatchGenDialog = () => {
  batchGenMounted.value = true
  batchGenOpen.value = true
}

/** 串行落库锁：多线程并发生成完成时按顺序合并写盘，避免并发保存互相覆盖 */
let persistChain: Promise<void> = Promise.resolve()

const onBatchShotGenerated = (payload: BatchKeyframeGeneratedEvent) => {
  persistChain = persistChain.then(async () => {
    const ep = activeEpisode.value
    if (!ep) return
    const targetShot = ep.shots.find((s) => s.id === payload.shotId)
    if (!targetShot) return
    const nextTakes = targetShot.takes.map((t) => ({
      ...t,
      selected: payload.setAsSelected ? false : t.selected,
    }))
    const nextIdx = nextTakes.length + 1
    const costSec = payload.result.costMs ? ` · ${(payload.result.costMs / 1000).toFixed(1)}s` : ''
    nextTakes.push({
      id: `take-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
      label: `Take ${nextIdx} · 批量并发首帧`,
      kind: 'keyframe',
      imageUrl: payload.result.url,
      model: payload.result.model
        ? `${payload.result.provider}/${payload.result.model}`
        : `AI (${payload.result.mode === 'i2i' ? '参考图' : '文生图'})`,
      note: `${payload.refCount > 0 ? `参考 ${payload.refCount} 张定妆` : '文生图'}${costSec}`,
      selected: payload.setAsSelected || nextTakes.length === 0,
      createTime: new Date().toISOString(),
    })
    const updatedShot: StoryboardShot = {
      ...targetShot,
      imagePrompt: targetShot.imagePrompt?.trim() ? targetShot.imagePrompt : payload.usedPrompt,
      status: targetShot.status === 'draft' ? 'keyframe_ready' : targetShot.status,
      takes: nextTakes,
      updateTime: new Date().toISOString(),
    }
    const nextShots = ep.shots.map((s) => (s.id === updatedShot.id ? updatedShot : s))
    await persistShots(nextShots)
  })
}

/** 按标准档实时估算本集成本（用于工具条快捷展示） */
const quickEstimatedCost = computed(() => {
  const shots = activeShots.value
  const imgCost = shots.length * 3 * 0.25
  const vidCost = totalDurationSec.value * 2.2 * 0.6
  const lipCost = shots.filter((s) => s.voiceMode === 'lipsync').length * 1.5
  return (imgCost + vidCost + lipCost).toFixed(1)
})

const BEAT_TAG_TYPE: Record<PlotBeatType, 'primary' | 'info' | 'warning' | 'danger' | 'success'> = {
  hook: 'primary',
  setup: 'info',
  conflict: 'warning',
  twist: 'warning',
  climax: 'danger',
  cliffhanger: 'danger',
}

const STATUS_TAG_TYPE: Record<ShotStatus, 'info' | 'warning' | 'primary' | 'success'> = {
  draft: 'info',
  keyframe_ready: 'warning',
  video_ready: 'primary',
  approved: 'success',
}

// ----------------------------------------------------------------- 大图放大预览（ElImageViewer）

const viewerOpen = ref(false)
const viewerIndex = ref(0)

/** 本集所有含首帧图的镜头预览清单（支持全屏缩放、旋转与左右切换） */
const episodeImageList = computed(() =>
  activeShots.value
    .map((shot) => ({
      shotId: shot.id,
      url: getSelectedTake(shot)?.imageUrl || '',
    }))
    .filter((item) => Boolean(item.url)),
)

const viewerUrls = computed(() => episodeImageList.value.map((item) => item.url))

const openShotImagePreview = (shotId: string) => {
  const idx = episodeImageList.value.findIndex((item) => item.shotId === shotId)
  if (idx === -1) return
  viewerIndex.value = idx
  viewerOpen.value = true
}

const onCardMediaClick = (shot: StoryboardShot) => {
  selectedShotId.value = shot.id
  if (getSelectedTake(shot)?.imageUrl) {
    openShotImagePreview(shot.id)
    return
  }
  openInspector(shot.id)
}

// ----------------------------------------------------------------- 基于当前首帧「以图改图 / 精修重绘」

const refineOpen = ref(false)
const refineMounted = ref(false)
const refiningShotId = ref('')
const refiningSourceUrl = ref('')
const refiningSourceLabel = ref('')

const refiningShotIndex = computed(() =>
  activeShots.value.findIndex((s) => s.id === refiningShotId.value),
)
const refiningShot = computed(() =>
  refiningShotIndex.value >= 0 ? activeShots.value[refiningShotIndex.value] ?? null : null,
)
const refiningShotCode = computed(() =>
  refiningShotIndex.value >= 0 ? formatShotCode(refiningShotIndex.value) : '',
)

const refiningBasePrompt = computed(() => {
  const shot = refiningShot.value
  if (!shot) return ''
  return (
    shot.imagePrompt?.trim() ||
    assembleShotImagePrompt({
      shot,
      styleBible: styleBible.value,
      loreMap: loreMap.value,
      groupMap: groupMap.value,
    })
  )
})

const refiningExtraRefs = computed<RefineExtraReference[]>(() => {
  const shot = refiningShot.value
  if (!shot) return []
  const out: RefineExtraReference[] = []
  const seen = new Set<string>([refiningSourceUrl.value])
  const pushRef = (url: string | null | undefined, label: string) => {
    if (!url || seen.has(url)) return
    seen.add(url)
    out.push({ url, label })
  }
  for (const b of shot.characterBindings) {
    const name = loreMap.value.get(String(b.characterId))?.name ?? '角色'
    if (b.groupId) {
      const grp = groupMap.value.get(b.groupId)
      const img = grp?.images.find((i) => i.isPrimary) ?? grp?.images[0]
      pushRef(img?.url, `${name} · ${grp?.name ?? '定妆'}`)
    } else {
      pushRef(getCharacterPrimaryImageUrl(castingGroups.value, b.characterId), `${name} · 主定妆`)
    }
  }
  if (shot.locationGroupId) {
    const grp = groupMap.value.get(shot.locationGroupId)
    const img = grp?.images.find((i) => i.isPrimary) ?? grp?.images[0]
    const locName = shot.locationId ? loreMap.value.get(String(shot.locationId))?.name ?? '场景' : '场景'
    pushRef(img?.url, `${locName} · ${grp?.name ?? '场景'}`)
  } else if (shot.locationId) {
    const locName = loreMap.value.get(String(shot.locationId))?.name ?? '场景'
    pushRef(getCharacterPrimaryImageUrl(castingGroups.value, shot.locationId), `${locName} · 场景`)
  }
  return out
})

const openShotRefine = (shot: StoryboardShot) => {
  const take = getSelectedTake(shot)
  if (!take?.imageUrl) {
    openInspector(shot.id)
    return
  }
  selectedShotId.value = shot.id
  refiningShotId.value = shot.id
  refiningSourceUrl.value = take.imageUrl
  refiningSourceLabel.value = take.label || '当前选定首帧'
  refineMounted.value = true
  refineOpen.value = true
}

const onApplyShotRefine = async (payload: ImageRefineApplyPayload) => {
  const shot = refiningShot.value
  if (!shot) return
  const nextTakes = shot.takes.map((t) => ({ ...t, selected: false }))
  const nextIdx = nextTakes.length + 1
  const costSec = payload.result.costMs ? ` · ${(payload.result.costMs / 1000).toFixed(1)}s` : ''
  nextTakes.push({
    id: `take-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
    label: `Take ${nextIdx} · 精修改图`,
    kind: 'keyframe',
    imageUrl: payload.result.url,
    model: payload.result.model
      ? `${payload.result.provider}/${payload.result.model}`
      : `AI 改图 (${payload.result.mode === 'i2i' ? '精修' : '重抽'})`,
    note: `${payload.instruction.slice(0, 80)}${costSec}`,
    selected: true,
    createTime: new Date().toISOString(),
  })
  const updatedShot: StoryboardShot = {
    ...shot,
    status: shot.status === 'draft' ? 'keyframe_ready' : shot.status,
    takes: nextTakes,
    updateTime: new Date().toISOString(),
  }
  const nextShots = activeShots.value.map((s) => (s.id === updatedShot.id ? updatedShot : s))
  await persistShots(nextShots, updatedShot.id)
  ElMessage.success(`已为 ${refiningShotCode.value} 新增并选定 Take ${nextIdx}（原版本保留在抽卡池中）`)
}
</script>

<template>
  <div class="page storyboard-page">
    <header class="head">
      <div>
        <h1 class="page-title">分镜台</h1>
        <p class="page-subtitle">
          串联小说原文段落、时间线剧情走势与视觉定妆资产，完成短剧拆镜、节奏校验与生视频任务导出。
        </p>
      </div>
      <div v-if="works.length || workId" class="head__actions">
        <ElSelect
          :model-value="workId"
          class="work-picker"
          filterable
          :loading="worksLoading"
          placeholder="选择作品"
          aria-label="当前作品"
          @update:model-value="(val) => onPickWork(String(val))"
        >
          <template #prefix>
            <Icon icon="lucide:book-open" class="picker-icon" />
          </template>
          <ElOption v-for="item in works" :key="item.id" :label="item.title" :value="String(item.id)" />
        </ElSelect>

        <ElButton :disabled="!activeEpisode || episodeLoading" @click="openExportDialog">
          <Icon icon="lucide:download" class="btn-icon" />
          导出工程 / SRT
        </ElButton>
        <ElButton type="primary" :disabled="!workId" @click="openCreateEpisode">
          <Icon icon="lucide:clapperboard" class="btn-icon" />
          新建分镜集
        </ElButton>
      </div>
    </header>

    <StateBlock v-if="worksLoading && !workId" state="loading" />
    <StateBlock
      v-else-if="worksFailed && !workId"
      state="error"
      description="加载作品列表失败。"
      action-label="重试"
      @action="loadWorks"
    />
    <StateBlock
      v-else-if="!worksLoading && !worksFailed && works.length === 0"
      state="empty"
      title="还没有作品"
      description="先创建一部作品并写好章节，再回来拆分短剧分镜。"
      action-label="前往我的作品"
      @action="router.push('/works')"
    />

    <template v-else>
      <StateBlock v-if="loading" state="loading" />
      <StateBlock
        v-else-if="loadFailed"
        state="error"
        description="加载分镜数据失败。"
        action-label="重试"
        @action="() => loadBundle(true)"
      />
      <StateBlock
        v-else-if="episodes.length === 0"
        state="empty"
        title="还没有分镜集"
        description="新建「第 1 集」，绑定来源小说章节与时间线事件，即可一键划段拆镜。"
        action-label="新建第 1 集分镜"
        @action="openCreateEpisode"
      />

      <template v-else-if="activeEpisode">
        <!-- 剧集切换条 -->
        <div class="ep-bar">
          <div class="ep-tabs" role="tablist" aria-label="分镜剧集列表">
            <button
              v-for="tab in episodeTabItems"
              :key="tab.ep.id"
              type="button"
              role="tab"
              :aria-selected="tab.ep.id === selectedEpisodeId"
              :class="['ep-tab', { 'ep-tab--active': tab.ep.id === selectedEpisodeId }]"
              @click="selectedEpisodeId = tab.ep.id"
            >
              <strong>{{ tab.ep.title }}</strong>
              <span>{{ tab.shotCount }} 镜 · {{ tab.durationSec }}s · {{ tab.ep.aspectRatio }}</span>
            </button>
          </div>

          <div class="ep-bar__ops">
            <ElButton
              size="small"
              plain
              @click="router.push({ name: 'episodes', query: { workId } })"
            >
              <Icon icon="lucide:tv" class="btn-icon" />
              剧集与发行
            </ElButton>
            <ElButton size="small" @click="openEditEpisode(activeEpisode)">编辑本集骨架</ElButton>
            <ElPopconfirm
              :title="`确定删除「${activeEpisode.title}」？`"
              confirm-button-text="删除"
              cancel-button-text="取消"
              confirm-button-type="danger"
              @confirm="removeEpisode(activeEpisode)"
            >
              <template #reference>
                <ElButton size="small" type="danger" plain>删除本集</ElButton>
              </template>
            </ElPopconfirm>
          </div>
        </div>

        <!-- 折叠态极简顶部条（省出 ~400px 纵向空间以便看全貌） -->
        <div
          v-if="headerCollapsed"
          class="ep-compact-bar surface"
          role="region"
          aria-label="本集概览摘要"
        >
          <div class="ep-compact-bar__main">
            <ElTag v-if="activeEpisode.chapterIds.length" size="small" type="primary" effect="plain">
              {{ chapterMap.get(String(activeEpisode.chapterIds[0]))?.title ?? `章节#${activeEpisode.chapterIds[0]}` }}
            </ElTag>
            <span class="ep-compact-bar__hook">
              {{ activeEpisode.hook || activeEpisode.climax || '已收起本集骨架与张力曲线，专注全貌分镜视图' }}
            </span>
          </div>
          <div class="ep-compact-bar__right">
            <span v-if="diagnosticSummary.ok" class="mini-diag mini-diag--ok">
              <Icon icon="lucide:check-circle-2" />
              {{ diagnosticSummary.ok }}
            </span>
            <span v-if="diagnosticSummary.warn" class="mini-diag mini-diag--warn">
              <Icon icon="lucide:alert-triangle" />
              {{ diagnosticSummary.warn }}
            </span>
            <span v-if="diagnosticSummary.error" class="mini-diag mini-diag--error">
              <Icon icon="lucide:alert-octagon" />
              {{ diagnosticSummary.error }}
            </span>
            <ElButton size="small" text type="primary" @click="headerCollapsed = false">
              <Icon icon="lucide:chevrons-down" class="btn-icon" />
              展开骨架与曲线
            </ElButton>
          </div>
        </div>

        <template v-else>
          <!-- 本集骨架与关联锚点概览 -->
          <section class="ep-meta surface" aria-label="本集短剧骨架与原著关联">
            <div class="ep-meta__links">
              <span class="meta-label">改编章节：</span>
              <ElTag
                v-for="cid in activeEpisode.chapterIds"
                :key="String(cid)"
                size="small"
                type="primary"
                effect="plain"
                class="clickable-tag"
                @click="activeChapterId = cid; showNovelPanel = true"
              >
                {{ chapterMap.get(String(cid))?.title ?? `章节#${cid}` }}
              </ElTag>
              <span v-if="activeEpisode.chapterIds.length === 0" class="meta-muted">未绑定章节</span>

              <span class="meta-sep">|</span>

              <span class="meta-label">推进剧情：</span>
              <ElTag
                v-for="tid in activeEpisode.timelineEventIds"
                :key="String(tid)"
                size="small"
                type="warning"
                effect="plain"
                class="clickable-tag"
                @click="router.push({ name: 'timeline', query: { workId } })"
              >
                {{ timelineMap.get(String(tid))?.title ?? `事件#${tid}` }}
              </ElTag>
              <span v-if="activeEpisode.timelineEventIds.length === 0" class="meta-muted">未关联时间线</span>
            </div>

            <div v-if="activeEpisode.hook || activeEpisode.climax || activeEpisode.cliffhanger" class="ep-beats">
              <p v-if="activeEpisode.hook"><strong>黄金钩子：</strong>{{ activeEpisode.hook }}</p>
              <p v-if="activeEpisode.climax"><strong>中段爆点：</strong>{{ activeEpisode.climax }}</p>
              <p v-if="activeEpisode.cliffhanger"><strong>集尾卡点：</strong>{{ activeEpisode.cliffhanger }}</p>
            </div>
          </section>

          <!-- 顶部：ECharts 剧情走势曲线 + AI 编导节奏体检 -->
          <PlotArcChart
            :shots="activeShots"
            :selected-shot-id="selectedShotId"
            :timeline-map="timelineMap"
            :diagnostics="diagnostics"
            @select-shot="(id) => openInspector(id)"
          />
        </template>

        <!-- 视图切换与工具条 -->
        <div class="toolbar">
          <div class="toolbar__left">
            <ElButton
              size="small"
              :type="showNovelPanel ? 'primary' : undefined"
              :plain="showNovelPanel"
              @click="showNovelPanel = !showNovelPanel"
            >
              <Icon icon="lucide:book-open-text" class="btn-icon" />
              {{ showNovelPanel ? '收起原文对照' : '展开原文拆镜' }}
            </ElButton>
            <ElButton
              v-if="!headerCollapsed"
              size="small"
              plain
              @click="headerCollapsed = true"
            >
              <Icon icon="lucide:chevrons-up" class="btn-icon" />
              收起骨架曲线
            </ElButton>
            <ElSegmented v-model="viewMode" :options="viewModeOptions" size="small" />
            <ElSegmented
              v-if="viewMode === 'overview'"
              v-model="overviewDensity"
              :options="densityOptions"
              size="small"
              aria-label="全貌卡片密度"
            />
          </div>

          <div class="toolbar__right">
            <span class="toolbar__stat">
              共 {{ activeShots.length }} 镜 · 总计 {{ totalDurationSec }}s / 目标 {{ activeEpisode.targetDurationSec }}s
            </span>
            <ElButton size="small" plain :disabled="episodeLoading" @click="openCostDialog">
              <Icon icon="lucide:calculator" class="btn-icon" />
              成本预估 ¥{{ quickEstimatedCost }}
            </ElButton>
            <ElButton
              size="small"
              type="primary"
              plain
              :disabled="activeShots.length === 0 || episodeLoading"
              @click="openBatchGenDialog"
            >
              <Icon icon="lucide:zap" class="btn-icon" />
              批量并发生首帧
            </ElButton>
            <ElButton size="small" type="primary" :disabled="episodeLoading" @click="addBlankShot">
              <Icon icon="lucide:plus" class="btn-icon" />
              新增镜头
            </ElButton>
          </div>
        </div>

        <!-- 镜头进度条与快速状态筛选（全貌 / 故事板 / 分镜表共用） -->
        <div v-if="activeShots.length > 0 && viewMode !== 'animatic'" class="overview-strip surface">
          <div class="filter-chips" role="group" aria-label="按镜头状态筛选">
            <button
              v-for="chip in filterChips"
              :key="chip.value"
              type="button"
              :class="[
                'filter-chip',
                chip.tone ? `filter-chip--${chip.tone}` : '',
                { 'filter-chip--active': shotFilter === chip.value },
              ]"
              @click="shotFilter = chip.value"
            >
              <span v-if="chip.tone" class="filter-chip__dot" aria-hidden="true" />
              <span>{{ chip.label }}</span>
              <strong>{{ chip.count }}</strong>
            </button>
          </div>

          <div class="progress-stack" aria-label="本集镜头完成进度">
            <ElTooltip
              :content="`已定稿 ${shotStatusStats.approved} · 视频 ${shotStatusStats.video_ready} · 首帧 ${shotStatusStats.keyframe_ready} · 草稿 ${shotStatusStats.draft}`"
              placement="top"
            >
              <div class="progress-bar">
                <span
                  v-if="shotStatusStats.approved"
                  class="progress-bar__seg progress-bar__seg--approved"
                  :style="{ width: `${(shotStatusStats.approved / shotStatusStats.total) * 100}%` }"
                />
                <span
                  v-if="shotStatusStats.video_ready"
                  class="progress-bar__seg progress-bar__seg--video"
                  :style="{ width: `${(shotStatusStats.video_ready / shotStatusStats.total) * 100}%` }"
                />
                <span
                  v-if="shotStatusStats.keyframe_ready"
                  class="progress-bar__seg progress-bar__seg--keyframe"
                  :style="{ width: `${(shotStatusStats.keyframe_ready / shotStatusStats.total) * 100}%` }"
                />
              </div>
            </ElTooltip>
            <span class="progress-stack__pct">
              出图 {{ shotStatusStats.total - shotStatusStats.missing_image }}/{{ shotStatusStats.total }}
            </span>
          </div>
        </div>

        <!-- 主体工作区：左原文对照（可折叠）+ 右三视图 -->
        <div :class="['workspace', { 'workspace--split': showNovelPanel && viewMode !== 'animatic' }]">
          <NovelSourcePanel
            v-if="showNovelPanel && viewMode !== 'animatic'"
            :chapters="chapters"
            :active-chapter-id="activeChapterId"
            :chapter-detail="chapterDetail"
            :chapter-loading="chapterLoading"
            :shots="activeShots"
            :selected-shot-id="selectedShotId"
            @update:active-chapter-id="(id) => (activeChapterId = id)"
            @select-shot="(id) => (selectedShotId = id)"
            @create-shot-from-paragraphs="onCreateShotFromParagraphs"
            @auto-split-chapter="onAutoSplitChapter"
            @open-editor="(cid) => router.push(`/editor/${workId}/${cid}`)"
          />

          <div class="stage">
            <StateBlock v-if="episodeLoading" state="loading" />

            <!-- 视图 0：全貌总览灯箱墙 -->
            <template v-else-if="viewMode === 'overview'">
              <StateBlock
                v-if="activeShots.length === 0"
                state="empty"
                title="本集还没有镜头"
                description="在左侧原文勾选段落点「转为镜头」，或点「全章拆镜」快速生成本集初始分镜。"
                action-label="手动新增第一个镜头"
                @action="addBlankShot"
              />
              <StateBlock
                v-else-if="overviewEntries.length === 0"
                state="empty"
                title="当前筛选条件下没有镜头"
                description="切换状态筛选或回到「全部」查看本集所有分镜。"
                action-label="查看全部镜头"
                @action="shotFilter = 'all'"
              />
              <StoryboardOverviewGrid
                v-else
                :entries="overviewEntries"
                :selected-shot-id="selectedShotId"
                :aspect-ratio="activeEpisode.aspectRatio"
                :density="overviewDensity"
                :voices="voices"
                @select="(id) => (selectedShotId = id)"
                @open-inspector="openInspector"
                @preview-image="openShotImagePreview"
                @refine-image="openShotRefine"
              />
            </template>

            <!-- 视图 1：故事板卡片墙 -->
            <template v-else-if="viewMode === 'board'">
              <StateBlock
                v-if="activeShots.length === 0"
                state="empty"
                title="本集还没有镜头"
                description="在左侧原文勾选段落点「转为镜头」，或点「全章拆镜」快速生成本集初始分镜。"
                action-label="手动新增第一个镜头"
                @action="addBlankShot"
              />
              <StateBlock
                v-else-if="filteredShotCardItems.length === 0"
                state="empty"
                title="当前筛选条件下没有镜头"
                description="切换状态筛选或回到「全部」查看本集所有分镜。"
                action-label="查看全部镜头"
                @action="shotFilter = 'all'"
              />

              <div v-else class="shot-grid">
                <article
                  v-for="{ shot, idx, code, selectedTake, speechCheck } in filteredShotCardItems"
                  :key="shot.id"
                  :class="['shot-card surface', { 'shot-card--active': shot.id === selectedShotId }]"
                  @click="selectedShotId = shot.id"
                >
                  <div
                    :class="['shot-card__media', { 'shot-card__media--zoomable': Boolean(selectedTake?.imageUrl) }]"
                    :title="selectedTake?.imageUrl ? '点击放大查看首帧大图' : '点击进入镜头精修'"
                    @click.stop="onCardMediaClick(shot)"
                  >
                    <img
                      v-if="selectedTake?.imageUrl"
                      :src="selectedTake.imageUrl"
                      :alt="shot.visualAction"
                      loading="lazy"
                      decoding="async"
                    />
                    <video
                      v-else-if="selectedTake?.videoUrl"
                      :src="selectedTake.videoUrl || undefined"
                      muted
                      playsinline
                      preload="metadata"
                      class="shot-card__video"
                    />
                    <div v-else class="shot-card__blank">
                      <Icon icon="lucide:clapperboard" />
                      <span>待生成首帧</span>
                    </div>

                    <div class="shot-card__badges">
                      <ElTag size="small" type="primary" effect="dark">{{ code }}</ElTag>
                      <ElTag size="small" :type="BEAT_TAG_TYPE[shot.beatType]" effect="dark">
                        {{ PLOT_BEAT_LABEL[shot.beatType] }}
                      </ElTag>
                      <ElTag v-if="selectedTake?.videoUrl" size="small" type="success" effect="dark">
                        视频
                      </ElTag>
                    </div>

                    <div v-if="selectedTake?.imageUrl" class="shot-card__media-ops">
                      <button
                        type="button"
                        class="shot-card__media-btn"
                        title="基于此图精修 / 重新生成"
                        aria-label="基于此图精修改图"
                        @click.stop="openShotRefine(shot)"
                      >
                        <Icon icon="lucide:wand-sparkles" />
                      </button>
                      <button
                        type="button"
                        class="shot-card__media-btn"
                        title="放大查看首帧"
                        aria-label="放大查看首帧"
                        @click.stop="openShotImagePreview(shot.id)"
                      >
                        <Icon icon="lucide:zoom-in" />
                      </button>
                    </div>

                    <span class="shot-card__dur">
                      {{ shot.durationSec }}s · 张力 {{ shot.tension }}
                    </span>

                    <span v-if="shot.takes.length > 1" class="shot-card__takes">
                      {{ shot.takes.length }} 版抽卡
                    </span>
                  </div>

                  <div class="shot-card__body">
                    <div class="shot-card__meta-row">
                      <ElTag size="small" type="info" effect="plain">
                        {{ SHOT_SIZE_LABEL[shot.shotSize] }} · {{ CAMERA_MOVE_LABEL[shot.cameraMove] }}
                      </ElTag>
                      <ElTag
                        v-if="shot.continuity !== 'cut'"
                        size="small"
                        type="warning"
                        effect="plain"
                      >
                        {{ CONTINUITY_LABEL[shot.continuity] }}
                      </ElTag>
                      <ElTag size="small" :type="STATUS_TAG_TYPE[shot.status]" effect="plain">
                        {{ SHOT_STATUS_LABEL[shot.status] }}
                      </ElTag>
                    </div>

                    <p class="shot-card__action">
                      {{ shot.visualAction || '尚未填写画面描述，点此精修…' }}
                    </p>

                    <div v-if="shot.voiceMode !== 'silent' && shot.dialogue" class="shot-card__dialogue">
                      <div class="shot-card__dial-head">
                        <span>
                          {{ shot.speakerId ? loreMap.get(String(shot.speakerId))?.name : '旁白' }}
                          · {{ VOICE_MODE_LABEL[shot.voiceMode] }}
                        </span>
                        <ElTag
                          v-if="speechCheck.isOverrun"
                          size="small"
                          type="danger"
                          effect="dark"
                        >
                          超速 {{ speechCheck.estimatedSec }}s
                        </ElTag>
                      </div>
                      <p>“{{ shot.dialogue }}”</p>
                    </div>

                    <!-- 绑定的定妆角色与原文锚点 -->
                    <div class="shot-card__assets">
                      <div v-if="shot.characterBindings.length" class="avatar-row">
                        <ElTooltip
                          v-for="b in shot.characterBindings"
                          :key="String(b.characterId)"
                          :content="`${loreMap.get(String(b.characterId))?.name ?? ''} · ${b.groupId ? groupMap.get(b.groupId)?.name ?? '默认造型' : '未选定妆组'}`"
                          placement="top"
                        >
                          <img
                            v-if="characterPrimaryImageMap.get(String(b.characterId))"
                            :src="characterPrimaryImageMap.get(String(b.characterId))!"
                            class="mini-avatar"
                            loading="lazy"
                            decoding="async"
                            alt=""
                          />
                          <span v-else class="mini-avatar mini-avatar--text">
                            {{ (loreMap.get(String(b.characterId))?.name ?? '?').slice(0, 1) }}
                          </span>
                        </ElTooltip>
                      </div>
                      <span v-if="shot.sourceParagraphs.length" class="para-badge">
                        原文 P{{ shot.sourceParagraphs.join(',') }}
                      </span>
                    </div>

                    <footer class="shot-card__foot">
                      <div class="shot-card__move">
                        <ElButton
                          class="compact-btn"
                          size="small"
                          text
                          :disabled="shotFilter !== 'all' || idx === 0"
                          :title="shotFilter !== 'all' ? '切换到「全部」后可调序' : '前移'"
                          @click.stop="moveShot(idx, -1)"
                        >
                          <Icon icon="lucide:arrow-left" />
                        </ElButton>
                        <ElButton
                          class="compact-btn"
                          size="small"
                          text
                          :disabled="shotFilter !== 'all' || idx === activeShots.length - 1"
                          :title="shotFilter !== 'all' ? '切换到「全部」后可调序' : '后移'"
                          @click.stop="moveShot(idx, 1)"
                        >
                          <Icon icon="lucide:arrow-right" />
                        </ElButton>
                      </div>

                      <div class="shot-card__ops">
                        <ElButton size="small" text type="primary" @click.stop="openInspector(shot.id)">
                          精修 / Takes
                        </ElButton>
                        <ElPopconfirm
                          title="移除该镜头？"
                          confirm-button-text="移除"
                          cancel-button-text="取消"
                          confirm-button-type="danger"
                          @confirm="removeShot(shot.id)"
                        >
                          <template #reference>
                            <ElButton class="compact-btn" size="small" text type="danger" @click.stop>
                              <Icon icon="lucide:trash-2" />
                            </ElButton>
                          </template>
                        </ElPopconfirm>
                      </div>
                    </footer>
                  </div>
                </article>
              </div>
            </template>

            <!-- 视图 2：导演分镜表（异步懒加载） -->
            <StoryboardTableView
              v-else-if="viewMode === 'table'"
              :shots="filteredShots"
              :voices="voices"
              :code-map="shotCodeMap"
              @preview-image="openShotImagePreview"
              @open-inspector="openInspector"
            />

            <!-- 视图 3：有声动态预演（Animatic，异步懒加载） -->
            <AnimaticPlayer
              v-else
              :episode="activeEpisode"
              :lore-map="loreMap"
              :voices="voices"
              @edit-shot="(id) => openInspector(id)"
            />
          </div>
        </div>
      </template>
    </template>

    <!-- 单镜深度精修抽屉（首次打开时异步挂载） -->
    <ShotInspectorDrawer
      v-if="inspectorMounted"
      v-model:open="inspectorOpen"
      :work-id="workId"
      :episode-id="activeEpisode?.id ?? ''"
      :initial-tab="inspectorInitialTab"
      :shot="inspectedShot"
      :shot-code="inspectedCode"
      :aspect-ratio="activeEpisode?.aspectRatio"
      :lore-entries="loreEntries"
      :casting-groups="castingGroups"
      :voices="voices"
      :style-bible="styleBible"
      :timeline-events="timelineEvents"
      @save="onSaveShot"
      @shot-synced="onShotSyncedFromServer"
      @jump-casting="(id) => router.push({ name: 'casting', query: { workId, characterId: id } })"
    />

    <!-- 新建 / 编辑分镜集 -->
    <EpisodeFormDialog
      v-if="epDialogMounted"
      v-model:open="epDialogOpen"
      :saving="epSaving"
      :editing-episode="editingEpisode"
      :next-episode-no="nextEpisodeNo"
      :chapters="chapters"
      :timeline-events="timelineEvents"
      @submit="submitEpisodeForm"
    />

    <!-- 导出工程包 / SRT / Markdown -->
    <StoryboardExportDialog
      v-if="exportMounted"
      v-model:open="exportOpen"
      :work-title="currentWork?.title ?? ''"
      :episode="activeEpisode"
      :lore-entries="loreEntries"
      :casting-groups="castingGroups"
      :style-bible="styleBible"
    />

    <!-- AI 制作成本估算器 -->
    <ProductionCostDialog
      v-if="costMounted"
      v-model:open="costOpen"
      :episode="activeEpisode"
      :planned-episodes="plannedEpisodes"
    />

    <!-- 整集批量多线程并发生成首帧 -->
    <BatchGenerateKeyframesDialog
      v-if="batchGenMounted"
      v-model:open="batchGenOpen"
      :episode="activeEpisode"
      :lore-map="loreMap"
      :group-map="groupMap"
      :casting-groups="castingGroups"
      :style-bible="styleBible"
      @shot-generated="onBatchShotGenerated"
    />

    <!-- 首帧大图预览（支持缩放、旋转与左右切换同集分镜） -->
    <ElImageViewer
      v-if="viewerOpen"
      :url-list="viewerUrls"
      :initial-index="viewerIndex"
      :z-index="3500"
      show-progress
      hide-on-click-modal
      teleported
      @close="viewerOpen = false"
    />

    <!-- 基于当前首帧的以图改图 / 局部精修弹窗 -->
    <ImageRefineDialog
      v-if="refineMounted"
      v-model:open="refineOpen"
      :title="`精修改图 · ${refiningShotCode}`"
      :source-image-url="refiningSourceUrl"
      :source-label="refiningSourceLabel"
      :base-prompt="refiningBasePrompt"
      :negative-prompt="styleBible?.negativePrompt ?? ''"
      :aspect-ratio="activeEpisode?.aspectRatio || styleBible?.aspectRatio || '9:16'"
      :extra-references="refiningExtraRefs"
      prompt-code="scribe.image.storyboard.keyframe"
      :work-id="workId"
      apply-as-new-label="保存为新 Take 并选定入片"
      @apply="onApplyShotRefine"
    />
  </div>
</template>

<style scoped lang="scss">
.storyboard-page {
  max-width: 112rem;
}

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
  align-items: center;
  gap: 0.5rem;
}

.work-picker {
  width: 12.5rem;
}

.picker-icon {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-text-secondary);
}

.btn-icon {
  width: 0.9rem;
  height: 0.9rem;
  margin-right: 0.28rem;
}

/* ── 剧集条 ── */
.ep-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 0.85rem;
}

.ep-tabs {
  display: flex;
  flex-wrap: nowrap;
  gap: 0.5rem;
  flex: 1;
  min-width: 0;
  overflow-x: auto;
  padding-bottom: 2px;
}

.ep-tab {
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.15rem;
  padding: 0.5rem 0.85rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  cursor: pointer;
  transition:
    border-color 0.16s var(--ease-soft),
    background-color 0.16s var(--ease-soft);
}

.ep-tab--active {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
}

.ep-tab strong {
  font-size: 0.86rem;
}

.ep-tab span {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.ep-bar__ops {
  display: inline-flex;
  gap: 0.45rem;
}

/* ── 本集骨架概览 ── */
.ep-meta {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
  padding: 0.75rem 1rem;
  margin-bottom: 0.9rem;
}

.ep-meta__links {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.78rem;
}

.meta-label {
  font-weight: 600;
  color: var(--color-text-secondary);
}

.meta-muted {
  color: var(--color-text-secondary);
  opacity: 0.75;
}

.meta-sep {
  color: var(--color-border-strong);
  margin: 0 0.25rem;
}

.clickable-tag {
  cursor: pointer;
}

.ep-beats {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(15rem, 1fr));
  gap: 0.45rem 1rem;
  padding-top: 0.5rem;
  border-top: 1px dashed var(--color-border);
  font-size: 0.78rem;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

.ep-beats strong {
  color: var(--color-text-primary);
}

/* ── 折叠态极简顶部条 ── */
.ep-compact-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem 0.9rem;
  padding: 0.5rem 0.85rem;
  margin-bottom: 0.75rem;
}

.ep-compact-bar__main {
  flex: 1;
  min-width: 14rem;
  display: flex;
  align-items: center;
  gap: 0.5rem;
  overflow: hidden;
}

.ep-compact-bar__hook {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.ep-compact-bar__right {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  flex-shrink: 0;
}

.mini-diag {
  display: inline-flex;
  align-items: center;
  gap: 0.2rem;
  padding: 0.12rem 0.42rem;
  border-radius: 999px;
  font-size: 0.72rem;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.mini-diag svg {
  width: 0.78rem;
  height: 0.78rem;
}

.mini-diag--ok {
  background: color-mix(in srgb, var(--color-success) 10%, transparent);
  color: var(--color-success);
}

.mini-diag--warn {
  background: color-mix(in srgb, var(--color-warning) 12%, transparent);
  color: var(--color-warning);
}

.mini-diag--error {
  background: color-mix(in srgb, var(--color-danger) 12%, transparent);
  color: var(--color-danger);
}

/* ── 状态筛选与完成进度条 ── */
.overview-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem 1rem;
  padding: 0.5rem 0.8rem;
  margin-bottom: 0.85rem;
}

.filter-chips {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.35rem;
}

.filter-chip {
  display: inline-flex;
  align-items: center;
  gap: 0.32rem;
  padding: 0.22rem 0.55rem;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: var(--color-bg-canvas);
  color: var(--color-text-secondary);
  font-size: 0.75rem;
  font-weight: 500;
  cursor: pointer;
  transition:
    border-color 0.14s var(--ease-soft),
    background-color 0.14s var(--ease-soft),
    color 0.14s var(--ease-soft);
}

.filter-chip strong {
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.filter-chip:hover {
  border-color: var(--color-brand);
  color: var(--color-text-primary);
}

.filter-chip--active {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.filter-chip__dot {
  width: 0.42rem;
  height: 0.42rem;
  border-radius: 999px;
  background: var(--color-text-secondary);
}

.filter-chip--warning .filter-chip__dot {
  background: var(--color-warning);
}

.filter-chip--brand .filter-chip__dot {
  background: var(--color-brand);
}

.filter-chip--success .filter-chip__dot {
  background: var(--color-success);
}

.filter-chip--danger .filter-chip__dot {
  background: var(--color-danger);
}

.progress-stack {
  display: inline-flex;
  align-items: center;
  gap: 0.55rem;
  flex-shrink: 0;
}

.progress-bar {
  display: flex;
  width: 8.5rem;
  height: 0.42rem;
  border-radius: 999px;
  overflow: hidden;
  background: var(--color-bg-soft);
}

.progress-bar__seg {
  height: 100%;
  transition: width 0.24s var(--ease-soft);
}

.progress-bar__seg--approved {
  background: var(--color-success);
}

.progress-bar__seg--video {
  background: var(--color-brand);
}

.progress-bar__seg--keyframe {
  background: var(--color-warning);
}

.progress-stack__pct {
  font-size: 0.75rem;
  font-weight: 600;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

/* ── 工具条 ── */
.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin: 1rem 0 0.95rem;
}

.toolbar__left,
.toolbar__right {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.55rem;
}

.toolbar__stat {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

/* ── 主工作区 ── */
.workspace {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 1rem;
  align-items: start;
}

.workspace--split {
  grid-template-columns: 18.5rem minmax(0, 1fr);
}

.stage {
  position: relative;
  z-index: 2;
  min-width: 0;
}

/* ── 故事板卡片网格 ── */
.shot-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(15rem, 1fr));
  gap: 0.9rem;
}

.shot-card {
  position: relative;
  display: flex;
  flex-direction: column;
  background: var(--color-bg-surface);
  overflow: hidden;
  content-visibility: auto;
  contain-intrinsic-size: 240px 440px;
  transition:
    border-color 0.16s var(--ease-soft),
    box-shadow 0.16s var(--ease-soft);
}

.shot-card:hover {
  border-color: color-mix(in srgb, var(--color-brand) 48%, var(--color-border));
  box-shadow: var(--shadow-sm);
}

.shot-card--active {
  border-color: var(--color-brand);
  box-shadow: var(--shadow-sm);
}

.shot-card__media {
  position: relative;
  aspect-ratio: 3 / 4;
  max-height: 21.5rem;
  background: var(--color-bg-soft);
  overflow: hidden;
  cursor: pointer;
}

.shot-card__media--zoomable {
  cursor: zoom-in;
}

.shot-card__media img,
.shot-card__video {
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center top;
  display: block;
  transition: transform 0.22s var(--ease-soft);
}

.shot-card__media--zoomable:hover img {
  transform: scale(1.03);
}

.shot-card__media-ops {
  position: absolute;
  top: 0.5rem;
  right: 0.5rem;
  z-index: 3;
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
}

.shot-card__media-btn {
  display: inline-grid;
  place-items: center;
  width: 1.85rem;
  height: 1.85rem;
  border: 1px solid var(--color-border-strong);
  border-radius: 999px;
  background: color-mix(in srgb, var(--color-bg-surface) 86%, transparent);
  backdrop-filter: blur(6px);
  color: var(--color-text-primary);
  cursor: pointer;
  opacity: 0.88;
  transition:
    opacity 0.16s var(--ease-soft),
    transform 0.16s var(--ease-soft),
    background-color 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft);
}

.shot-card__media-btn svg {
  width: 0.95rem;
  height: 0.95rem;
}

.shot-card__media:hover .shot-card__media-btn,
.shot-card__media-btn:focus-visible {
  opacity: 1;
}

.shot-card__media-btn:hover {
  background: var(--color-brand);
  border-color: var(--color-brand);
  color: var(--color-on-brand);
  transform: scale(1.06);
}

.shot-card__blank {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.4rem;
  color: var(--color-text-secondary);
  font-size: 0.8rem;
}

.shot-card__blank svg {
  width: 1.8rem;
  height: 1.8rem;
  opacity: 0.5;
}

.shot-card__badges {
  position: absolute;
  top: 0.5rem;
  left: 0.5rem;
  display: flex;
  gap: 0.3rem;
}

.shot-card__dur {
  position: absolute;
  left: 0.5rem;
  bottom: 0.5rem;
  padding: 0.16rem 0.48rem;
  border-radius: var(--radius-sm);
  border: 1px solid var(--color-border-strong);
  background: color-mix(in srgb, var(--color-bg-surface) 88%, transparent);
  backdrop-filter: blur(6px);
  color: var(--color-text-primary);
  font-size: 0.72rem;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.shot-card__takes {
  position: absolute;
  right: 0.5rem;
  bottom: 0.5rem;
  padding: 0.16rem 0.45rem;
  border-radius: var(--radius-sm);
  background: var(--color-brand);
  color: var(--color-on-brand);
  font-size: 0.7rem;
  font-weight: 600;
}

.shot-card__body {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding: 0.75rem 0.8rem 0.55rem;
  flex: 1;
}

.shot-card__meta-row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.3rem;
}

.shot-card__action {
  font-size: 0.82rem;
  line-height: 1.55;
  color: var(--color-text-primary);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.shot-card__dialogue {
  padding: 0.45rem 0.55rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
}

.shot-card__dial-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem;
  font-size: 0.7rem;
  color: var(--color-text-secondary);
  margin-bottom: 0.2rem;
}

.shot-card__dialogue p {
  font-size: 0.78rem;
  font-weight: 600;
  line-height: 1.45;
  color: var(--color-text-primary);
}

.shot-card__assets {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-top: auto;
}

.avatar-row {
  display: flex;
  align-items: center;
  gap: 0.3rem;
}

.mini-avatar {
  width: 1.65rem;
  height: 1.65rem;
  border-radius: 999px;
  object-fit: cover;
  border: 1px solid var(--color-border-strong);
}

.mini-avatar--text {
  display: inline-grid;
  place-items: center;
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-size: 0.72rem;
  font-weight: 700;
}

.para-badge {
  font-size: 0.7rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.shot-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 0.45rem;
  border-top: 1px solid var(--color-border);
}

.shot-card__move,
.shot-card__ops {
  display: inline-flex;
  align-items: center;
  gap: 0.15rem;
}

.compact-btn {
  padding: 0.2rem 0.3rem;
  margin-left: 0;
}

@media (max-width: 1180px) {
  .workspace--split {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
