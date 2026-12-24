<script setup lang="ts">
/**
 * 写作台右侧三合一创作参考栏：
 * - 本章：自动识别正文出场人物、提及地点/道具/规则，以及关联到当前章的时间线节点
 * - 设定：全书设定库检索、按类型过滤、展开详情、一键插入正文、侧栏快速新建
 * - 时间线：全书故事编年对照、高亮当前章节点、点击跳转章节、侧栏快速新建并关联当前章
 */
import { computed, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElCheckbox,
  ElInput,
  ElMessage,
  ElOption,
  ElSegmented,
  ElSelect,
  ElTag,
} from 'element-plus'
import { createLoreEntry, fetchLoreEntries, fetchLoreEntry } from '../../../api/lore'
import { createTimelineEvent, fetchTimelineEvents } from '../../../api/timeline'
import { ApiError } from '../../../utils/request'
import type { ChapterListItem, EntityId } from '../../../types/work'
import { LORE_KIND_ICON, LORE_KIND_LABEL, type LoreEntry, type LoreKind } from '../../../types/lore'
import {
  TIMELINE_TRACK_LABEL,
  type TimelineEvent,
  type TimelineTrack,
} from '../../../types/timeline'

const props = defineProps<{
  workId: EntityId
  chapterId: EntityId | null
  content: string
  chapters: ChapterListItem[]
}>()

const emit = defineEmits<{
  close: []
  insert: [text: string]
  selectChapter: [chapterId: EntityId]
}>()

type PanelTab = 'chapter' | 'lore' | 'timeline'
const activeTab = ref<PanelTab>('chapter')

const tabOptions = [
  { label: '本章', value: 'chapter' },
  { label: '设定', value: 'lore' },
  { label: '时间线', value: 'timeline' },
]

// ----------------------------------------------------------------- 数据加载

const loreEntries = ref<LoreEntry[]>([])
const loreLoading = ref(false)
const loreError = ref('')

const timelineEvents = ref<TimelineEvent[]>([])
const timelineLoading = ref(false)
const timelineError = ref('')

const chapterMap = computed(() => new Map(props.chapters.map((c) => [String(c.id), c])))

const loadLore = async () => {
  loreLoading.value = true
  loreError.value = ''
  try {
    loreEntries.value = await fetchLoreEntries(props.workId)
  } catch (err) {
    loreError.value = err instanceof Error ? err.message : '设定库加载失败'
  } finally {
    loreLoading.value = false
  }
}

const loadTimeline = async () => {
  timelineLoading.value = true
  timelineError.value = ''
  try {
    timelineEvents.value = await fetchTimelineEvents(props.workId)
  } catch (err) {
    timelineError.value = err instanceof Error ? err.message : '时间线加载失败'
  } finally {
    timelineLoading.value = false
  }
}

const reloadAll = () => {
  void loadLore()
  void loadTimeline()
}

const expandedLoreId = ref<string | null>(null)
const detailMap = reactive<Record<string, LoreEntry>>({})
const detailLoadingId = ref<string | null>(null)

watch(
  () => props.workId,
  () => {
    expandedLoreId.value = null
    reloadAll()
  },
  { immediate: true },
)

// ----------------------------------------------------------------- 正文识别（本章出场人物 / 提及设定 / 关联时间线）

const isMentioned = (entry: LoreEntry, text: string): boolean => {
  if (!text) return false
  if (entry.name && text.includes(entry.name)) return true
  return (entry.aliases ?? []).some((alias) => alias.length >= 2 && text.includes(alias))
}

const mentionedEntries = computed(() => {
  const text = props.content
  if (!text) return []
  return loreEntries.value.filter((entry) => isMentioned(entry, text))
})

const mentionedIds = computed(() => new Set(mentionedEntries.value.map((e) => String(e.id))))

/** 本章出场人物 */
const chapterCharacters = computed(() =>
  mentionedEntries.value.filter((entry) => entry.kind === 'character'),
)

/** 本章提及的非人物设定（地点、势力、道具、规则） */
const chapterOtherLore = computed(() =>
  mentionedEntries.value.filter((entry) => entry.kind !== 'character'),
)

/** 置顶常驻设定（未在本章正文出现，但作者标记为常驻参考） */
const pinnedUnmentioned = computed(() =>
  loreEntries.value.filter((entry) => entry.pinned && !mentionedIds.value.has(String(entry.id))),
)

/** 关联到当前章节的时间线事件 */
const chapterEvents = computed(() => {
  if (!props.chapterId) return []
  const cid = String(props.chapterId)
  return timelineEvents.value.filter((e) => e.chapterId !== null && String(e.chapterId) === cid)
})

// ----------------------------------------------------------------- 设定详情懒加载

const toggleLoreExpand = async (entry: LoreEntry) => {
  const key = String(entry.id)
  if (expandedLoreId.value === key) {
    expandedLoreId.value = null
    return
  }
  expandedLoreId.value = key
  if (detailMap[key]) return
  detailLoadingId.value = key
  try {
    detailMap[key] = await fetchLoreEntry(props.workId, entry.id)
  } catch {
    detailMap[key] = entry
  } finally {
    if (detailLoadingId.value === key) detailLoadingId.value = null
  }
}

// ----------------------------------------------------------------- 设定库 Tab 筛选与快速新建

const KIND_TABS: Array<{ value: 'all' | LoreKind; label: string }> = [
  { value: 'all', label: '全部' },
  { value: 'character', label: '人物' },
  { value: 'location', label: '地点' },
  { value: 'faction', label: '势力' },
  { value: 'item', label: '道具' },
  { value: 'rule', label: '规则' },
]

const activeKind = ref<'all' | LoreKind>('all')
const loreKeyword = ref('')
const onlyMentioned = ref(false)

const filteredLore = computed(() => {
  const q = loreKeyword.value.trim().toLowerCase()
  return loreEntries.value
    .filter((entry) => {
      if (activeKind.value !== 'all' && entry.kind !== activeKind.value) return false
      if (onlyMentioned.value && !mentionedIds.value.has(String(entry.id))) return false
      if (!q) return true
      const hay = [
        entry.name,
        entry.summary ?? '',
        ...(entry.aliases ?? []),
        ...(entry.tags ?? []),
      ]
        .join(' ')
        .toLowerCase()
      return hay.includes(q)
    })
    .sort((a, b) => {
      const ma = Number(mentionedIds.value.has(String(a.id)))
      const mb = Number(mentionedIds.value.has(String(b.id)))
      if (ma !== mb) return mb - ma
      return Number(Boolean(b.pinned)) - Number(Boolean(a.pinned))
    })
})

const loreCreateOpen = ref(false)
const loreCreating = ref(false)
const loreForm = reactive<{ kind: LoreKind; name: string; summary: string; detail: string }>({
  kind: 'character',
  name: '',
  summary: '',
  detail: '',
})

const submitLoreCreate = async () => {
  const name = loreForm.name.trim()
  if (!name) {
    ElMessage.warning('请填写设定名称')
    return
  }
  loreCreating.value = true
  try {
    const created = await createLoreEntry(props.workId, {
      kind: loreForm.kind,
      name,
      summary: loreForm.summary.trim() || undefined,
      detail: loreForm.detail.trim() || undefined,
    })
    loreEntries.value.unshift(created)
    detailMap[String(created.id)] = created
    expandedLoreId.value = String(created.id)
    loreForm.name = ''
    loreForm.summary = ''
    loreForm.detail = ''
    loreCreateOpen.value = false
    ElMessage.success(`已添加设定「${created.name}」`)
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '新建设定失败')
  } finally {
    loreCreating.value = false
  }
}

// ----------------------------------------------------------------- 时间线 Tab 筛选与快速新建

const TRACK_TAG_TYPE: Record<TimelineTrack, 'primary' | 'success' | 'warning' | 'info'> = {
  main: 'primary',
  sub: 'success',
  hidden: 'warning',
  flashback: 'info',
}

const trackFilter = ref<'all' | TimelineTrack>('all')

const filteredTimeline = computed(() => {
  if (trackFilter.value === 'all') return timelineEvents.value
  return timelineEvents.value.filter((item) => item.track === trackFilter.value)
})

const timelineCreateOpen = ref(false)
const timelineCreating = ref(false)
const timelineForm = reactive<{
  timeLabel: string
  title: string
  summary: string
  track: TimelineTrack
  bindCurrentChapter: boolean
}>({
  timeLabel: '',
  title: '',
  summary: '',
  track: 'main',
  bindCurrentChapter: true,
})

const openTimelineCreate = () => {
  activeTab.value = 'timeline'
  timelineCreateOpen.value = true
}

const submitTimelineCreate = async () => {
  if (!timelineForm.timeLabel.trim() || !timelineForm.title.trim()) {
    ElMessage.warning('请填写故事时间与事件标题')
    return
  }
  timelineCreating.value = true
  try {
    const created = await createTimelineEvent(props.workId, {
      timeLabel: timelineForm.timeLabel.trim(),
      title: timelineForm.title.trim(),
      summary: timelineForm.summary.trim() || undefined,
      track: timelineForm.track,
      chapterId: timelineForm.bindCurrentChapter ? props.chapterId : null,
      loreIds: chapterCharacters.value.map((c) => c.id),
    })
    timelineEvents.value.push(created)
    timelineForm.timeLabel = ''
    timelineForm.title = ''
    timelineForm.summary = ''
    timelineCreateOpen.value = false
    ElMessage.success('已添加到故事时间线')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '添加失败')
  } finally {
    timelineCreating.value = false
  }
}

const isCurrentChapterEvent = (event: TimelineEvent) =>
  Boolean(props.chapterId && event.chapterId && String(event.chapterId) === String(props.chapterId))
</script>

<template>
  <aside class="side-panel" aria-label="创作参考栏">
    <header class="side-panel__head">
      <ElSegmented v-model="activeTab" :options="tabOptions" size="small" class="side-panel__tabs" />
      <div class="side-panel__actions">
        <button class="icon-btn icon-btn--sm" type="button" title="刷新参考数据" @click="reloadAll">
          <Icon icon="lucide:refresh-cw" :class="{ spin: loreLoading || timelineLoading }" />
        </button>
        <button class="icon-btn icon-btn--sm" type="button" title="收起侧栏" @click="emit('close')">
          <Icon icon="lucide:panel-right-close" />
        </button>
      </div>
    </header>

    <!-- ======================== Tab 1：本章概览 ======================== -->
    <div v-if="activeTab === 'chapter'" class="side-panel__body">
      <!-- 本章出场人物 -->
      <section class="group">
        <div class="group__head">
          <span class="group__title">
            <Icon icon="lucide:users" />
            本章出场人物
          </span>
          <span class="group__count">{{ chapterCharacters.length }}</span>
        </div>

        <p v-if="chapterCharacters.length === 0" class="group__empty">
          正文中暂未识别到设定库里的人物名，写到角色名字时会自动出现在这里。
        </p>
        <ul v-else class="mini-list">
          <li
            v-for="entry in chapterCharacters"
            :key="entry.id"
            :class="['lore-card lore-card--hit', { 'lore-card--open': expandedLoreId === String(entry.id) }]"
          >
            <div class="lore-card__head" @click="toggleLoreExpand(entry)">
              <span class="lore-card__avatar">{{ entry.name.slice(0, 1) }}</span>
              <div class="lore-card__meta">
                <strong class="lore-card__name">{{ entry.name }}</strong>
                <p v-if="entry.summary" class="lore-card__summary">{{ entry.summary }}</p>
              </div>
              <button
                class="lore-card__insert"
                type="button"
                :title="`插入「${entry.name}」`"
                @click.stop="emit('insert', entry.name)"
              >
                <Icon icon="lucide:corner-down-left" />
              </button>
            </div>
            <div v-if="expandedLoreId === String(entry.id)" class="lore-card__detail">
              <div v-if="(entry.aliases ?? []).length" class="lore-card__kv">
                别名：{{ entry.aliases?.join('、') }}
              </div>
              <p v-if="detailLoadingId === String(entry.id)" class="lore-card__loading">加载详情中…</p>
              <p v-else-if="detailMap[String(entry.id)]?.detail" class="lore-card__text">
                {{ detailMap[String(entry.id)]?.detail }}
              </p>
              <p v-else class="lore-card__text lore-card__text--empty">暂无详细设定</p>
            </div>
          </li>
        </ul>
      </section>

      <!-- 本章提及的地点 / 势力 / 道具 / 规则 -->
      <section class="group">
        <div class="group__head">
          <span class="group__title">
            <Icon icon="lucide:compass" />
            本章提及设定
          </span>
          <span class="group__count">{{ chapterOtherLore.length }}</span>
        </div>

        <p v-if="chapterOtherLore.length === 0" class="group__empty">
          正文中出现设定库里的地点、势力、道具或规则时，会自动聚合在此。
        </p>
        <ul v-else class="mini-list">
          <li
            v-for="entry in chapterOtherLore"
            :key="entry.id"
            :class="['lore-card', { 'lore-card--open': expandedLoreId === String(entry.id) }]"
          >
            <div class="lore-card__head" @click="toggleLoreExpand(entry)">
              <span class="lore-card__icon" :title="LORE_KIND_LABEL[entry.kind]">
                <Icon :icon="LORE_KIND_ICON[entry.kind]" />
              </span>
              <div class="lore-card__meta">
                <div class="lore-card__name-row">
                  <strong class="lore-card__name">{{ entry.name }}</strong>
                  <span class="lore-tag">{{ LORE_KIND_LABEL[entry.kind] }}</span>
                </div>
                <p v-if="entry.summary" class="lore-card__summary">{{ entry.summary }}</p>
              </div>
              <button
                class="lore-card__insert"
                type="button"
                :title="`插入「${entry.name}」`"
                @click.stop="emit('insert', entry.name)"
              >
                <Icon icon="lucide:corner-down-left" />
              </button>
            </div>
            <div v-if="expandedLoreId === String(entry.id)" class="lore-card__detail">
              <p v-if="detailLoadingId === String(entry.id)" class="lore-card__loading">加载详情中…</p>
              <p v-else-if="detailMap[String(entry.id)]?.detail" class="lore-card__text">
                {{ detailMap[String(entry.id)]?.detail }}
              </p>
              <p v-else class="lore-card__text lore-card__text--empty">暂无详细设定</p>
            </div>
          </li>
        </ul>
      </section>

      <!-- 本章关联的时间线节点 -->
      <section class="group">
        <div class="group__head">
          <span class="group__title">
            <Icon icon="lucide:clock-3" />
            本章时间线
          </span>
          <button class="group__action" type="button" @click="openTimelineCreate">+ 记一条</button>
        </div>

        <p v-if="chapterEvents.length === 0" class="group__empty">
          当前章节还没有关联时间线事件。
        </p>
        <ul v-else class="mini-list">
          <li v-for="ev in chapterEvents" :key="String(ev.id)" class="tl-mini tl-mini--current">
            <div class="tl-mini__top">
              <span class="tl-mini__time">{{ ev.timeLabel }}</span>
              <ElTag :type="TRACK_TAG_TYPE[ev.track]" size="small" effect="plain">
                {{ TIMELINE_TRACK_LABEL[ev.track] }}
              </ElTag>
            </div>
            <strong class="tl-mini__title">{{ ev.title }}</strong>
            <p v-if="ev.summary" class="tl-mini__summary">{{ ev.summary }}</p>
          </li>
        </ul>
      </section>

      <!-- 常驻置顶参考（可选） -->
      <section v-if="pinnedUnmentioned.length" class="group">
        <div class="group__head">
          <span class="group__title">
            <Icon icon="lucide:pin" />
            常驻置顶设定
          </span>
          <span class="group__count">{{ pinnedUnmentioned.length }}</span>
        </div>
        <div class="pinned-chips">
          <button
            v-for="entry in pinnedUnmentioned"
            :key="entry.id"
            type="button"
            class="pinned-chip"
            :title="entry.summary || entry.name"
            @click="
              activeTab = 'lore';
              toggleLoreExpand(entry)
            "
          >
            <Icon :icon="LORE_KIND_ICON[entry.kind]" />
            {{ entry.name }}
          </button>
        </div>
      </section>
    </div>

    <!-- ======================== Tab 2：全书设定库 ======================== -->
    <template v-else-if="activeTab === 'lore'">
      <div class="side-panel__tools">
        <div class="tools-row">
          <ElInput
            v-model="loreKeyword"
            size="small"
            clearable
            placeholder="搜名字、别名、标签…"
            aria-label="搜索设定"
          >
            <template #prefix>
              <Icon icon="lucide:search" class="prefix-icon" />
            </template>
          </ElInput>
          <ElButton
            size="small"
            :type="loreCreateOpen ? 'default' : 'primary'"
            @click="loreCreateOpen = !loreCreateOpen"
          >
            <Icon :icon="loreCreateOpen ? 'lucide:x' : 'lucide:plus'" class="btn-icon-only" />
          </ElButton>
        </div>

        <form v-if="loreCreateOpen" class="quick-form" @submit.prevent="submitLoreCreate">
          <div class="quick-form__row">
            <ElSelect v-model="loreForm.kind" size="small" class="quick-form__select" aria-label="设定类型">
              <ElOption v-for="(label, kind) in LORE_KIND_LABEL" :key="kind" :label="label" :value="kind" />
            </ElSelect>
            <ElInput v-model="loreForm.name" size="small" maxlength="60" placeholder="名称（如：沈砚）" />
          </div>
          <ElInput v-model="loreForm.summary" size="small" maxlength="160" placeholder="一句话概述（可选）" />
          <ElInput v-model="loreForm.detail" type="textarea" :rows="2" size="small" placeholder="详细设定（可选）" />
          <div class="quick-form__foot">
            <ElButton size="small" @click="loreCreateOpen = false">取消</ElButton>
            <ElButton size="small" type="primary" native-type="submit" :loading="loreCreating">保存</ElButton>
          </div>
        </form>

        <div class="kind-tabs" role="tablist" aria-label="设定分类">
          <button
            v-for="tab in KIND_TABS"
            :key="tab.value"
            type="button"
            role="tab"
            :aria-selected="activeKind === tab.value"
            :class="['kind-tab', { 'kind-tab--active': activeKind === tab.value }]"
            @click="activeKind = tab.value"
          >
            {{ tab.label }}
          </button>
        </div>

        <div class="mentioned-row">
          <ElCheckbox v-model="onlyMentioned" size="small">只看本章提及</ElCheckbox>
          <em v-if="mentionedIds.size > 0" class="mentioned-badge">{{ mentionedIds.size }}</em>
        </div>
      </div>

      <div class="side-panel__body">
        <p v-if="loreLoading && loreEntries.length === 0" class="group__empty">正在加载设定库…</p>
        <p v-else-if="loreError" class="group__empty">{{ loreError }}</p>
        <p v-else-if="filteredLore.length === 0" class="group__empty">没有匹配的设定条目。</p>

        <ul v-else class="mini-list">
          <li
            v-for="entry in filteredLore"
            :key="entry.id"
            :class="[
              'lore-card',
              {
                'lore-card--open': expandedLoreId === String(entry.id),
                'lore-card--hit': mentionedIds.has(String(entry.id)),
              },
            ]"
          >
            <div class="lore-card__head" @click="toggleLoreExpand(entry)">
              <span class="lore-card__icon" :title="LORE_KIND_LABEL[entry.kind]">
                <Icon :icon="LORE_KIND_ICON[entry.kind]" />
              </span>
              <div class="lore-card__meta">
                <div class="lore-card__name-row">
                  <strong class="lore-card__name">{{ entry.name }}</strong>
                  <span v-if="mentionedIds.has(String(entry.id))" class="lore-tag lore-tag--hit">本章</span>
                  <span v-else-if="entry.pinned" class="lore-tag">置顶</span>
                </div>
                <p v-if="entry.summary" class="lore-card__summary">{{ entry.summary }}</p>
              </div>
              <button
                class="lore-card__insert"
                type="button"
                :title="`插入「${entry.name}」`"
                @click.stop="emit('insert', entry.name)"
              >
                <Icon icon="lucide:corner-down-left" />
              </button>
            </div>

            <div v-if="expandedLoreId === String(entry.id)" class="lore-card__detail">
              <div v-if="(entry.aliases ?? []).length" class="lore-card__kv">
                别名：{{ entry.aliases?.join('、') }}
              </div>
              <p v-if="detailLoadingId === String(entry.id)" class="lore-card__loading">加载详情中…</p>
              <p v-else-if="detailMap[String(entry.id)]?.detail" class="lore-card__text">
                {{ detailMap[String(entry.id)]?.detail }}
              </p>
              <p v-else class="lore-card__text lore-card__text--empty">暂无详细设定</p>
            </div>
          </li>
        </ul>
      </div>
    </template>

    <!-- ======================== Tab 3：全书时间线 ======================== -->
    <template v-else>
      <div class="side-panel__tools">
        <div class="tools-row">
          <ElSelect v-model="trackFilter" size="small" style="flex: 1" aria-label="按故事线筛选">
            <ElOption label="全部故事线" value="all" />
            <ElOption v-for="(label, track) in TIMELINE_TRACK_LABEL" :key="track" :label="label" :value="track" />
          </ElSelect>
          <ElButton
            size="small"
            :type="timelineCreateOpen ? 'default' : 'primary'"
            @click="timelineCreateOpen = !timelineCreateOpen"
          >
            <Icon :icon="timelineCreateOpen ? 'lucide:x' : 'lucide:plus'" class="btn-icon-only" />
          </ElButton>
        </div>

        <form v-if="timelineCreateOpen" class="quick-form" @submit.prevent="submitTimelineCreate">
          <div class="quick-form__row">
            <ElSelect v-model="timelineForm.track" size="small" class="quick-form__select" aria-label="故事线">
              <ElOption v-for="(label, track) in TIMELINE_TRACK_LABEL" :key="track" :label="label" :value="track" />
            </ElSelect>
            <ElInput v-model="timelineForm.timeLabel" size="small" maxlength="60" placeholder="故事时间（如：次夜子时）" />
          </div>
          <ElInput v-model="timelineForm.title" size="small" maxlength="80" placeholder="事件标题" />
          <ElInput v-model="timelineForm.summary" type="textarea" :rows="2" size="small" placeholder="伏笔或经过（可选）" />
          <div class="quick-form__foot quick-form__foot--between">
            <ElCheckbox v-if="chapterId" v-model="timelineForm.bindCurrentChapter" size="small">
              关联到本章
            </ElCheckbox>
            <span v-else />
            <div class="quick-form__btns">
              <ElButton size="small" @click="timelineCreateOpen = false">取消</ElButton>
              <ElButton size="small" type="primary" native-type="submit" :loading="timelineCreating">添加</ElButton>
            </div>
          </div>
        </form>
      </div>

      <div class="side-panel__body">
        <p v-if="timelineLoading && timelineEvents.length === 0" class="group__empty">正在加载时间线…</p>
        <p v-else-if="timelineError" class="group__empty">{{ timelineError }}</p>
        <p v-else-if="filteredTimeline.length === 0" class="group__empty">
          还没有时间线事件，点右上角 + 随手记一条。
        </p>

        <ol v-else class="tl-axis">
          <li
            v-for="ev in filteredTimeline"
            :key="String(ev.id)"
            :class="['tl-mini', { 'tl-mini--current': isCurrentChapterEvent(ev) }]"
          >
            <span :class="['tl-mini__dot', `tl-mini__dot--${ev.track}`]" aria-hidden="true" />
            <div class="tl-mini__top">
              <span class="tl-mini__time">{{ ev.timeLabel }}</span>
              <ElTag :type="TRACK_TAG_TYPE[ev.track]" size="small" effect="plain">
                {{ TIMELINE_TRACK_LABEL[ev.track] }}
              </ElTag>
            </div>
            <strong class="tl-mini__title">{{ ev.title }}</strong>
            <p v-if="ev.summary" class="tl-mini__summary">{{ ev.summary }}</p>
            <button
              v-if="ev.chapterId && chapterMap.get(String(ev.chapterId))"
              type="button"
              class="tl-mini__chap"
              @click="emit('selectChapter', ev.chapterId)"
            >
              <Icon icon="lucide:file-text" />
              {{ isCurrentChapterEvent(ev) ? '当前章节' : chapterMap.get(String(ev.chapterId))?.title }}
            </button>
          </li>
        </ol>
      </div>
    </template>
  </aside>
</template>

<style scoped lang="scss">
.side-panel {
  display: flex;
  flex-direction: column;
  width: 20rem;
  height: 100%;
  background: var(--color-bg-soft);
  border-left: 1px solid var(--color-border);
}

.side-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.45rem;
  padding: 0.55rem 0.7rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
}

.side-panel__tabs {
  flex: 1;
}

.side-panel__actions {
  display: inline-flex;
  align-items: center;
  gap: 0.15rem;
  flex-shrink: 0;
}

.side-panel__tools {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding: 0.65rem 0.75rem;
  border-bottom: 1px solid var(--color-border);
}

.tools-row {
  display: flex;
  align-items: center;
  gap: 0.4rem;
}

.prefix-icon {
  width: 0.85rem;
  height: 0.85rem;
  color: var(--color-text-secondary);
}

.btn-icon-only {
  width: 0.9rem;
  height: 0.9rem;
}

.side-panel__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0.75rem 0.75rem 1.75rem;
  display: flex;
  flex-direction: column;
  gap: 1.15rem;
}

.group {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.group__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-inline: 0.15rem;
}

.group__title {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.78rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.group__title svg {
  width: 0.88rem;
  height: 0.88rem;
  color: var(--color-brand);
}

.group__count {
  padding: 0.02rem 0.4rem;
  border-radius: 999px;
  background: var(--color-bg-surface);
  font-size: 0.7rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.group__action {
  border: 0;
  background: none;
  padding: 0.1rem 0.25rem;
  font-size: 0.74rem;
  font-weight: 600;
  color: var(--color-brand);
  cursor: pointer;
}

.group__action:hover {
  text-decoration: underline;
}

.group__empty {
  padding: 0.75rem 0.65rem;
  border: 1px dashed var(--color-border);
  border-radius: var(--radius-md);
  font-size: 0.78rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
  text-align: center;
}

.mini-list {
  display: flex;
  flex-direction: column;
  gap: 0.42rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

/* ── 设定卡片 ── */
.lore-card {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  transition: border-color 0.15s var(--ease-soft);
}

.lore-card--hit {
  border-color: color-mix(in srgb, var(--color-accent) 40%, var(--color-border));
}

.lore-card--open {
  border-color: color-mix(in srgb, var(--color-brand) 50%, var(--color-border));
}

.lore-card__head {
  display: flex;
  align-items: flex-start;
  gap: 0.5rem;
  padding: 0.52rem 0.6rem;
  cursor: pointer;
}

.lore-card__avatar {
  display: inline-grid;
  place-items: center;
  width: 1.65rem;
  height: 1.65rem;
  border-radius: 999px;
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-size: 0.76rem;
  font-weight: 700;
  flex-shrink: 0;
}

.lore-card__icon {
  display: inline-grid;
  place-items: center;
  width: 1.55rem;
  height: 1.55rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  flex-shrink: 0;
}

.lore-card__icon svg {
  width: 0.88rem;
  height: 0.88rem;
}

.lore-card__meta {
  flex: 1;
  min-width: 0;
}

.lore-card__name-row {
  display: flex;
  align-items: center;
  gap: 0.35rem;
}

.lore-card__name {
  font-size: 0.84rem;
  font-weight: 700;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lore-tag {
  padding: 0.02rem 0.35rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-size: 0.66rem;
  flex-shrink: 0;
}

.lore-tag--hit {
  background: var(--color-accent-soft);
  color: var(--color-accent-text);
  font-weight: 600;
}

.lore-card__summary {
  margin-top: 0.18rem;
  font-size: 0.76rem;
  line-height: 1.45;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.lore-card__insert {
  display: inline-grid;
  place-items: center;
  width: 1.45rem;
  height: 1.45rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  opacity: 0;
  cursor: pointer;
  flex-shrink: 0;
  transition: opacity 0.14s ease, background-color 0.14s ease;
}

.lore-card:hover .lore-card__insert,
.lore-card--open .lore-card__insert,
.lore-card__insert:focus-visible {
  opacity: 1;
}

.lore-card__insert:hover {
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.lore-card__insert svg {
  width: 0.82rem;
  height: 0.82rem;
}

.lore-card__detail {
  padding: 0 0.62rem 0.6rem;
  border-top: 1px dashed var(--color-border);
  font-size: 0.78rem;
  line-height: 1.6;
}

.lore-card__kv {
  margin-top: 0.4rem;
  font-size: 0.74rem;
  color: var(--color-text-secondary);
}

.lore-card__loading {
  margin-top: 0.4rem;
  font-size: 0.74rem;
  color: var(--color-text-secondary);
}

.lore-card__text {
  margin-top: 0.4rem;
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--color-text-primary);
}

.lore-card__text--empty {
  color: var(--color-text-secondary);
  font-style: italic;
}

/* ── 置顶筹码 ── */
.pinned-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.pinned-chip {
  display: inline-flex;
  align-items: center;
  gap: 0.28rem;
  padding: 0.22rem 0.5rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  color: var(--color-text-secondary);
  font-size: 0.74rem;
  cursor: pointer;
}

.pinned-chip svg {
  width: 0.78rem;
  height: 0.78rem;
}

.pinned-chip:hover {
  border-color: var(--color-brand);
  color: var(--color-brand);
}

/* ── 设定分类与筛选 ── */
.kind-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 0.2rem;
}

.kind-tab {
  padding: 0.18rem 0.48rem;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 0.74rem;
  cursor: pointer;
}

.kind-tab:hover {
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
}

.kind-tab--active {
  border-color: color-mix(in srgb, var(--color-brand) 30%, var(--color-border));
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-weight: 600;
}

.mentioned-row {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
}

.mentioned-badge {
  padding: 0.02rem 0.38rem;
  border-radius: 999px;
  background: var(--color-accent-soft);
  color: var(--color-accent-text);
  font-style: normal;
  font-size: 0.7rem;
  font-weight: 700;
}

/* ── 快速新建表单 ── */
.quick-form {
  display: flex;
  flex-direction: column;
  gap: 0.42rem;
  padding: 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
}

.quick-form__row {
  display: flex;
  gap: 0.35rem;
}

.quick-form__select {
  width: 5.2rem;
  flex-shrink: 0;
}

.quick-form__foot {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 0.35rem;
}

.quick-form__foot--between {
  justify-content: space-between;
}

.quick-form__btns {
  display: inline-flex;
  gap: 0.35rem;
}

/* ── 紧凑时间轴 ── */
.tl-axis {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
  margin: 0;
  padding: 0 0 0 0.85rem;
  list-style: none;
}

.tl-axis::before {
  content: '';
  position: absolute;
  top: 0.7rem;
  bottom: 0.7rem;
  left: 0.25rem;
  width: 1px;
  background: var(--color-border-strong);
}

.tl-mini {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 0.28rem;
  padding: 0.58rem 0.68rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
}

.tl-mini--current {
  border-color: color-mix(in srgb, var(--color-brand) 48%, var(--color-border));
  box-shadow: inset 2px 0 0 var(--color-brand);
}

.tl-mini__dot {
  position: absolute;
  top: 0.82rem;
  left: -0.87rem;
  width: 0.5rem;
  height: 0.5rem;
  border: 1.5px solid var(--color-bg-soft);
  border-radius: 999px;
  background: var(--color-brand);
}

.tl-mini__dot--sub {
  background: var(--color-accent);
}

.tl-mini__dot--hidden {
  background: var(--color-warning);
}

.tl-mini__dot--flashback {
  background: var(--color-text-secondary);
}

.tl-mini__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
}

.tl-mini__time {
  font-size: 0.72rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.tl-mini__title {
  font-size: 0.84rem;
  font-weight: 700;
  color: var(--color-text-primary);
  line-height: 1.4;
}

.tl-mini__summary {
  font-size: 0.75rem;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

.tl-mini__chap {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  margin-top: 0.15rem;
  padding: 0.12rem 0.42rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  color: var(--color-brand);
  font-size: 0.7rem;
  cursor: pointer;
}

.tl-mini__chap svg {
  width: 0.72rem;
  height: 0.72rem;
}

.tl-mini__chap:hover {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
}
</style>
