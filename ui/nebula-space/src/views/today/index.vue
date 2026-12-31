<script setup lang="ts">
/**
 * 今天：12 栏建筑 Bento 个人工作台，只回答「今天我要做什么、记下了什么」。
 * - 顶栏：建筑日期块 + 当日摘要 + 完成进度条 + 快捷回顾开关
 * - 情境提示带：晚间回顾 / 周回顾提示 / 逾期未完成迁移条
 * - 12 栏非对称 Bento 主区：左 7 栏（今日任务 + 会议时间轴）、右 5 栏（随手记便签墙 + 今天收藏）
 */
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import StateBlock from '../../components/StateBlock.vue'
import TodayHeader from './components/TodayHeader.vue'
import TodayTasksCard from './components/TodayTasksCard.vue'
import TodayNotesCard from './components/TodayNotesCard.vue'
import TodayBookmarksCard from './components/TodayBookmarksCard.vue'
import MeetingTimeline from './components/MeetingTimeline.vue'
import EveningReview from './components/EveningReview.vue'
import { completeTask, updateTask } from '../../api/tasks'
import { fetchToday } from '../../api/overview'
import { fetchReport } from '../../api/reviews'
import { useAuthStore } from '../../stores/auth'
import { useTaskStore } from '../../stores/tasks'
import { useFocusStore } from '../../stores/focus'
import { useBadgeStore } from '../../stores/badges'
import { useSettingsStore } from '../../stores/settings'
import { useMyNames } from '../../composables/useMeetingSync'
import { errorText, toast } from '../../composables/useToast'
import { diffDays, relativeDay, startOfWeek, todayYmd, weekdayOf, ymdOf } from '../../utils/date'
import { parseMeetingItems } from '../../utils/meetingItems'
import type { Note } from '../../types/notes'
import type { Bookmark } from '../../types/space'
import type { Meeting } from '../../types/meetings'
import type { Task } from '../../types/tasks'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const taskStore = useTaskStore()
const focusStore = useFocusStore()
const badges = useBadgeStore()
const myNames = useMyNames()
const settings = useSettingsStore()
const on = settings.isEnabled

const today = todayYmd()
const weekStart = startOfWeek(today)

const tasks = ref<Task[]>([])
const meetings = ref<Meeting[]>([])
const notes = ref<Note[]>([])
const bookmarks = ref<Bookmark[] | null>(null)
const loading = ref(true)
const loadError = ref('')

const load = async () => {
  loadError.value = ''
  try {
    const [data] = await Promise.all([fetchToday(today, weekStart), taskStore.reloadLists()])
    tasks.value = data.tasks
    meetings.value = data.meetings
    notes.value = data.notes
    // 没有书签权限时为 null，不显示「今天收藏」
    bookmarks.value = data.bookmarks
  } catch (error) {
    loadError.value = errorText(error, '加载失败')
  } finally {
    loading.value = false
  }
  badges.refresh()
}

// ── 顶部日期与问候 ──

const nowDate = new Date()
const dayNum = String(nowDate.getDate()).padStart(2, '0')
const monthLabel = `${nowDate.getMonth() + 1} 月`
const weekLabel = `星期${'日一二三四五六'[weekdayOf(today)]}`

const greeting = computed(() => {
  const h = new Date().getHours()
  return h < 5 ? '夜深了' : h < 11 ? '上午好' : h < 13 ? '中午好' : h < 18 ? '下午好' : '晚上好'
})

// ── 数据切片 ──

/** 今天的任务：日期是今天的全部 + 过期未完成 */
const todayTasks = computed(() => tasks.value.filter((t) => t.dueDate === today || (!t.done && t.dueDate && t.dueDate < today)))
const overdue = computed(() => tasks.value.filter((t) => !t.done && t.dueDate && t.dueDate < today))
const doneToday = computed(() => tasks.value.filter((t) => t.done && ((t.doneTime && ymdOf(t.doneTime) === today) || t.dueDate === today)))
const openToday = computed(() =>
  todayTasks.value
    .filter((t) => !t.done)
    .sort((a, b) => {
      const late = Number(Boolean(b.dueDate! < today)) - Number(Boolean(a.dueDate! < today))
      return late || String(a.dueTime ?? '99').localeCompare(String(b.dueTime ?? '99')) || b.priority - a.priority
    }),
)
const taskTotal = computed(() => openToday.value.length + doneToday.value.length)

const nowHm = () => `${String(new Date().getHours()).padStart(2, '0')}:${String(new Date().getMinutes()).padStart(2, '0')}`
const nextMeeting = computed(() => meetings.value.find((m) => m.status !== 'done' && m.startTime >= nowHm()))
const notesToday = computed(() => notes.value.filter((n) => ymdOf(n.createTime) === today))

// ── 昨天没做完的 ──

const moveAllToToday = async () => {
  try {
    await Promise.all(overdue.value.map((t) => updateTask(t.id, { dueDate: today })))
    toast.ok(`${overdue.value.length} 项已移到今天`)
    load()
  } catch (error) {
    toast.error(errorText(error, '操作失败'))
  }
}

// ── 任务交互 ──

const toggle = async (task: Task) => {
  const done = !task.done
  const index = tasks.value.findIndex((t) => t.id === task.id)
  if (index >= 0) tasks.value[index] = { ...task, done, doneTime: done ? `${today} ${nowHm()}:00` : null }
  try {
    const result = await completeTask(task.id, done)
    if (done) {
      toast.ok(result.next ? `已完成，下一次：${relativeDay(result.next.dueDate!)}` : `已完成「${task.title}」`, {
        action: { label: '撤销', run: () => toggle(result.task) },
      })
    }
    load()
  } catch (error) {
    toast.error(errorText(error, '操作失败'))
    load()
  }
}

const openTask = (task: Task) => router.push({ path: '/tasks', query: { v: 'all', task: String(task.id) } })
const focusTask = (task: Task) => focusStore.openSetup(task.id, task.title)

// ── 晚间回顾 ──

const REVIEW_KEY = `nebula-space:review:${today}`
const reviewDismissed = ref((() => {
  try {
    return localStorage.getItem(REVIEW_KEY) === '1'
  } catch {
    return false
  }
})())
const manualReview = ref(false)

const showReview = computed(() => {
  if (manualReview.value || route.query.review === '1') return true
  const { enabled, time } = settings.data.eveningReview
  return enabled && nowHm() >= time && !reviewDismissed.value
})

const toggleReview = () => {
  if (showReview.value) {
    closeReview(false)
  } else {
    manualReview.value = true
  }
}

const closeReview = (saved: boolean) => {
  manualReview.value = false
  reviewDismissed.value = true
  try {
    localStorage.setItem(REVIEW_KEY, '1')
  } catch {
    // 记不住就明天再问
  }
  if (route.query.review) router.replace({ query: {} })
  if (saved) load()
}

const reviewStats = computed(() => ({
  meetings: meetings.value.length,
  actions: meetings.value.reduce((sum, m) => sum + parseMeetingItems(m.content, myNames, m.date).actions.length, 0),
  notes: notesToday.value.length,
  bookmarks: bookmarks.value ? bookmarks.value.length : null,
}))

const tempNotesToday = computed(() => notesToday.value.filter((n) => !n.pinned && !n.archived && !n.tags.includes('日记')))

// ── 周回顾提示 ──

const WEEK_KEY = `nebula-space:review:week:${weekStart}`
const weekDismissed = ref((() => {
  try {
    return localStorage.getItem(WEEK_KEY) === '1'
  } catch {
    return false
  }
})())
const reportSaved = ref(true)
const weekCardDue = computed(() => {
  const { enabled, weekday, time } = settings.data.weeklyReview
  if (!enabled || weekDismissed.value) return false
  const dayIndex = diffDays(weekStart, today)
  const targetIndex = (weekday - weekdayOf(weekStart) + 7) % 7
  return dayIndex > targetIndex || (dayIndex === targetIndex && nowHm() >= time)
})
const showWeekCard = computed(() => weekCardDue.value && !reportSaved.value && !showReview.value)
const doneThisWeek = computed(() => tasks.value.filter((t) => t.done && t.doneTime && ymdOf(t.doneTime) >= weekStart).length)
const dismissWeekCard = () => {
  weekDismissed.value = true
  try {
    localStorage.setItem(WEEK_KEY, '1')
  } catch {
    // 记不住就下次再提醒
  }
}

// ── 自适应 Bento 栅格：左右任一侧全关闭时另一侧占满 12 栏 ──

const hasLeftCol = computed(() => on('tasks') || on('meetings'))
const hasRightCol = computed(() => on('notes') || (bookmarks.value !== null && on('bookmarks')))

onMounted(async () => {
  load()
  if (weekCardDue.value) reportSaved.value = Boolean(await fetchReport('week', weekStart).catch(() => true))
})
</script>

<template>
  <div class="today page">
    <TodayHeader
      :day-num="dayNum"
      :month-label="monthLabel"
      :weekday-label="weekLabel"
      :greeting="greeting"
      :display-name="auth.displayName"
      :done-count="doneToday.length"
      :total-count="taskTotal"
      :open-count="openToday.length"
      :overdue-count="overdue.length"
      :meetings-count="meetings.length"
      :next-meeting="nextMeeting"
      :notes-today-count="notesToday.length"
      :tasks-enabled="on('tasks')"
      :meetings-enabled="on('meetings')"
      :notes-enabled="on('notes')"
      :review-open="showReview"
      @toggle-review="toggleReview"
    />

    <div v-if="showWeekCard" class="strip strip--brand surface">
      <span class="strip__ico"><Icon icon="lucide:calendar-check" /></span>
      <span class="strip__text">
        <b>这周快过完了，花两分钟回顾一下？</b>
        <small>本周完成 {{ doneThisWeek }} 项任务。回顾给自己看，周报可以直接复制给别人。</small>
      </span>
      <div class="strip__acts">
        <router-link class="btn btn--primary strip__btn" to="/review">看周回顾</router-link>
        <router-link class="btn btn--ghost strip__btn" :to="{ path: '/review/report', query: { type: 'week' } }">写周报</router-link>
        <button class="btn btn--quiet strip__x" type="button" aria-label="这周不再提醒" title="这周不再提醒" @click="dismissWeekCard">
          <Icon icon="lucide:x" />
        </button>
      </div>
    </div>

    <EveningReview
      v-if="showReview && !loading"
      :done="doneToday.length"
      :total="taskTotal"
      :remaining="openToday"
      :temp-notes="tempNotesToday"
      :stats="reviewStats"
      @changed="load"
      @close="closeReview"
    />

    <div v-else-if="overdue.length && on('tasks') && !loading" class="strip strip--warn surface">
      <span class="strip__ico strip__ico--warn"><Icon icon="lucide:history" /></span>
      <span class="strip__text">
        <b>之前还有 {{ overdue.length }} 项未完成</b>
        <small>
          {{ overdue.slice(0, 2).map((t) => `「${t.title}」`).join(' ') }}<template v-if="overdue.length > 2"> 等 {{ overdue.length }} 项</template>
        </small>
      </span>
      <div class="strip__acts">
        <button class="btn btn--primary strip__btn" type="button" @click="moveAllToToday">全部移到今天</button>
        <router-link class="btn btn--ghost strip__btn" :to="{ path: '/tasks' }">逐条处理</router-link>
      </div>
    </div>

    <!-- Bento 骨架屏 -->
    <div v-if="loading" class="bento bento--skeleton" aria-busy="true" aria-label="正在加载今日工作台">
      <div class="bento__left">
        <div class="skel surface skel--tall" />
        <div class="skel surface skel--mid" />
      </div>
      <div class="bento__right">
        <div class="skel surface skel--tall" />
        <div class="skel surface skel--short" />
      </div>
    </div>

    <StateBlock v-else-if="loadError" state="error" :description="loadError" action-label="重试" @action="load" />

    <div
      v-else
      class="bento"
      :class="{
        'bento--single': !(hasLeftCol && hasRightCol),
      }"
    >
      <div v-if="hasLeftCol" class="bento__left">
        <TodayTasksCard
          v-if="on('tasks')"
          :today="today"
          :open-tasks="openToday"
          :done-tasks="doneToday"
          :overdue-count="overdue.length"
          @open="openTask"
          @toggle="toggle"
          @focus="focusTask"
          @added="load"
        />

        <section v-if="on('meetings')" class="tile surface">
          <header class="tile__head">
            <div class="tile__title-wrap">
              <h2><Icon icon="lucide:users" />今天的会议</h2>
              <span class="tile__count">{{ meetings.length }}</span>
            </div>
            <router-link class="tile__action" :to="{ path: '/meetings', query: { new: '1' } }">
              <Icon icon="lucide:plus" />新会议
            </router-link>
          </header>

          <div class="tile__body">
            <div v-if="!meetings.length" class="empty">
              <Icon icon="lucide:calendar-clock" class="empty__ico" />
              <div>
                <b>今天没有安排会议</b>
                <p>有临时沟通需要记决议或待办时，点右上角「新会议」随时开记。</p>
              </div>
            </div>
            <MeetingTimeline v-else :meetings="meetings" />
          </div>
        </section>
      </div>

      <div v-if="hasRightCol" class="bento__right">
        <TodayNotesCard v-if="on('notes')" :today="today" :notes="notes" @saved="load" />
        <TodayBookmarksCard v-if="bookmarks && on('bookmarks')" :bookmarks="bookmarks" />
      </div>
    </div>
  </div>
</template>

<style scoped>
.today {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.7rem 0.9rem;
  padding: 0.75rem 1rem;
}

.strip--brand {
  border-color: color-mix(in srgb, var(--color-brand) 38%, var(--color-border));
  background: var(--color-brand-soft);
}

.strip--warn {
  border-color: color-mix(in srgb, var(--color-warn) 38%, var(--color-border));
  background: var(--color-warn-soft);
}

.strip__ico {
  display: grid;
  place-items: center;
  flex: none;
  width: 2.15rem;
  height: 2.15rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-brand);
}

.strip__ico--warn {
  color: var(--color-warn);
}

.strip__text {
  display: flex;
  flex-direction: column;
  flex: 1 1 16rem;
  min-width: 0;
}

.strip__text b {
  font-size: 0.88rem;
  color: var(--color-text-primary);
}

.strip__text small {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.strip__acts {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  flex: none;
}

.strip__btn {
  padding: 0.34rem 0.75rem;
  font-size: 0.8rem;
}

.strip__x {
  padding: 0.34rem;
}

/* 12 栏建筑 Bento 主栅格：左 7 栏执行区（任务+会议），右 5 栏记录区（随手记+收藏） */
.bento {
  display: grid;
  grid-template-columns: repeat(12, minmax(0, 1fr));
  gap: 1rem;
  align-items: start;
}

.bento__left {
  grid-column: span 7;
  display: flex;
  flex-direction: column;
  gap: 1rem;
  min-width: 0;
}

.bento__right {
  grid-column: span 5;
  display: flex;
  flex-direction: column;
  gap: 1rem;
  min-width: 0;
}

.bento--single .bento__left,
.bento--single .bento__right {
  grid-column: span 12;
}

.tile {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
}

.tile__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  padding: 0.85rem 1.1rem;
  border-bottom: 1px solid var(--color-border);
}

.tile__title-wrap {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
}

.tile__title-wrap h2 {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.94rem;
  font-weight: 800;
  letter-spacing: -0.015em;
}

.tile__title-wrap h2 svg {
  width: 1rem;
  height: 1rem;
  color: var(--color-brand);
}

.tile__count {
  padding: 0.05rem 0.42rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-family: var(--font-mono);
  font-size: 0.72rem;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.tile__action {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.24rem 0.58rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  font-size: 0.78rem;
  font-weight: 600;
  transition:
    border-color 0.14s ease,
    color 0.14s ease;
}

.tile__action:hover {
  border-color: var(--color-brand);
  color: var(--color-brand);
}

.tile__action svg {
  width: 0.85rem;
  height: 0.85rem;
}

.tile__body {
  padding: 0.95rem 1.1rem 1.05rem;
}

.empty {
  display: flex;
  align-items: flex-start;
  gap: 0.7rem;
  padding: 0.9rem 1rem;
  border: 1px dashed var(--color-border-strong);
  border-radius: var(--radius-lg);
  background: color-mix(in srgb, var(--color-bg-canvas) 55%, var(--color-bg-surface));
}

.empty__ico {
  width: 1.15rem;
  height: 1.15rem;
  margin-top: 0.1rem;
  color: var(--color-brand);
  flex: none;
}

.empty b {
  display: block;
  font-size: 0.86rem;
  color: var(--color-text-primary);
}

.empty p {
  margin-top: 0.2rem;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

/* 骨架屏 */
.skel {
  position: relative;
  overflow: hidden;
  background: var(--color-bg-surface);
}

.skel::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(
    90deg,
    transparent 0%,
    color-mix(in srgb, var(--color-bg-soft) 70%, transparent) 50%,
    transparent 100%
  );
  transform: translateX(-100%);
  animation: shimmer 1.4s ease-in-out infinite;
}

.skel--tall {
  height: 22rem;
}

.skel--mid {
  height: 13rem;
}

.skel--short {
  height: 10rem;
}

@keyframes shimmer {
  100% {
    transform: translateX(100%);
  }
}

@media (max-width: 1080px) {
  .bento__left,
  .bento__right {
    grid-column: span 12;
  }
}

@media (prefers-reduced-motion: reduce) {
  .skel::after {
    animation: none;
  }
}
</style>
