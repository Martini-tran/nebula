<script setup lang="ts">
/**
 * 故事时间线（编年）：按「故事内真实发生顺序」梳理事件、故事线与伏笔，
 * 与章节目录（叙述顺序）构成双轴，并可双向跳转写作台章节与设定库条目。
 */
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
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
  ElTag,
} from 'element-plus'
import { fetchToc, fetchWorks } from '../../api/work'
import { fetchLoreEntries } from '../../api/lore'
import {
  createTimelineEvent,
  deleteTimelineEvent,
  fetchTimelineEvents,
  reorderTimelineEvents,
  updateTimelineEvent,
} from '../../api/timeline'
import { fetchStoryboardEpisodes, formatShotCode } from '../../api/storyboard'
import StateBlock from '../../components/StateBlock.vue'
import TimelineCharts from './components/TimelineCharts.vue'
import type { ChapterListItem, EntityId, WorkListItem } from '../../types/work'
import type { LoreEntry } from '../../types/lore'
import type { StoryboardEpisode } from '../../types/storyboard'
import {
  TIMELINE_TRACK_LABEL,
  type TimelineEvent,
  type TimelineTrack,
} from '../../types/timeline'

const route = useRoute()
const router = useRouter()

const LAST_WORK_KEY = 'nebula-scribe:timeline-work'

const workId = computed(() => (typeof route.query.workId === 'string' ? route.query.workId : ''))

// ----------------------------------------------------------------- 作品与关联元数据

const works = ref<WorkListItem[]>([])
const worksLoading = ref(true)
const worksFailed = ref(false)

const chapters = ref<ChapterListItem[]>([])
const loreEntries = ref<LoreEntry[]>([])
const storyboardEpisodes = ref<StoryboardEpisode[]>([])

const chapterMap = computed(() => new Map(chapters.value.map((c) => [String(c.id), c])))
const loreMap = computed(() => new Map(loreEntries.value.map((l) => [String(l.id), l])))

const currentWork = computed(() => works.value.find((w) => String(w.id) === workId.value) ?? null)

const readLastWork = () => {
  try {
    return localStorage.getItem(LAST_WORK_KEY) ?? ''
  } catch {
    return ''
  }
}

const rememberWork = (id: string) => {
  try {
    localStorage.setItem(LAST_WORK_KEY, id)
  } catch {
    // ignore
  }
}

const ensureWork = () => {
  if (!works.value.length) return
  if (workId.value && works.value.some((w) => String(w.id) === workId.value)) {
    rememberWork(workId.value)
    return
  }
  const remembered = readLastWork()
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

// ----------------------------------------------------------------- 时间线事件

const events = ref<TimelineEvent[]>([])
const loading = ref(false)
const loadError = ref('')

const viewMode = ref<'axis' | 'charts'>('axis')
const viewModeOptions = [
  { label: '编年轴', value: 'axis' },
  { label: '图谱与统计', value: 'charts' },
]

const trackFilter = ref<'all' | TimelineTrack>('all')
const loreFilter = ref<string>('')
const keyword = ref('')

const trackFilterOptions = [
  { label: '全部', value: 'all' },
  { label: '主线', value: 'main' },
  { label: '支线', value: 'sub' },
  { label: '暗线', value: 'hidden' },
  { label: '回忆', value: 'flashback' },
]

const trackEditOptions = [
  { label: '主线', value: 'main' },
  { label: '支线', value: 'sub' },
  { label: '暗线', value: 'hidden' },
  { label: '回忆', value: 'flashback' },
]

const TRACK_TAG_TYPE: Record<TimelineTrack, 'primary' | 'success' | 'warning' | 'info'> = {
  main: 'primary',
  sub: 'success',
  hidden: 'warning',
  flashback: 'info',
}

const loadWorkBundle = async () => {
  const id = workId.value
  if (!id) return
  loading.value = true
  loadError.value = ''
  try {
    const [eventList, toc, lore, episodes] = await Promise.all([
      fetchTimelineEvents(id),
      fetchToc(id).catch(() => ({ volumes: [], chapters: [] })),
      fetchLoreEntries(id).catch(() => []),
      fetchStoryboardEpisodes(id).catch(() => []),
    ])
    if (workId.value !== id) return
    events.value = eventList
    chapters.value = toc.chapters
    loreEntries.value = lore
    storyboardEpisodes.value = episodes
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '时间线加载失败'
  } finally {
    loading.value = false
  }
}

const isFiltered = computed(
  () => trackFilter.value !== 'all' || Boolean(loreFilter.value) || Boolean(keyword.value.trim()),
)

const filteredEvents = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return events.value.filter((item) => {
    if (trackFilter.value !== 'all' && item.track !== trackFilter.value) return false
    if (loreFilter.value && !item.loreIds.some((id) => String(id) === loreFilter.value)) return false
    if (!q) return true
    const chapTitle = item.chapterId ? (chapterMap.value.get(String(item.chapterId))?.title ?? '') : ''
    const loreNames = item.loreIds.map((id) => loreMap.value.get(String(id))?.name ?? '').join(' ')
    const hay = `${item.timeLabel} ${item.title} ${item.summary ?? ''} ${chapTitle} ${loreNames}`.toLowerCase()
    return hay.includes(q)
  })
})

watch(
  workId,
  () => {
    ensureWork()
    trackFilter.value = 'all'
    loreFilter.value = ''
    keyword.value = ''
    void loadWorkBundle()
  },
  { immediate: true },
)

void loadWorks()

// ----------------------------------------------------------------- 排序 / 删除

const busy = ref(false)

const moveEvent = async (index: number, delta: -1 | 1) => {
  if (busy.value || isFiltered.value) return
  const targetIndex = index + delta
  if (targetIndex < 0 || targetIndex >= events.value.length) return
  const next = [...events.value]
  const [moved] = next.splice(index, 1)
  next.splice(targetIndex, 0, moved!)
  events.value = next
  busy.value = true
  try {
    events.value = await reorderTimelineEvents(
      workId.value,
      next.map((item) => item.id),
    )
  } catch {
    ElMessage.error('调整顺序失败')
    await loadWorkBundle()
  } finally {
    busy.value = false
  }
}

const removeEvent = async (item: TimelineEvent) => {
  if (busy.value) return
  busy.value = true
  try {
    await deleteTimelineEvent(workId.value, item.id)
    events.value = events.value.filter((e) => String(e.id) !== String(item.id))
    ElMessage.success('已删除事件')
  } catch {
    ElMessage.error('删除失败')
  } finally {
    busy.value = false
  }
}

// ----------------------------------------------------------------- 新建 / 编辑弹窗

const dialogOpen = ref(false)
const saving = ref(false)
const editingId = ref<EntityId | null>(null)

const form = reactive<{
  timeLabel: string
  title: string
  summary: string
  track: TimelineTrack
  chapterId: string
  loreIds: string[]
}>({
  timeLabel: '',
  title: '',
  summary: '',
  track: 'main',
  chapterId: '',
  loreIds: [],
})

const openCreate = () => {
  editingId.value = null
  form.timeLabel = ''
  form.title = ''
  form.summary = ''
  form.track = trackFilter.value === 'all' ? 'main' : trackFilter.value
  form.chapterId = ''
  form.loreIds = loreFilter.value ? [loreFilter.value] : []
  dialogOpen.value = true
}

const openEdit = (item: TimelineEvent) => {
  editingId.value = item.id
  form.timeLabel = item.timeLabel
  form.title = item.title
  form.summary = item.summary ?? ''
  form.track = item.track
  form.chapterId = item.chapterId ? String(item.chapterId) : ''
  form.loreIds = item.loreIds.map(String)
  dialogOpen.value = true
}

const submitDialog = async () => {
  if (!form.timeLabel.trim()) {
    ElMessage.warning('请填写故事内时间（例如：永历三年·秋）')
    return
  }
  if (!form.title.trim()) {
    ElMessage.warning('请填写事件标题')
    return
  }
  saving.value = true
  try {
    const payload = {
      timeLabel: form.timeLabel.trim(),
      title: form.title.trim(),
      summary: form.summary.trim() || undefined,
      track: form.track,
      chapterId: form.chapterId || null,
      loreIds: form.loreIds,
    }
    if (editingId.value !== null) {
      const updated = await updateTimelineEvent(workId.value, editingId.value, payload)
      events.value = events.value.map((e) => (String(e.id) === String(updated.id) ? updated : e))
      ElMessage.success('事件已更新')
    } else {
      const created = await createTimelineEvent(workId.value, payload)
      events.value.push(created)
      ElMessage.success('已添加到时间线')
    }
    dialogOpen.value = false
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

const openChapter = (chapterId: EntityId) => {
  router.push({ name: 'editor', params: { workId: workId.value, chapterId: String(chapterId) } })
}

const openLore = (entryId: EntityId) => {
  router.push({ name: 'lore', query: { workId: workId.value, entry: String(entryId) } })
}

/** 查找某个时间线事件已排入的分镜集与镜号 */
const storyboardRefsOf = (eventId: EntityId) => {
  const refs: Array<{ episodeId: string; title: string; shotId?: string; codes: string[] }> = []
  storyboardEpisodes.value.forEach((ep) => {
    const matchedCodes: string[] = []
    let firstShotId: string | undefined
    ep.shots.forEach((s, idx) => {
      if (s.timelineEventId && String(s.timelineEventId) === String(eventId)) {
        matchedCodes.push(formatShotCode(idx))
        if (!firstShotId) firstShotId = s.id
      }
    })
    const epLinked = ep.timelineEventIds.some((id) => String(id) === String(eventId))
    if (matchedCodes.length > 0 || epLinked) {
      refs.push({
        episodeId: ep.id,
        title: ep.title,
        shotId: firstShotId,
        codes: matchedCodes,
      })
    }
  })
  return refs
}

const openStoryboardRef = (episodeId: string, shotId?: string) => {
  router.push({
    name: 'storyboard',
    query: {
      workId: workId.value,
      episodeId,
      ...(shotId ? { shotId } : {}),
    },
  })
}
</script>

<template>
  <div class="page timeline-page">
    <header class="head">
      <div>
        <h1 class="page-title">时间线</h1>
        <p class="page-subtitle">按故事内真实发生顺序梳理事件、伏笔与人物轨迹，与章节叙述顺序互补。</p>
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

        <ElButton type="primary" :disabled="!currentWork" @click="openCreate">
          <Icon icon="lucide:plus" class="btn-icon" />
          新建事件
        </ElButton>
      </div>
    </header>

    <StateBlock v-if="worksLoading" state="loading" />
    <StateBlock
      v-else-if="worksFailed"
      state="error"
      description="加载作品列表失败，请稍后重试。"
      action-label="重试"
      @action="loadWorks"
    />
    <StateBlock
      v-else-if="works.length === 0"
      state="empty"
      title="还没有作品"
      description="先创建一部作品，再为它梳理故事编年。"
      action-label="前往我的作品"
      @action="router.push('/works')"
    />

    <template v-else>
      <div class="toolbar">
        <div class="toolbar__left">
          <ElSegmented v-model="viewMode" :options="viewModeOptions" />
          <ElSegmented v-if="viewMode === 'axis'" v-model="trackFilter" :options="trackFilterOptions" />
        </div>

        <div v-if="viewMode === 'axis'" class="toolbar__right">
          <ElSelect
            v-model="loreFilter"
            class="lore-filter"
            clearable
            filterable
            placeholder="按设定筛选"
            aria-label="按设定筛选"
          >
            <ElOption
              v-for="entry in loreEntries"
              :key="entry.id"
              :label="entry.name"
              :value="String(entry.id)"
            />
          </ElSelect>

          <ElInput
            v-model="keyword"
            class="search-input"
            clearable
            placeholder="搜时间、事件、伏笔…"
            aria-label="搜索时间线"
          >
            <template #prefix>
              <Icon icon="lucide:search" class="picker-icon" />
            </template>
          </ElInput>
        </div>
      </div>

      <StateBlock v-if="loading" state="loading" />
      <StateBlock
        v-else-if="loadError"
        state="error"
        :description="loadError"
        action-label="重试"
        @action="loadWorkBundle"
      />
      <StateBlock
        v-else-if="filteredEvents.length === 0"
        state="empty"
        :title="events.length === 0 ? '还没有时间线事件' : '没有匹配的事件'"
        :description="
          events.length === 0
            ? '从故事最早发生的那一件事开始记起，后续写正文随时对照。'
            : '换个筛选条件或关键词试试。'
        "
        :action-label="events.length === 0 ? '新建第一个事件' : undefined"
        @action="openCreate"
      />

      <TimelineCharts
        v-else-if="viewMode === 'charts'"
        :events="events"
        :lore-entries="loreEntries"
        @select-event="openEdit"
      />

      <ol v-else class="axis">
        <li
          v-for="(item, index) in filteredEvents"
          :key="String(item.id)"
          class="node"
        >
          <div class="node__time">
            <span class="node__time-label">{{ item.timeLabel }}</span>
            <span :class="['node__dot', `node__dot--${item.track}`]" aria-hidden="true" />
          </div>

          <article class="node__card surface">
            <header class="node__head">
              <div class="node__title-wrap">
                <h2 class="node__title">{{ item.title }}</h2>
                <ElTag :type="TRACK_TAG_TYPE[item.track]" size="small" effect="plain">
                  {{ TIMELINE_TRACK_LABEL[item.track] }}
                </ElTag>
              </div>

              <div class="node__ops">
                <button
                  v-if="!isFiltered"
                  class="icon-btn icon-btn--sm"
                  type="button"
                  title="上移"
                  aria-label="上移"
                  :disabled="busy || index === 0"
                  @click="moveEvent(index, -1)"
                >
                  <Icon icon="lucide:arrow-up" />
                </button>
                <button
                  v-if="!isFiltered"
                  class="icon-btn icon-btn--sm"
                  type="button"
                  title="下移"
                  aria-label="下移"
                  :disabled="busy || index === filteredEvents.length - 1"
                  @click="moveEvent(index, 1)"
                >
                  <Icon icon="lucide:arrow-down" />
                </button>
                <button
                  class="icon-btn icon-btn--sm"
                  type="button"
                  title="编辑"
                  aria-label="编辑"
                  @click="openEdit(item)"
                >
                  <Icon icon="lucide:pencil" />
                </button>
                <ElPopconfirm
                  title="确定删除这条时间线事件吗？"
                  confirm-button-text="删除"
                  cancel-button-text="取消"
                  confirm-button-type="danger"
                  @confirm="removeEvent(item)"
                >
                  <template #reference>
                    <button
                      class="icon-btn icon-btn--sm icon-btn--danger"
                      type="button"
                      title="删除"
                      aria-label="删除"
                    >
                      <Icon icon="lucide:trash-2" />
                    </button>
                  </template>
                </ElPopconfirm>
              </div>
            </header>

            <p v-if="item.summary" class="node__summary">{{ item.summary }}</p>

            <footer
              v-if="item.chapterId || item.loreIds.length || storyboardRefsOf(item.id).length"
              class="node__links"
            >
              <button
                v-if="item.chapterId && chapterMap.get(String(item.chapterId))"
                type="button"
                class="node__link node__link--chapter"
                @click="openChapter(item.chapterId)"
              >
                <Icon icon="lucide:file-text" />
                {{ chapterMap.get(String(item.chapterId))?.title }}
              </button>

              <button
                v-for="sb in storyboardRefsOf(item.id)"
                :key="sb.episodeId"
                type="button"
                class="node__link node__link--storyboard"
                @click="openStoryboardRef(sb.episodeId, sb.shotId)"
              >
                <Icon icon="lucide:film" />
                {{ sb.title }}{{ sb.codes.length ? `（${sb.codes.slice(0, 3).join('、')}${sb.codes.length > 3 ? '…' : ''}）` : '' }}
              </button>

              <template v-for="lid in item.loreIds" :key="String(lid)">
                <button
                  v-if="loreMap.get(String(lid))"
                  type="button"
                  class="node__link"
                  @click="openLore(lid)"
                >
                  <Icon icon="lucide:tag" />
                  {{ loreMap.get(String(lid))?.name }}
                </button>
              </template>
            </footer>
          </article>
        </li>
      </ol>
    </template>

    <ElDialog
      v-model="dialogOpen"
      :title="editingId === null ? '新建时间线事件' : '编辑时间线事件'"
      width="520px"
      destroy-on-close
    >
      <ElForm label-position="top" @submit.prevent="submitDialog">
        <ElFormItem label="故事内时间" required>
          <ElInput
            v-model="form.timeLabel"
            maxlength="60"
            placeholder="自由填写纪年，如：三年前 · 霜降夜 / 案发前 48 小时"
          />
        </ElFormItem>

        <ElFormItem label="所属故事线">
          <ElSegmented v-model="form.track" :options="trackEditOptions" block />
        </ElFormItem>

        <ElFormItem label="事件标题" required>
          <ElInput
            v-model="form.title"
            maxlength="80"
            placeholder="一句话概括发生了什么"
          />
        </ElFormItem>

        <ElFormItem label="事件经过与伏笔备忘">
          <ElInput
            v-model="form.summary"
            type="textarea"
            :rows="3"
            maxlength="600"
            placeholder="记录关键因果、人物动机或留给后文的伏笔（可选）"
          />
        </ElFormItem>

        <div class="dialog-grid">
          <ElFormItem label="关联章节">
            <ElSelect
              v-model="form.chapterId"
              clearable
              filterable
              placeholder="可选：绑定到某章"
              style="width: 100%"
            >
              <ElOption
                v-for="chap in chapters"
                :key="String(chap.id)"
                :label="chap.title"
                :value="String(chap.id)"
              />
            </ElSelect>
          </ElFormItem>

          <ElFormItem label="涉及设定">
            <ElSelect
              v-model="form.loreIds"
              multiple
              collapse-tags
              collapse-tags-tooltip
              filterable
              placeholder="可选：关联人物/地点/道具"
              style="width: 100%"
            >
              <ElOption
                v-for="entry in loreEntries"
                :key="String(entry.id)"
                :label="entry.name"
                :value="String(entry.id)"
              />
            </ElSelect>
          </ElFormItem>
        </div>
      </ElForm>

      <template #footer>
        <ElButton @click="dialogOpen = false">取消</ElButton>
        <ElButton type="primary" :loading="saving" @click="submitDialog">
          {{ editingId === null ? '添加事件' : '保存修改' }}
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
  margin-bottom: 1.5rem;
}

.head__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.65rem;
}

.work-picker {
  width: 13.5rem;
}

.picker-icon {
  width: 0.92rem;
  height: 0.92rem;
  color: var(--color-text-secondary);
}

.btn-icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.3rem;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 1.75rem;
}

.toolbar__left,
.toolbar__right {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.6rem;
}

.lore-filter {
  width: 10.5rem;
}

.search-input {
  width: 14rem;
}

/* ── 竖向故事编年轴 ── */
.axis {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 1.15rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.axis::before {
  content: '';
  position: absolute;
  top: 0.9rem;
  bottom: 0.9rem;
  left: 11.4rem;
  width: 1px;
  background: var(--color-border-strong);
}

.node {
  display: grid;
  grid-template-columns: 11.4rem minmax(0, 1fr);
  align-items: start;
  gap: 1.5rem;
}

.node__time {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  padding-top: 0.95rem;
  padding-right: 1.35rem;
  text-align: right;
}

.node__time-label {
  font-size: 0.82rem;
  font-weight: 600;
  line-height: 1.45;
  color: var(--color-text-secondary);
}

.node__dot {
  position: absolute;
  top: 1.25rem;
  right: -0.34rem;
  width: 0.68rem;
  height: 0.68rem;
  border: 2px solid var(--color-bg-canvas);
  border-radius: 999px;
  background: var(--color-brand);
  box-shadow: 0 0 0 1px var(--color-border-strong);
}

.node__dot--main {
  background: var(--color-brand);
}

.node__dot--sub {
  background: var(--color-accent);
}

.node__dot--hidden {
  background: var(--color-warning);
}

.node__dot--flashback {
  background: var(--color-text-secondary);
}

.node__card {
  padding: 1.05rem 1.25rem;
  transition:
    border-color 0.18s var(--ease-soft),
    box-shadow 0.18s var(--ease-soft);
}

.node__card:hover {
  border-color: var(--color-border-strong);
  box-shadow: var(--shadow-md);
}

.node__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.75rem;
}

.node__title-wrap {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
  min-width: 0;
}

.node__title {
  font-family: var(--font-serif);
  font-size: 1.08rem;
  font-weight: 700;
  line-height: 1.4;
  color: var(--color-text-primary);
}

.node__ops {
  display: inline-flex;
  align-items: center;
  gap: 0.15rem;
  flex-shrink: 0;
  opacity: 0.55;
  transition: opacity 0.16s var(--ease-soft);
}

.node__card:hover .node__ops,
.node__ops:focus-within {
  opacity: 1;
}

.node__summary {
  margin-top: 0.55rem;
  font-size: 0.9rem;
  line-height: 1.72;
  color: var(--color-text-secondary);
}

.node__links {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
  margin-top: 0.85rem;
  padding-top: 0.75rem;
  border-top: 1px dashed var(--color-border);
}

.node__link {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  padding: 0.2rem 0.55rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  color: var(--color-text-secondary);
  font-size: 0.76rem;
  font-weight: 500;
  cursor: pointer;
  transition:
    border-color 0.15s var(--ease-soft),
    color 0.15s var(--ease-soft),
    background-color 0.15s var(--ease-soft);
}

.node__link svg {
  width: 0.8rem;
  height: 0.8rem;
}

.node__link:hover {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.node__link--chapter {
  border-color: color-mix(in srgb, var(--color-brand) 28%, var(--color-border));
  color: var(--color-brand);
  background: var(--color-brand-soft);
}

.node__link--storyboard {
  border-color: color-mix(in srgb, var(--color-accent) 32%, var(--color-border));
  color: var(--color-accent-text);
  background: var(--color-accent-soft);
}

.dialog-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.75rem;
}

@media (max-width: 780px) {
  .axis::before {
    left: 0.35rem;
  }

  .node {
    grid-template-columns: minmax(0, 1fr);
    gap: 0.45rem;
    padding-left: 1.35rem;
  }

  .node__time {
    justify-content: flex-start;
    padding: 0;
    text-align: left;
  }

  .node__dot {
    top: 0.3rem;
    right: auto;
    left: -1.33rem;
  }

  .node__ops {
    opacity: 1;
  }

  .dialog-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
