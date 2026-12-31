<script setup lang="ts">
/**
 * 晚间回顾：3 栏建筑 Bento 结算带。
 * 左栏完成率与当日数据统计；中栏处理未完成任务与临时笔记；右栏心情与一句话日志（支持转日报）。
 */
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { createNote, updateNote } from '../../../api/notes'
import { deleteTask, updateTask } from '../../../api/tasks'
import { errorText, toast } from '../../../composables/useToast'
import { addDays, monthDay, nextWeekday, todayYmd, weekdayLabel } from '../../../utils/date'
import { firstLine } from '../../../utils/markdown'
import { MOODS } from '../../../config/icons'
import type { Note } from '../../../types/notes'
import type { Task } from '../../../types/tasks'

const props = defineProps<{
  done: number
  total: number
  remaining: Task[]
  tempNotes: Note[]
  stats: { meetings: number; actions: number; notes: number; bookmarks: number | null }
}>()
const emit = defineEmits<{ changed: []; close: [saved: boolean] }>()

/** 已处理的条目：id → 结果说明 */
const handled = ref(new Map<string, string>())
const mark = (key: string, text: string) => (handled.value = new Map(handled.value).set(key, text))

const tomorrow = addDays(todayYmd(), 1)
const monday = nextWeekday(1)

const moveTask = async (task: Task, to: 'tomorrow' | 'week' | 'drop') => {
  try {
    if (to === 'drop') await deleteTask(task.id)
    else await updateTask(task.id, { dueDate: to === 'tomorrow' ? tomorrow : monday })
    mark(`t${task.id}`, to === 'drop' ? '已放弃' : to === 'tomorrow' ? '→ 明天' : `→ ${monthDay(monday)}`)
    emit('changed')
  } catch (error) {
    toast.error(errorText(error, '操作失败'))
  }
}

const keepNote = async (note: Note) => {
  try {
    await updateNote(note.id, { pinned: true })
    mark(`n${note.id}`, '已转长期')
    emit('changed')
  } catch (error) {
    toast.error(errorText(error, '操作失败'))
  }
}

const mood = ref('')
const journal = ref('')
const saving = ref(false)

const saveJournal = async () => {
  if (!journal.value.trim() && !mood.value) return
  saving.value = true
  try {
    const today = todayYmd()
    await createNote({
      content: `## ${monthDay(today)} ${weekdayLabel(today)}${mood.value ? ` · ${mood.value}` : ''}\n${journal.value.trim()}`,
      tags: ['日记'],
      color: 'purple',
    })
    toast.ok('已存进日记（随手记 · #日记）')
    emit('close', true)
  } catch (error) {
    toast.error(errorText(error, '保存失败'))
  } finally {
    saving.value = false
  }
}

const rate = computed(() => (props.total ? Math.round((props.done / props.total) * 100) : 0))
</script>

<template>
  <section class="er surface">
    <header class="er__head">
      <div class="er__title">
        <span class="er__ico"><Icon icon="lucide:moon" /></span>
        <div>
          <h2>晚间回顾</h2>
          <p>整理今天剩下的待办与临时笔记，再顺手记一句收尾</p>
        </div>
      </div>

      <div class="er__head-acts">
        <router-link class="btn btn--ghost er__sm" :to="{ path: '/review/report', query: { type: 'day' } }">
          <Icon icon="lucide:file-pen-line" />写今天的日报
        </router-link>
        <button class="btn btn--quiet er__sm" type="button" @click="emit('close', false)">跳过</button>
      </div>
    </header>

    <div class="er__grid">
      <div class="er__cell">
        <h3>今日完成</h3>
        <div class="er__ratio">
          <strong>{{ done }}</strong>
          <span>/ {{ total }} 项任务</span>
          <em>{{ rate }}%</em>
        </div>
        <div class="er__bar">
          <i :style="{ width: `${rate}%` }" />
        </div>
        <dl class="er__metrics">
          <div>
            <dt>会议</dt>
            <dd>{{ stats.meetings }} 场<template v-if="stats.actions"> · {{ stats.actions }} 待办</template></dd>
          </div>
          <div>
            <dt>随手记</dt>
            <dd>{{ stats.notes }} 条</dd>
          </div>
          <div v-if="stats.bookmarks !== null">
            <dt>收藏</dt>
            <dd>{{ stats.bookmarks }} 个</dd>
          </div>
        </dl>
      </div>

      <div class="er__cell">
        <div v-if="remaining.length" class="er__block">
          <h3>剩下 {{ remaining.length }} 项待办，放到哪？</h3>
          <ul class="er__list">
            <li v-for="t in remaining" :key="t.id">
              <span class="er__text">{{ t.title }}</span>
              <em v-if="handled.has(`t${t.id}`)" class="er__done">{{ handled.get(`t${t.id}`) }}</em>
              <span v-else class="er__seg">
                <button type="button" @click="moveTask(t, 'tomorrow')">明天</button>
                <button type="button" @click="moveTask(t, 'week')">下周一</button>
                <button type="button" class="danger" @click="moveTask(t, 'drop')">放弃</button>
              </span>
            </li>
          </ul>
        </div>

        <div v-if="tempNotes.length" class="er__block">
          <h3>今天的临时笔记</h3>
          <ul class="er__list">
            <li v-for="n in tempNotes" :key="n.id">
              <span class="er__text">{{ firstLine(n.content) }}</span>
              <em v-if="handled.has(`n${n.id}`)" class="er__done">{{ handled.get(`n${n.id}`) }}</em>
              <span v-else class="er__seg">
                <button type="button" @click="keepNote(n)">转长期</button>
                <button type="button" @click="mark(`n${n.id}`, '随它')">随它</button>
              </span>
            </li>
          </ul>
        </div>

        <p v-if="!remaining.length && !tempNotes.length" class="er__clear">
          <Icon icon="lucide:check-circle-2" />
          今日任务与临时笔记都已整理完毕，直接写句日志即可。
        </p>
      </div>

      <div class="er__cell er__cell--journal">
        <h3>一句话日志</h3>
        <div class="moods" role="radiogroup" aria-label="今天感觉">
          <button
            v-for="m in MOODS"
            :key="m.key"
            type="button"
            role="radio"
            :aria-checked="mood === m.key"
            :class="{ on: mood === m.key }"
            @click="mood = mood === m.key ? '' : m.key"
          >
            <Icon :icon="m.icon" />{{ m.key }}
          </button>
        </div>
        <textarea v-model="journal" class="field__input er__area" rows="3" placeholder="今天最值得记一笔的是……" />
        <div class="er__save-row">
          <button class="btn btn--brand er__sm" type="button" :disabled="saving || (!journal.trim() && !mood)" @click="saveJournal">
            <Icon icon="lucide:book-heart" />保存到日记
          </button>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped>
.er {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-color: color-mix(in srgb, var(--color-brand) 35%, var(--color-border));
}

.er__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.85rem 1.1rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-brand-soft);
}

.er__title {
  display: flex;
  align-items: center;
  gap: 0.65rem;
}

.er__ico {
  display: grid;
  place-items: center;
  width: 2.1rem;
  height: 2.1rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-brand);
  flex: none;
}

.er__title h2 {
  font-size: 0.96rem;
  font-weight: 800;
  color: var(--color-text-primary);
}

.er__title p {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.er__head-acts {
  display: flex;
  align-items: center;
  gap: 0.45rem;
}

.er__sm {
  padding: 0.34rem 0.72rem;
  font-size: 0.8rem;
}

.er__grid {
  display: grid;
  grid-template-columns: minmax(0, 0.85fr) minmax(0, 1.15fr) minmax(0, 1fr);
}

.er__cell {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  padding: 1rem 1.1rem;
  border-right: 1px solid var(--color-border);
}

.er__cell:last-child {
  border-right: 0;
}

.er__cell h3 {
  font-size: 0.78rem;
  font-weight: 700;
  color: var(--color-text-secondary);
}

.er__ratio {
  display: flex;
  align-items: baseline;
  gap: 0.4rem;
}

.er__ratio strong {
  font-family: var(--font-mono);
  font-size: 2rem;
  font-weight: 800;
  line-height: 1;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-primary);
}

.er__ratio span {
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}

.er__ratio em {
  margin-left: auto;
  font-family: var(--font-mono);
  font-size: 0.86rem;
  font-style: normal;
  font-weight: 700;
  color: var(--color-brand);
}

.er__bar {
  height: 0.4rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  overflow: hidden;
}

.er__bar i {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--color-accent);
  transition: width 0.25s var(--ease-soft);
}

.er__metrics {
  display: flex;
  flex-direction: column;
  gap: 0.38rem;
  margin: 0.2rem 0 0;
  padding-top: 0.6rem;
  border-top: 1px solid var(--color-border);
}

.er__metrics > div {
  display: flex;
  justify-content: space-between;
  font-size: 0.8rem;
}

.er__metrics dt {
  color: var(--color-text-secondary);
}

.er__metrics dd {
  margin: 0;
  font-weight: 600;
  color: var(--color-text-primary);
}

.er__block {
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
}

.er__list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.er__list li {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.38rem 0;
  border-bottom: 1px solid var(--color-border);
  font-size: 0.84rem;
}

.er__list li:last-child {
  border-bottom: 0;
}

.er__text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.er__seg {
  display: inline-flex;
  flex: none;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  overflow: hidden;
  background: var(--color-bg-surface);
}

.er__seg button {
  padding: 0.16rem 0.48rem;
  border: 0;
  border-right: 1px solid var(--color-border);
  background: none;
  color: var(--color-text-secondary);
  font-size: 0.72rem;
  font-weight: 600;
  cursor: pointer;
}

.er__seg button:last-child {
  border-right: 0;
}

.er__seg button:hover {
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.er__seg .danger:hover {
  background: var(--color-danger-soft);
  color: var(--color-danger);
}

.er__done {
  flex: none;
  font-size: 0.74rem;
  font-style: normal;
  font-weight: 600;
  color: var(--color-accent-text);
}

.er__clear {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  margin: auto 0;
  padding: 0.75rem;
  border: 1px dashed var(--color-border-strong);
  border-radius: var(--radius-md);
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.er__clear svg {
  color: var(--color-accent);
  flex: none;
}

.moods {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.35rem;
}

.moods button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.25rem;
  padding: 0.32rem 0.4rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  color: var(--color-text-secondary);
  font-size: 0.78rem;
  font-weight: 600;
  cursor: pointer;
}

.moods button:hover {
  border-color: var(--color-border-strong);
  color: var(--color-text-primary);
}

.moods button.on {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.er__area {
  resize: none;
  font-size: 0.84rem;
  line-height: 1.6;
}

.er__save-row {
  display: flex;
  justify-content: flex-end;
  margin-top: auto;
}

@media (max-width: 1024px) {
  .er__grid {
    grid-template-columns: 1fr;
  }

  .er__cell {
    border-right: 0;
    border-bottom: 1px solid var(--color-border);
  }

  .er__cell:last-child {
    border-bottom: 0;
  }
}
</style>
