<script setup lang="ts">
/**
 * 剧集与多平台发行管理独立页（/episodes）：
 * - 与「分镜台」共享同一套剧集数据源，提供全季排期、制片阶段看板与多平台发布矩阵
 * - 支持红果短剧 / 抖音短剧 / 微信视频号 / 快手星芒 / B站 / 出海平台的独立排期、标题、审核与数据复盘
 */
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDropdown,
  ElDropdownItem,
  ElDropdownMenu,
  ElInput,
  ElMessage,
  ElMessageBox,
  ElOption,
  ElProgress,
  ElSegmented,
  ElSelect,
  ElTable,
  ElTableColumn,
  ElTag,
  ElTooltip,
} from 'element-plus'
import { fetchToc, fetchWorks } from '../../api/work'
import { fetchTimelineEvents } from '../../api/timeline'
import {
  createStoryboardEpisode,
  deleteStoryboardEpisode,
  fetchStoryboardEpisodes,
  updateStoryboardEpisode,
} from '../../api/storyboard'
import {
  createDefaultEpisodeMeta,
  fetchEpisodeMetaList,
  fetchWorkDistributionConfig,
  getReleaseOfPlatform,
  saveEpisodeDistributionMeta,
  saveWorkDistributionConfig,
} from '../../api/episode'
import StateBlock from '../../components/StateBlock.vue'
import EpisodeFormDialog from '../storyboard/components/EpisodeFormDialog.vue'
import DistributionConfigDialog from './components/DistributionConfigDialog.vue'
import PlatformReleaseDrawer from './components/PlatformReleaseDrawer.vue'
import BatchPlanEpisodesDialog from './components/BatchPlanEpisodesDialog.vue'
import DistributionAnalytics from './components/DistributionAnalytics.vue'
import CoverStudioDialog from './components/CoverStudioDialog.vue'
import EpisodeVideoPlayerDialog from './components/EpisodeVideoPlayerDialog.vue'
import type { ChapterListItem, WorkListItem } from '../../types/work'
import type { TimelineEvent } from '../../types/timeline'
import type { EpisodeSaveRequest, StoryboardEpisode } from '../../types/storyboard'
import {
  EPISODE_ACCESS_LABEL,
  EPISODE_STAGE_LABEL,
  EPISODE_STAGE_ORDER,
  PLATFORM_SPECS,
  RELEASE_STATUS_LABEL,
  type EpisodeAccessType,
  type EpisodeDistributionMeta,
  type EpisodeStage,
  type PlatformReleaseStatus,
  type PublishPlatform,
  type WorkDistributionConfig,
} from '../../types/episode'

const route = useRoute()
const router = useRouter()

const LAST_WORK_KEY = 'nebula-scribe:episodes-work'
const workId = computed(() => (typeof route.query.workId === 'string' ? route.query.workId : ''))

// ----------------------------------------------------------------- 作品选择

const works = ref<WorkListItem[]>([])
const worksLoading = ref(true)
const worksFailed = ref(false)

const currentWork = computed(() => works.value.find((w) => String(w.id) === workId.value) ?? null)

const ensureWork = () => {
  if (!works.value.length) return
  if (workId.value && works.value.some((w) => String(w.id) === workId.value)) {
    try {
      localStorage.setItem(LAST_WORK_KEY, workId.value)
    } catch {
      // ignore
    }
    return
  }
  let remembered = ''
  try {
    remembered = localStorage.getItem(LAST_WORK_KEY) ?? ''
  } catch {
    // ignore
  }
  const fallback = works.value.find((w) => String(w.id) === remembered) ?? works.value[0]!
  router.replace({ query: { workId: String(fallback.id) } })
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
  router.replace({ query: { workId: nextId } })
}

// ----------------------------------------------------------------- 剧集与发行数据

const episodes = ref<StoryboardEpisode[]>([])
const metaList = ref<EpisodeDistributionMeta[]>([])
const config = ref<WorkDistributionConfig | null>(null)
const chapters = ref<ChapterListItem[]>([])
const timelineEvents = ref<TimelineEvent[]>([])

const loading = ref(false)
const loadFailed = ref(false)

const viewMode = ref<'matrix' | 'kanban' | 'analytics'>('matrix')
const viewOptions = [
  { label: '发布矩阵', value: 'matrix' },
  { label: '制片看板', value: 'kanban' },
  { label: '数据复盘', value: 'analytics' },
]

const stageFilter = ref<'all' | EpisodeStage>('all')
const keyword = ref('')

const stageOptions = EPISODE_STAGE_ORDER.map((s) => ({ label: EPISODE_STAGE_LABEL[s], value: s }))
const chapterMap = computed(() => new Map(chapters.value.map((c) => [String(c.id), c])))

const enabledPlatforms = computed<PublishPlatform[]>(
  () => config.value?.enabledPlatforms ?? ['hongguo', 'douyin'],
)

const metaMap = computed(() => {
  const map = new Map<string, EpisodeDistributionMeta>()
  metaList.value.forEach((m) => map.set(m.episodeId, m))
  return map
})

const metaOf = (ep: StoryboardEpisode): EpisodeDistributionMeta => {
  const found = metaMap.value.get(ep.id)
  if (found) return found
  return createDefaultEpisodeMeta(workId.value, ep.id, ep.episodeNo, config.value)
}

interface CombinedEpisodeRow {
  episode: StoryboardEpisode
  meta: EpisodeDistributionMeta
  shotCount: number
  approvedCount: number
  videoCount: number
  durationSec: number
}

const combinedRows = computed<CombinedEpisodeRow[]>(() =>
  episodes.value.map((ep) => ({
    episode: ep,
    meta: metaOf(ep),
    shotCount: ep.shots.length,
    approvedCount: ep.shots.filter((s) => s.status === 'approved' || s.status === 'video_ready').length,
    videoCount: ep.shots.filter((s) => (s.takes ?? []).some((t) => Boolean(t.videoUrl))).length,
    durationSec: ep.shots.reduce((sum, s) => sum + s.durationSec, 0),
  })),
)

const filteredRows = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return combinedRows.value.filter((row) => {
    if (stageFilter.value !== 'all' && row.meta.stage !== stageFilter.value) return false
    if (!q) return true
    const hay = [
      row.episode.title,
      row.meta.producerNote ?? '',
      row.episode.hook ?? '',
      ...row.episode.chapterIds.map((cid) => chapterMap.value.get(String(cid))?.title ?? ''),
    ]
      .join(' ')
      .toLowerCase()
    return hay.includes(q)
  })
})

/** 全季核心统计 */
const plannedTotal = computed(() => Math.max(episodes.value.length, config.value?.plannedTotalEpisodes ?? 24))
const seasonPercent = computed(() =>
  plannedTotal.value ? Math.min(100, Math.round((episodes.value.length / plannedTotal.value) * 100)) : 0,
)
const publishedEpisodeCount = computed(
  () => combinedRows.value.filter((r) => r.meta.stage === 'published').length,
)
const rejectedCount = computed(() => {
  let count = 0
  combinedRows.value.forEach((r) => {
    enabledPlatforms.value.forEach((pid) => {
      if (getReleaseOfPlatform(r.meta, pid).status === 'rejected') count += 1
    })
  })
  return count
})
const totalViews = computed(() => {
  let sum = 0
  combinedRows.value.forEach((r) => {
    r.meta.releases.forEach((rel) => {
      if (typeof rel.views === 'number') sum += rel.views
    })
  })
  return sum
})

const formatViews = (n: number) => {
  if (n >= 10000) return `${(n / 10000).toFixed(1)}万`
  return String(n)
}

const loadBundle = async () => {
  const id = workId.value
  if (!id) return
  loading.value = true
  loadFailed.value = false
  try {
    const [eps, metas, cfg, toc, tls] = await Promise.all([
      fetchStoryboardEpisodes(id),
      fetchEpisodeMetaList(id),
      fetchWorkDistributionConfig(id),
      fetchToc(id).catch(() => ({ volumes: [], chapters: [] })),
      fetchTimelineEvents(id).catch(() => []),
    ])
    if (workId.value !== id) return
    episodes.value = eps
    metaList.value = metas
    config.value = cfg
    chapters.value = toc.chapters
    timelineEvents.value = tls
  } catch {
    if (workId.value === id) loadFailed.value = true
  } finally {
    if (workId.value === id) loading.value = false
  }
}

watch(
  workId,
  () => {
    ensureWork()
    void loadBundle()
  },
  { immediate: true },
)

void loadWorks()

// ----------------------------------------------------------------- 发行总配置

const configOpen = ref(false)
const configSaving = ref(false)

const submitConfig = async (payload: Omit<WorkDistributionConfig, 'workId' | 'updateTime'>) => {
  configSaving.value = true
  try {
    config.value = await saveWorkDistributionConfig(workId.value, payload)
    configOpen.value = false
    ElMessage.success('已保存发行与平台配置')
  } catch {
    ElMessage.error('保存发行配置失败')
  } finally {
    configSaving.value = false
  }
}

// ----------------------------------------------------------------- 剧集骨架新建 / 编辑 / 批量生成 / 删除

const epDialogOpen = ref(false)
const epSaving = ref(false)
const editingEpisode = ref<StoryboardEpisode | null>(null)

const nextEpisodeNo = computed(
  () => episodes.value.reduce((max, ep) => Math.max(max, ep.episodeNo), 0) + 1,
)

const openCreateEpisode = () => {
  editingEpisode.value = null
  epDialogOpen.value = true
}

const openEditEpisode = (ep: StoryboardEpisode) => {
  editingEpisode.value = ep
  epDialogOpen.value = true
}

const submitEpisodeForm = async (payload: EpisodeSaveRequest) => {
  epSaving.value = true
  try {
    if (editingEpisode.value) {
      const updated = await updateStoryboardEpisode(workId.value, editingEpisode.value.id, payload)
      episodes.value = episodes.value
        .map((e) => (e.id === updated.id ? updated : e))
        .sort((a, b) => a.episodeNo - b.episodeNo)
      ElMessage.success(`已更新「${updated.title}」`)
    } else {
      const created = await createStoryboardEpisode(workId.value, payload)
      episodes.value = [...episodes.value, created].sort((a, b) => a.episodeNo - b.episodeNo)
      const defMeta = createDefaultEpisodeMeta(workId.value, created.id, created.episodeNo, config.value)
      const savedMeta = await saveEpisodeDistributionMeta(workId.value, created.id, {
        stage: defMeta.stage,
        accessType: defMeta.accessType,
        plannedReleaseDate: defMeta.plannedReleaseDate,
        producerNote: defMeta.producerNote,
        releases: defMeta.releases,
      })
      metaList.value.push(savedMeta)
      ElMessage.success(`已新建「${created.title}」并同步至分镜台`)
    }
    epDialogOpen.value = false
  } catch {
    ElMessage.error('保存剧集失败')
  } finally {
    epSaving.value = false
  }
}

const batchOpen = ref(false)
const batchSaving = ref(false)

const submitBatchPlan = async (payload: { chapters: ChapterListItem[]; targetDurationSec: number }) => {
  batchSaving.value = true
  try {
    let epNo = nextEpisodeNo.value
    for (const ch of payload.chapters) {
      const cleanTitle = ch.title.replace(/^第[一二三四五六七八九十百千万\d]+章\s*/, '')
      const created = await createStoryboardEpisode(workId.value, {
        episodeNo: epNo,
        title: `第 ${epNo} 集 · ${cleanTitle || ch.title}`,
        chapterIds: [ch.id],
        timelineEventIds: [],
        aspectRatio: '9:16',
        targetDurationSec: payload.targetDurationSec,
        hook: ch.synopsis ?? undefined,
      })
      episodes.value.push(created)
      const defMeta = createDefaultEpisodeMeta(workId.value, created.id, epNo, config.value)
      const savedMeta = await saveEpisodeDistributionMeta(workId.value, created.id, {
        stage: defMeta.stage,
        accessType: defMeta.accessType,
        plannedReleaseDate: null,
        producerNote: ch.synopsis ?? null,
        releases: defMeta.releases,
      })
      metaList.value.push(savedMeta)
      epNo += 1
    }
    episodes.value.sort((a, b) => a.episodeNo - b.episodeNo)
    batchOpen.value = false
    ElMessage.success(`已按章节批量生成 ${payload.chapters.length} 集排期`)
  } catch {
    ElMessage.error('批量生成剧集失败')
  } finally {
    batchSaving.value = false
  }
}

const removeEpisode = async (ep: StoryboardEpisode) => {
  try {
    await deleteStoryboardEpisode(workId.value, ep.id)
    episodes.value = episodes.value.filter((e) => e.id !== ep.id)
    metaList.value = metaList.value.filter((m) => m.episodeId !== ep.id)
    ElMessage.success(`已删除「${ep.title}」`)
  } catch {
    ElMessage.error('删除剧集失败')
  }
}

const confirmRemoveEpisode = async (ep: StoryboardEpisode) => {
  try {
    await ElMessageBox.confirm(`确定删除「${ep.title}」及其全部分镜？`, '删除剧集', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning',
      confirmButtonClass: 'el-button--danger',
    })
    await removeEpisode(ep)
  } catch {
    // 取消删除
  }
}

// ----------------------------------------------------------------- 快捷阶段流转 & 多平台发布抽屉

const upsertMetaInState = (saved: EpisodeDistributionMeta) => {
  const idx = metaList.value.findIndex((m) => m.episodeId === saved.episodeId)
  if (idx === -1) metaList.value.push(saved)
  else metaList.value.splice(idx, 1, saved)
}

const onQuickStageChange = async (row: CombinedEpisodeRow, nextStage: EpisodeStage) => {
  if (row.meta.stage === nextStage) return
  try {
    const saved = await saveEpisodeDistributionMeta(workId.value, row.episode.id, {
      stage: nextStage,
      accessType: row.meta.accessType,
      plannedReleaseDate: row.meta.plannedReleaseDate,
      coverUrl: row.meta.coverUrl ?? null,
      coverTitle: row.meta.coverTitle ?? null,
      producerNote: row.meta.producerNote,
      releases: row.meta.releases,
    })
    upsertMetaInState(saved)
    ElMessage.success(`「${row.episode.title}」已移至「${EPISODE_STAGE_LABEL[nextStage]}」`)
  } catch {
    ElMessage.error('更新阶段失败')
  }
}

const advanceStage = (row: CombinedEpisodeRow) => {
  const idx = EPISODE_STAGE_ORDER.indexOf(row.meta.stage)
  if (idx >= 0 && idx < EPISODE_STAGE_ORDER.length - 1) {
    void onQuickStageChange(row, EPISODE_STAGE_ORDER[idx + 1]!)
  }
}

const releaseDrawerOpen = ref(false)
const releaseSaving = ref(false)
const activeReleaseEpisode = ref<StoryboardEpisode | null>(null)
const activeReleasePlatform = ref<PublishPlatform | null>(null)

const activeReleaseMeta = computed(() =>
  activeReleaseEpisode.value ? metaOf(activeReleaseEpisode.value) : null,
)

const openReleaseDrawer = (ep: StoryboardEpisode, platform?: PublishPlatform) => {
  activeReleaseEpisode.value = ep
  activeReleasePlatform.value = platform ?? null
  releaseDrawerOpen.value = true
}

const submitReleaseMeta = async (
  payload: Omit<EpisodeDistributionMeta, 'workId' | 'episodeId' | 'updateTime'>,
) => {
  if (!activeReleaseEpisode.value) return
  releaseSaving.value = true
  try {
    const saved = await saveEpisodeDistributionMeta(
      workId.value,
      activeReleaseEpisode.value.id,
      payload,
    )
    upsertMetaInState(saved)
    releaseDrawerOpen.value = false
    ElMessage.success(`已保存「${activeReleaseEpisode.value.title}」多平台发行状态`)
  } catch {
    ElMessage.error('保存发行状态失败')
  } finally {
    releaseSaving.value = false
  }
}

const openInStoryboard = (episodeId: string) => {
  router.push({ name: 'storyboard', query: { workId: workId.value, episodeId } })
}

// ----------------------------------------------------------------- 剧集竖版封面与安全区

const coverDialogOpen = ref(false)
const coverSaving = ref(false)
const activeCoverEpisode = ref<StoryboardEpisode | null>(null)

const activeCoverMeta = computed(() =>
  activeCoverEpisode.value ? metaOf(activeCoverEpisode.value) : null,
)

const openCoverStudio = (ep: StoryboardEpisode) => {
  activeCoverEpisode.value = ep
  coverDialogOpen.value = true
}

const submitCover = async (payload: { coverUrl: string | null; coverTitle: string }) => {
  if (!activeCoverEpisode.value) return
  const meta = metaOf(activeCoverEpisode.value)
  coverSaving.value = true
  try {
    const saved = await saveEpisodeDistributionMeta(workId.value, activeCoverEpisode.value.id, {
      stage: meta.stage,
      accessType: meta.accessType,
      plannedReleaseDate: meta.plannedReleaseDate,
      coverUrl: payload.coverUrl,
      coverTitle: payload.coverTitle || null,
      producerNote: meta.producerNote,
      releases: meta.releases,
    })
    upsertMetaInState(saved)
    coverDialogOpen.value = false
    ElMessage.success(`已保存「${activeCoverEpisode.value.title}」封面`)
  } catch {
    ElMessage.error('保存封面失败')
  } finally {
    coverSaving.value = false
  }
}

const ACCESS_TAG_TYPE: Record<EpisodeAccessType, 'success' | 'warning' | 'danger'> = {
  free: 'success',
  ad_unlock: 'warning',
  paid: 'danger',
}

const RELEASE_TAG_TYPE: Record<PlatformReleaseStatus, 'info' | 'warning' | 'primary' | 'success' | 'danger'> = {
  unscheduled: 'info',
  reviewing: 'warning',
  scheduled: 'primary',
  published: 'success',
  rejected: 'danger',
}

const rowsByStage = (stage: EpisodeStage) =>
  filteredRows.value.filter((row) => row.meta.stage === stage)

// ----------------------------------------------------------------- 整集视频播放与成片管理

const playerOpen = ref(false)
const activePlayerEpisode = ref<StoryboardEpisode | null>(null)

const openEpisodePlayer = (ep: StoryboardEpisode) => {
  activePlayerEpisode.value = ep
  playerOpen.value = true
}

const onPlayerEpisodeUpdated = (updated: StoryboardEpisode) => {
  episodes.value = episodes.value.map((item) => (item.id === updated.id ? updated : item))
  activePlayerEpisode.value = updated
}

const openInCanvas = (episodeId: string) => {
  playerOpen.value = false
  router.push({ path: '/canvas', query: { workId: workId.value, episodeId } })
}
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1 class="page-title">剧集发行</h1>
        <p class="page-subtitle">
          统一管理全季剧集排期、制片状态与多平台上线（红果 / 抖音 / 视频号 / 快手 / B站 / 出海）。
        </p>
      </div>
      <div v-if="works.length" class="head__actions">
        <ElSelect
          :model-value="workId"
          class="work-picker"
          filterable
          placeholder="选择作品"
          aria-label="当前作品"
          @update:model-value="(val) => onPickWork(String(val))"
        >
          <template #prefix>
            <Icon icon="lucide:book-open" class="picker-icon" />
          </template>
          <ElOption v-for="item in works" :key="item.id" :label="item.title" :value="String(item.id)" />
        </ElSelect>

        <ElButton @click="configOpen = true">
          <Icon icon="lucide:settings-2" class="btn-icon" />
          发行平台配置
        </ElButton>
        <ElButton :disabled="chapters.length === 0" @click="batchOpen = true">
          <Icon icon="lucide:list-plus" class="btn-icon" />
          按章节批量排期
        </ElButton>
        <ElButton type="primary" :disabled="!currentWork" @click="openCreateEpisode">
          <Icon icon="lucide:plus" class="btn-icon" />
          新建剧集
        </ElButton>
      </div>
    </header>

    <StateBlock v-if="worksLoading" state="loading" />
    <StateBlock
      v-else-if="worksFailed"
      state="error"
      description="加载作品列表失败。"
      action-label="重试"
      @action="loadWorks"
    />
    <StateBlock
      v-else-if="works.length === 0"
      state="empty"
      title="还没有作品"
      description="先创建一部作品并规划章节，再回来管理短剧剧集与多平台发行。"
      action-label="前往我的作品"
      @action="router.push('/works')"
    />

    <template v-else>
      <!-- 顶部：全季进度 + 平台概览 + 备案与付费规则 -->
      <section class="overview surface" aria-label="全季制片与发行总览">
        <div class="overview__top">
          <div class="kpi-group">
            <div class="kpi">
              <span class="kpi__label">全季建集进度</span>
              <strong class="kpi__val">{{ episodes.length }} / {{ plannedTotal }} 集</strong>
            </div>
            <div class="kpi-progress">
              <ElProgress :percentage="seasonPercent" :stroke-width="7" :show-text="false" />
            </div>
            <div class="kpi">
              <span class="kpi__label">已上线</span>
              <strong class="kpi__val">{{ publishedEpisodeCount }} 集</strong>
            </div>
            <div class="kpi">
              <span class="kpi__label">累计回填播放</span>
              <strong class="kpi__val">{{ formatViews(totalViews) }}</strong>
            </div>
            <ElTag v-if="rejectedCount > 0" size="small" type="danger" effect="plain">
              {{ rejectedCount }} 项平台审核驳回待修改
            </ElTag>
          </div>

          <div class="platform-pills">
            <ElTooltip
              v-for="pid in enabledPlatforms"
              :key="pid"
              :content="`${PLATFORM_SPECS[pid].name}：${PLATFORM_SPECS[pid].monetizationHint}`"
              placement="top"
            >
              <ElTag size="small" type="info" effect="plain" class="plat-pill" @click="configOpen = true">
                <span class="plat-pill__inner">
                  <Icon :icon="PLATFORM_SPECS[pid].icon" class="plat-pill__ic" />
                  <span>{{ PLATFORM_SPECS[pid].shortName }}</span>
                </span>
              </ElTag>
            </ElTooltip>
          </div>
        </div>

        <div v-if="config" class="overview__meta">
          <span>
            <strong>付费卡点策略：</strong>前 {{ config.freeEpisodeLimit }} 集免费引流
          </span>
          <span v-if="config.filingNumber">
            <strong>备案号：</strong>{{ config.filingNumber }}
          </span>
          <span v-if="config.promoTagline">
            <strong>核心卖点：</strong>{{ config.promoTagline }}
          </span>
        </div>
      </section>

      <!-- 工具条 -->
      <div class="toolbar">
        <div class="toolbar__left">
          <ElSegmented v-model="viewMode" :options="viewOptions" />
          <ElSelect v-model="stageFilter" size="small" style="width: 8.5rem">
            <ElOption label="全部阶段" value="all" />
            <ElOption v-for="o in stageOptions" :key="o.value" :label="o.label" :value="o.value" />
          </ElSelect>
        </div>

        <ElInput
          v-model="keyword"
          class="search-input"
          size="small"
          clearable
          placeholder="搜剧集标题、章节、制片备注…"
        >
          <template #prefix>
            <Icon icon="lucide:search" class="picker-icon" />
          </template>
        </ElInput>
      </div>

      <StateBlock v-if="loading" state="loading" />
      <StateBlock
        v-else-if="loadFailed"
        state="error"
        description="加载剧集发行数据失败。"
        action-label="重试"
        @action="loadBundle"
      />
      <StateBlock
        v-else-if="episodes.length === 0"
        state="empty"
        title="还没有剧集排期"
        description="你可以手动新建第 1 集，或直接按原著章节一键批量生成整季剧集排期。"
        action-label="按章节批量排期"
        @action="batchOpen = true"
      />

      <!-- 视图 1：单集 × 多平台发布矩阵表 -->
      <div v-else-if="viewMode === 'matrix'" class="matrix-wrap surface">
        <ElTable :data="filteredRows" row-key="episode.id" style="width: 100%">
          <ElTableColumn label="剧集与原著锚点" min-width="210">
            <template #default="{ row }">
              <div class="ep-row">
                <button
                  type="button"
                  class="ep-cover-btn"
                  title="编辑竖版封面与平台安全区"
                  @click="openCoverStudio((row as CombinedEpisodeRow).episode)"
                >
                  <img
                    v-if="(row as CombinedEpisodeRow).meta.coverUrl"
                    :src="(row as CombinedEpisodeRow).meta.coverUrl!"
                    alt="封面"
                  />
                  <Icon v-else icon="lucide:image-plus" />
                </button>
                <div class="ep-cell">
                  <div class="ep-cell__top">
                    <strong>{{ (row as CombinedEpisodeRow).episode.title }}</strong>
                    <ElTag
                      size="small"
                      :type="ACCESS_TAG_TYPE[(row as CombinedEpisodeRow).meta.accessType]"
                      effect="plain"
                    >
                      {{ EPISODE_ACCESS_LABEL[(row as CombinedEpisodeRow).meta.accessType] }}
                    </ElTag>
                  </div>
                  <div class="ep-cell__sub">
                    <span v-if="(row as CombinedEpisodeRow).episode.chapterIds.length">
                      {{
                        (row as CombinedEpisodeRow).episode.chapterIds
                          .map((cid) => chapterMap.get(String(cid))?.title ?? `章节#${cid}`)
                          .join('、')
                      }}
                    </span>
                    <span v-else>未绑定章节</span>
                    <span v-if="(row as CombinedEpisodeRow).meta.plannedReleaseDate">
                      · 计划 {{ (row as CombinedEpisodeRow).meta.plannedReleaseDate }}
                    </span>
                  </div>
                </div>
              </div>
            </template>
          </ElTableColumn>

          <ElTableColumn label="制片阶段" width="112">
            <template #default="{ row }">
              <ElSelect
                :model-value="(row as CombinedEpisodeRow).meta.stage"
                size="small"
                style="width: 100%"
                @update:model-value="(val) => onQuickStageChange(row as CombinedEpisodeRow, val as EpisodeStage)"
              >
                <ElOption v-for="o in stageOptions" :key="o.value" :label="o.label" :value="o.value" />
              </ElSelect>
            </template>
          </ElTableColumn>

          <ElTableColumn label="分镜与成片" width="128">
            <template #default="{ row }">
              <div class="shot-cell">
                <strong>{{ (row as CombinedEpisodeRow).shotCount }} 镜 · {{ (row as CombinedEpisodeRow).durationSec }}s</strong>
                <small>
                  视频 {{ (row as CombinedEpisodeRow).videoCount }}/{{ (row as CombinedEpisodeRow).shotCount }}
                </small>
                <ElTag
                  v-if="(row as CombinedEpisodeRow).episode.finalVideoUrl"
                  size="small"
                  type="success"
                  effect="plain"
                  style="width: fit-content; margin-top: 2px"
                >
                  已传整片
                </ElTag>
              </div>
            </template>
          </ElTableColumn>

          <!-- 动态生成每个已启用平台的发布状态列 -->
          <ElTableColumn
            v-for="pid in enabledPlatforms"
            :key="pid"
            :label="PLATFORM_SPECS[pid].shortName"
            min-width="94"
          >
            <template #default="{ row }">
              <button
                type="button"
                class="release-cell"
                @click="openReleaseDrawer((row as CombinedEpisodeRow).episode, pid)"
              >
                <ElTag
                  size="small"
                  :type="RELEASE_TAG_TYPE[getReleaseOfPlatform((row as CombinedEpisodeRow).meta, pid).status]"
                  effect="plain"
                >
                  {{ RELEASE_STATUS_LABEL[getReleaseOfPlatform((row as CombinedEpisodeRow).meta, pid).status] }}
                </ElTag>
                <small
                  v-if="getReleaseOfPlatform((row as CombinedEpisodeRow).meta, pid).views"
                  class="release-cell__stat"
                >
                  {{ formatViews(getReleaseOfPlatform((row as CombinedEpisodeRow).meta, pid).views!) }}
                  <template v-if="getReleaseOfPlatform((row as CombinedEpisodeRow).meta, pid).completionRate">
                    · {{ getReleaseOfPlatform((row as CombinedEpisodeRow).meta, pid).completionRate }}%
                  </template>
                </small>
                <small
                  v-else-if="getReleaseOfPlatform((row as CombinedEpisodeRow).meta, pid).status === 'rejected'"
                  class="release-cell__warn"
                >
                  查看驳回
                </small>
                <small
                  v-else-if="getReleaseOfPlatform((row as CombinedEpisodeRow).meta, pid).publishAt"
                  class="release-cell__stat"
                >
                  {{ getReleaseOfPlatform((row as CombinedEpisodeRow).meta, pid).publishAt?.slice(5, 16) }}
                </small>
              </button>
            </template>
          </ElTableColumn>

          <ElTableColumn label="操作" width="176">
            <template #default="{ row }">
              <div class="row-ops">
                <ElButton
                  size="small"
                  type="primary"
                  link
                  @click="openEpisodePlayer((row as CombinedEpisodeRow).episode)"
                >
                  播放
                </ElButton>
                <ElButton
                  size="small"
                  link
                  @click="openInStoryboard((row as CombinedEpisodeRow).episode.id)"
                >
                  分镜
                </ElButton>
                <ElButton
                  size="small"
                  link
                  @click="openReleaseDrawer((row as CombinedEpisodeRow).episode)"
                >
                  发行
                </ElButton>
                <ElDropdown trigger="click">
                  <ElButton size="small" link>更多</ElButton>
                  <template #dropdown>
                    <ElDropdownMenu>
                      <ElDropdownItem @click="openEpisodePlayer((row as CombinedEpisodeRow).episode)">
                        整集播放 / 上传成片
                      </ElDropdownItem>
                      <ElDropdownItem @click="openCoverStudio((row as CombinedEpisodeRow).episode)">
                        竖版封面与安全区
                      </ElDropdownItem>
                      <ElDropdownItem @click="openEditEpisode((row as CombinedEpisodeRow).episode)">
                        编辑剧集骨架
                      </ElDropdownItem>
                      <ElDropdownItem
                        divided
                        @click="confirmRemoveEpisode((row as CombinedEpisodeRow).episode)"
                      >
                        删除该集
                      </ElDropdownItem>
                    </ElDropdownMenu>
                  </template>
                </ElDropdown>
              </div>
            </template>
          </ElTableColumn>
        </ElTable>
      </div>

      <!-- 视图 2：六阶段制片看板 -->
      <div v-else-if="viewMode === 'kanban'" class="kanban">
        <section v-for="stage in EPISODE_STAGE_ORDER" :key="stage" class="kanban-col surface">
          <header class="kanban-col__head">
            <strong>{{ EPISODE_STAGE_LABEL[stage] }}</strong>
            <span class="kanban-col__count">{{ rowsByStage(stage).length }}</span>
          </header>

          <div class="kanban-col__list">
            <p v-if="rowsByStage(stage).length === 0" class="kanban-col__empty">暂无剧集</p>

            <article
              v-for="row in rowsByStage(stage)"
              :key="row.episode.id"
              class="k-card"
            >
              <div class="k-card__top">
                <strong class="k-card__title">{{ row.episode.title }}</strong>
                <ElTag size="small" :type="ACCESS_TAG_TYPE[row.meta.accessType]" effect="plain">
                  {{ EPISODE_ACCESS_LABEL[row.meta.accessType] }}
                </ElTag>
              </div>

              <p class="k-card__stat">
                {{ row.shotCount }} 镜 · {{ row.durationSec }}s
                <template v-if="row.meta.plannedReleaseDate"> · {{ row.meta.plannedReleaseDate }}</template>
              </p>

              <p v-if="row.meta.producerNote" class="k-card__note">
                {{ row.meta.producerNote }}
              </p>

              <div class="k-card__plats">
                <ElTag
                  v-for="pid in enabledPlatforms"
                  :key="pid"
                  size="small"
                  :type="RELEASE_TAG_TYPE[getReleaseOfPlatform(row.meta, pid).status]"
                  effect="plain"
                  class="clickable-tag"
                  @click="openReleaseDrawer(row.episode, pid)"
                >
                  {{ PLATFORM_SPECS[pid].shortName }}·{{ RELEASE_STATUS_LABEL[getReleaseOfPlatform(row.meta, pid).status] }}
                </ElTag>
              </div>

              <footer class="k-card__foot">
                <ElButton size="small" text type="primary" @click="openEpisodePlayer(row.episode)">
                  播放整集
                </ElButton>
                <ElButton size="small" text @click="openInStoryboard(row.episode.id)">
                  分镜
                </ElButton>
                <ElButton size="small" text @click="openReleaseDrawer(row.episode)">
                  发行
                </ElButton>
                <ElButton
                  v-if="stage !== 'published'"
                  size="small"
                  text
                  @click="advanceStage(row)"
                >
                  推进 →
                </ElButton>
              </footer>
            </article>
          </div>
        </section>
      </div>

      <!-- 视图 3：全季数据复盘（ECharts） -->
      <DistributionAnalytics
        v-else
        :rows="combinedRows"
        :enabled-platforms="enabledPlatforms"
        @open-storyboard="(id) => openInStoryboard(id)"
      />
    </template>

    <!-- 发行平台总配置 -->
    <DistributionConfigDialog
      v-model:open="configOpen"
      :saving="configSaving"
      :config="config"
      @submit="submitConfig"
    />

    <!-- 单集多平台发布抽屉 -->
    <PlatformReleaseDrawer
      v-model:open="releaseDrawerOpen"
      :saving="releaseSaving"
      :episode="activeReleaseEpisode"
      :meta="activeReleaseMeta"
      :config="config"
      :initial-platform="activeReleasePlatform"
      @save="submitReleaseMeta"
      @open-storyboard="(id) => openInStoryboard(id)"
    />

    <!-- 按章节批量排期 -->
    <BatchPlanEpisodesDialog
      v-model:open="batchOpen"
      :saving="batchSaving"
      :chapters="chapters"
      :existing-episodes="episodes"
      :next-episode-no="nextEpisodeNo"
      :free-episode-limit="config?.freeEpisodeLimit ?? 10"
      @submit="submitBatchPlan"
    />

    <!-- 剧集竖版封面与安全区预览 -->
    <CoverStudioDialog
      v-model:open="coverDialogOpen"
      :saving="coverSaving"
      :episode="activeCoverEpisode"
      :meta="activeCoverMeta"
      @save="submitCover"
    />

    <!-- 整集视频播放与成片 MP4 上传 -->
    <EpisodeVideoPlayerDialog
      v-model:open="playerOpen"
      :work-id="workId"
      :episode="activePlayerEpisode"
      @updated="onPlayerEpisodeUpdated"
      @open-canvas="openInCanvas"
    />

    <!-- 新建 / 编辑剧集骨架（复用分镜台弹窗） -->
    <EpisodeFormDialog
      v-model:open="epDialogOpen"
      :saving="epSaving"
      :editing-episode="editingEpisode"
      :next-episode-no="nextEpisodeNo"
      :chapters="chapters"
      :timeline-events="timelineEvents"
      @submit="submitEpisodeForm"
    />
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

/* ── 总览条 ── */
.overview {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
  padding: 0.85rem 1.05rem;
  margin-bottom: 1rem;
}

.overview__top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem 1rem;
}

.kpi-group {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.9rem;
}

.kpi {
  display: inline-flex;
  align-items: baseline;
  gap: 0.4rem;
}

.kpi__label {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.kpi__val {
  font-size: 0.98rem;
  font-weight: 700;
  color: var(--color-text-primary);
  font-variant-numeric: tabular-nums;
}

.kpi-progress {
  width: 7rem;
}

.platform-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.plat-pill {
  cursor: pointer;
}

.plat-pill__inner {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
}

.plat-pill__ic {
  width: 0.78rem;
  height: 0.78rem;
  flex-shrink: 0;
}

.overview__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem 1.25rem;
  padding-top: 0.55rem;
  border-top: 1px dashed var(--color-border);
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.overview__meta strong {
  color: var(--color-text-primary);
}

/* ── 工具条 ── */
.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 0.95rem;
}

.toolbar__left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.55rem;
}

.search-input {
  width: 15.5rem;
}

/* ── 矩阵表格 ── */
.matrix-wrap {
  padding: 0.5rem;
  overflow: hidden;
}

.ep-row {
  display: flex;
  align-items: center;
  gap: 0.6rem;
}

.ep-cover-btn {
  width: 2.35rem;
  height: 3.3rem;
  padding: 0;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  overflow: hidden;
  flex-shrink: 0;
  display: inline-grid;
  place-items: center;
  cursor: pointer;
  transition: border-color 0.14s var(--ease-soft);
}

.ep-cover-btn:hover {
  border-color: var(--color-brand);
  color: var(--color-brand);
}

.ep-cover-btn img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.ep-cell {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
}

.ep-cell__top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.4rem;
}

.ep-cell__top strong {
  font-size: 0.86rem;
  color: var(--color-text-primary);
}

.ep-cell__sub {
  font-size: 0.74rem;
  color: var(--color-text-secondary);
}

.shot-cell {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
  font-variant-numeric: tabular-nums;
}

.shot-cell strong {
  font-size: 0.82rem;
}

.shot-cell small {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.release-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.22rem;
  padding: 0.25rem 0.35rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  cursor: pointer;
  text-align: left;
  transition: background-color 0.14s var(--ease-soft);
}

.release-cell:hover {
  background: var(--color-bg-soft);
}

.release-cell__stat {
  font-size: 0.7rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.release-cell__warn {
  font-size: 0.7rem;
  font-weight: 600;
  color: var(--color-danger);
}

.row-ops {
  display: inline-flex;
  align-items: center;
  gap: 0.2rem;
}

/* ── 六阶段制片看板 ── */
.kanban {
  display: grid;
  grid-template-columns: repeat(6, minmax(15.5rem, 1fr));
  gap: 0.8rem;
  overflow-x: auto;
  padding-bottom: 0.5rem;
}

.kanban-col {
  display: flex;
  flex-direction: column;
  min-height: 22rem;
  padding: 0.75rem;
}

.kanban-col__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 0.55rem;
  margin-bottom: 0.6rem;
  border-bottom: 1px solid var(--color-border);
  font-size: 0.84rem;
}

.kanban-col__count {
  display: inline-grid;
  place-items: center;
  min-width: 1.4rem;
  height: 1.4rem;
  padding: 0 0.35rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--color-text-secondary);
}

.kanban-col__list {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.kanban-col__empty {
  padding: 1.5rem 0.5rem;
  text-align: center;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.k-card {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  padding: 0.7rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.k-card__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.35rem;
}

.k-card__title {
  font-size: 0.84rem;
  line-height: 1.35;
}

.k-card__stat {
  font-size: 0.73rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.k-card__note {
  font-size: 0.74rem;
  line-height: 1.45;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.k-card__plats {
  display: flex;
  flex-wrap: wrap;
  gap: 0.25rem;
}

.clickable-tag {
  cursor: pointer;
}

.k-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 0.4rem;
  border-top: 1px dashed var(--color-border);
}
</style>
