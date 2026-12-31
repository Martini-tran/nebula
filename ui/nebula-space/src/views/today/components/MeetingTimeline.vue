<script setup lang="ts">
/**
 * 今天的会议时间轴：清晰的建筑纵轨 + 状态圆点 + 实时「现在 HH:mm」刻度线，一键进入记录或准备议程。
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { endTime, summaryOf } from '../../meetings/meetingInfo'
import { useMyNames } from '../../../composables/useMeetingSync'
import type { Meeting } from '../../../types/meetings'

const props = defineProps<{ meetings: Meeting[] }>()

const myNames = useMyNames()
const now = ref(new Date())
let timer: ReturnType<typeof setInterval> | undefined
onMounted(() => (timer = setInterval(() => (now.value = new Date()), 30_000)))
onBeforeUnmount(() => clearInterval(timer))

const nowHm = computed(() => `${String(now.value.getHours()).padStart(2, '0')}:${String(now.value.getMinutes()).padStart(2, '0')}`)

/** 会议与「现在」红线按时间排在一起 */
const rows = computed(() => {
  const list: ({ kind: 'meeting'; meeting: Meeting; state: 'past' | 'now' | 'next' } | { kind: 'now' })[] = []
  let placed = false
  for (const m of [...props.meetings].sort((a, b) => a.startTime.localeCompare(b.startTime))) {
    const end = endTime(m)
    const running = m.status === 'live' || (m.startTime <= nowHm.value && end > nowHm.value && m.status !== 'done')
    if (!placed && m.startTime > nowHm.value) {
      list.push({ kind: 'now' })
      placed = true
    }
    list.push({
      kind: 'meeting',
      meeting: m,
      state: running ? 'now' : end <= nowHm.value || m.status === 'done' ? 'past' : 'next',
    })
  }
  if (!placed) list.push({ kind: 'now' })
  return list
})
</script>

<template>
  <ol class="tl">
    <template v-for="(row, i) in rows" :key="row.kind === 'now' ? 'now' : row.meeting.id">
      <li v-if="row.kind === 'now'" class="tl__now" :class="{ 'tl__now--last': i === rows.length - 1 }">
        <span class="tl__now-tag">现在 {{ nowHm }}</span>
        <span class="tl__now-rule" aria-hidden="true" />
      </li>

      <li v-else class="tl__item" :class="`tl__item--${row.state}`">
        <div class="tl__rail">
          <span class="tl__time">{{ row.meeting.startTime }}</span>
          <span class="tl__node" aria-hidden="true" />
        </div>

        <router-link :to="{ name: 'meeting', params: { id: String(row.meeting.id) } }" class="tl__card">
          <div class="tl__main">
            <div class="tl__title-row">
              <b>{{ row.meeting.title }}</b>
              <span class="tl__dur">{{ row.meeting.durationMin }} 分钟</span>
            </div>
            <div class="tl__meta">
              <span v-if="row.meeting.attendees.length" class="faces">
                <i v-for="a in row.meeting.attendees.slice(0, 4)" :key="a.name" :class="{ me: a.me }">{{ a.name.charAt(0) }}</i>
              </span>
              <span class="tl__summary">
                {{ row.meeting.status === 'done' ? `已记录 · ${summaryOf(row.meeting, myNames)}` : summaryOf(row.meeting, myNames) }}
              </span>
            </div>
          </div>

          <span v-if="row.meeting.status === 'live' || row.state === 'now'" class="tl__act tl__act--live">
            <Icon icon="lucide:mic" />进入记录
          </span>
          <span v-else-if="row.state === 'next'" class="tl__act tl__act--next">
            准备议程
          </span>
          <span v-else class="tl__act tl__act--past">
            查看纪要
          </span>
        </router-link>
      </li>
    </template>
  </ol>
</template>

<style scoped>
.tl {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.tl::before {
  content: '';
  position: absolute;
  top: 0.9rem;
  bottom: 0.9rem;
  left: 3.7rem;
  width: 1px;
  background: var(--color-border);
}

.tl__item {
  position: relative;
  display: flex;
  align-items: stretch;
  gap: 0.85rem;
}

.tl__rail {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  flex: none;
  width: 4.15rem;
}

.tl__time {
  width: 2.9rem;
  text-align: right;
  font-family: var(--font-mono);
  font-size: 0.78rem;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
}

.tl__node {
  position: relative;
  z-index: 1;
  width: 0.62rem;
  height: 0.62rem;
  border: 2px solid var(--color-border-strong);
  border-radius: 50%;
  background: var(--color-bg-surface);
  flex: none;
}

.tl__item--past .tl__node {
  border-color: var(--color-accent);
  background: var(--color-accent);
}

.tl__item--next .tl__node {
  border-color: var(--color-brand);
  background: var(--color-bg-surface);
}

.tl__item--now .tl__node {
  border-color: var(--color-danger);
  background: var(--color-danger);
  box-shadow: 0 0 0 4px var(--color-danger-soft);
}

.tl__card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  flex: 1;
  min-width: 0;
  padding: 0.65rem 0.85rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-canvas);
  transition:
    border-color 0.15s ease,
    background-color 0.15s ease;
}

.tl__card:hover {
  border-color: var(--color-brand);
  background: var(--color-bg-surface);
}

.tl__item--past .tl__card {
  opacity: 0.78;
}

.tl__item--now .tl__card {
  border-color: color-mix(in srgb, var(--color-danger) 42%, var(--color-border));
  background: var(--color-danger-soft);
}

.tl__main {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  min-width: 0;
  flex: 1;
}

.tl__title-row {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  min-width: 0;
}

.tl__title-row b {
  font-size: 0.88rem;
  font-weight: 700;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tl__dur {
  flex: none;
  font-family: var(--font-mono);
  font-size: 0.7rem;
  color: var(--color-text-secondary);
}

.tl__meta {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  min-width: 0;
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.tl__summary {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.faces {
  display: inline-flex;
  flex: none;
}

.faces i {
  display: grid;
  place-items: center;
  width: 1.25rem;
  height: 1.25rem;
  margin-right: -0.25rem;
  border: 2px solid var(--color-bg-surface);
  border-radius: 50%;
  background: var(--color-bg-soft);
  color: var(--color-text-primary);
  font-size: 0.58rem;
  font-style: normal;
  font-weight: 700;
}

.faces i.me {
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.tl__act {
  display: inline-flex;
  align-items: center;
  gap: 0.28rem;
  flex: none;
  padding: 0.28rem 0.62rem;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: var(--color-bg-surface);
  font-size: 0.74rem;
  font-weight: 700;
  white-space: nowrap;
}

.tl__act svg {
  width: 0.78rem;
  height: 0.78rem;
}

.tl__act--live {
  border-color: var(--color-danger);
  background: var(--color-danger);
  color: #ffffff;
}

.tl__act--next {
  border-color: color-mix(in srgb, var(--color-brand) 35%, var(--color-border));
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.tl__act--past {
  color: var(--color-text-secondary);
}

.tl__now {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.1rem 0;
}

.tl__now-tag {
  padding: 0.08rem 0.45rem;
  border-radius: 999px;
  background: var(--color-danger-soft);
  color: var(--color-danger);
  font-family: var(--font-mono);
  font-size: 0.7rem;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.tl__now-rule {
  flex: 1;
  height: 1.5px;
  background: color-mix(in srgb, var(--color-danger) 65%, transparent);
}

@media (max-width: 560px) {
  .tl::before {
    display: none;
  }

  .tl__item {
    flex-direction: column;
    gap: 0.3rem;
  }

  .tl__rail {
    width: auto;
  }

  .tl__time {
    width: auto;
    text-align: left;
  }

  .tl__card {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
