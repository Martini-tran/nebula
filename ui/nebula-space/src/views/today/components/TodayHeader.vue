<script setup lang="ts">
/**
 * 今日顶栏：左侧是建筑感日期块与一句当天状态摘要，右侧是任务完成进度条与快捷状态入口。
 */
import { computed } from 'vue'
import { Icon } from '@iconify/vue'
import type { Meeting } from '../../../types/meetings'

const props = defineProps<{
  dayNum: string
  monthLabel: string
  weekdayLabel: string
  greeting: string
  displayName: string
  doneCount: number
  totalCount: number
  openCount: number
  overdueCount: number
  meetingsCount: number
  nextMeeting: Meeting | undefined
  notesTodayCount: number
  tasksEnabled: boolean
  meetingsEnabled: boolean
  notesEnabled: boolean
  reviewOpen: boolean
}>()

const emit = defineEmits<{
  'toggle-review': []
}>()

const completionPct = computed(() => (props.totalCount ? Math.round((props.doneCount / props.totalCount) * 100) : 0))

const summaryLine = computed(() => {
  const parts: string[] = []
  if (props.tasksEnabled) {
    if (props.totalCount === 0) parts.push('今天还没有安排任务')
    else if (props.openCount === 0) parts.push(`今日 ${props.totalCount} 项任务已全部完成`)
    else if (props.overdueCount > 0) parts.push(`还有 ${props.openCount} 项待办（含 ${props.overdueCount} 项逾期）`)
    else parts.push(`还有 ${props.openCount} 项待办未完成`)
  }
  if (props.meetingsEnabled) {
    if (props.nextMeeting) parts.push(`下一场会议 ${props.nextMeeting.startTime}「${props.nextMeeting.title}」`)
    else if (props.meetingsCount > 0) parts.push(`今日 ${props.meetingsCount} 场会议已全部结束`)
  }
  return parts.join(' · ') || '记录今天要做的事和闪过的想法'
})
</script>

<template>
  <header class="th surface">
    <div class="th__lead">
      <div class="th__cal" aria-hidden="true">
        <span class="th__cal-month">{{ monthLabel }}</span>
        <strong class="th__cal-day">{{ dayNum }}</strong>
        <span class="th__cal-week">{{ weekdayLabel }}</span>
      </div>

      <div class="th__copy">
        <h1 class="th__title">{{ greeting }}，{{ displayName || '你好' }}</h1>
        <p class="th__sub">{{ summaryLine }}</p>
      </div>
    </div>

    <div class="th__strip">
      <router-link v-if="tasksEnabled" to="/tasks" class="th__meter" title="查看全部任务">
        <div class="th__meter-top">
          <span class="th__meter-label">今日推进</span>
          <strong class="th__meter-val">{{ doneCount }}<span>/{{ totalCount }}</span></strong>
        </div>
        <div class="th__bar" role="progressbar" :aria-valuenow="completionPct" aria-valuemin="0" aria-valuemax="100">
          <i :style="{ width: `${completionPct}%` }" :class="{ 'is-full': totalCount > 0 && openCount === 0 }" />
        </div>
      </router-link>

      <div class="th__chips">
        <router-link v-if="meetingsEnabled" to="/meetings" class="th__chip">
          <Icon icon="lucide:users" />
          <b>{{ meetingsCount }}</b>
          <span>会议</span>
        </router-link>

        <router-link v-if="notesEnabled" to="/notes" class="th__chip">
          <Icon icon="lucide:pencil-line" />
          <b>{{ notesTodayCount }}</b>
          <span>今日笔记</span>
        </router-link>

        <button
          type="button"
          class="th__review-btn"
          :class="{ 'is-active': reviewOpen }"
          :aria-pressed="reviewOpen"
          @click="emit('toggle-review')"
        >
          <Icon icon="lucide:moon" />
          <span>{{ reviewOpen ? '收起回顾' : '晚间回顾' }}</span>
        </button>
      </div>
    </div>
  </header>
</template>

<style scoped>
.th {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 1rem 1.5rem;
  padding: 1rem 1.2rem;
}

.th__lead {
  display: flex;
  align-items: center;
  gap: 1rem;
  min-width: 0;
  flex: 1 1 20rem;
}

.th__cal {
  display: grid;
  grid-template-rows: auto 1fr auto;
  place-items: center;
  flex: none;
  width: 4.1rem;
  height: 4.35rem;
  padding: 0.3rem 0.25rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-canvas);
  line-height: 1;
}

.th__cal-month {
  font-size: 0.66rem;
  font-weight: 700;
  color: var(--color-brand);
}

.th__cal-day {
  font-family: var(--font-mono);
  font-size: 1.55rem;
  font-weight: 800;
  letter-spacing: -0.04em;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-primary);
}

.th__cal-week {
  font-size: 0.66rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.th__copy {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  min-width: 0;
}

.th__title {
  font-size: 1.38rem;
  font-weight: 800;
  letter-spacing: -0.025em;
  line-height: 1.25;
  color: var(--color-text-primary);
}

.th__sub {
  font-size: 0.86rem;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.th__strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.75rem 1rem;
}

.th__meter {
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
  min-width: 10.5rem;
  padding: 0.5rem 0.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-canvas);
  transition: border-color 0.15s ease;
}

.th__meter:hover {
  border-color: var(--color-border-strong);
}

.th__meter-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.5rem;
}

.th__meter-label {
  font-size: 0.74rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.th__meter-val {
  font-family: var(--font-mono);
  font-size: 0.92rem;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-primary);
}

.th__meter-val span {
  font-size: 0.76rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.th__bar {
  height: 0.35rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  overflow: hidden;
}

.th__bar i {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--color-brand);
  transition: width 0.25s var(--ease-soft);
}

.th__bar i.is-full {
  background: var(--color-accent);
}

.th__chips {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}

.th__chip {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  height: 2.15rem;
  padding: 0 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  font-size: 0.8rem;
  color: var(--color-text-secondary);
  transition:
    border-color 0.15s ease,
    color 0.15s ease;
}

.th__chip:hover {
  border-color: var(--color-border-strong);
  color: var(--color-text-primary);
}

.th__chip svg {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-brand);
}

.th__chip b {
  font-family: var(--font-mono);
  font-size: 0.84rem;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-primary);
}

.th__review-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  height: 2.15rem;
  padding: 0 0.7rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  font-size: 0.8rem;
  font-weight: 600;
  cursor: pointer;
  transition:
    background 0.15s ease,
    border-color 0.15s ease,
    color 0.15s ease;
}

.th__review-btn svg {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-text-secondary);
}

.th__review-btn:hover {
  border-color: var(--color-border-strong);
  background: var(--color-bg-soft);
}

.th__review-btn.is-active {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.th__review-btn.is-active svg {
  color: var(--color-brand);
}

@media (max-width: 720px) {
  .th {
    padding: 0.9rem;
  }

  .th__sub {
    white-space: normal;
  }

  .th__strip {
    width: 100%;
  }

  .th__meter {
    flex: 1 1 100%;
  }
}
</style>
