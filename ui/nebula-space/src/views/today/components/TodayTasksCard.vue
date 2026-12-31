<script setup lang="ts">
/**
 * 今日任务 Bento 模块：顶部内嵌自然语言快速添加，支持「全部 / 待办 / 已完成」切换与已完成折叠。
 */
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import TaskRow from '../../tasks/components/TaskRow.vue'
import TaskQuickAdd from '../../tasks/components/TaskQuickAdd.vue'
import type { Task } from '../../../types/tasks'

const props = defineProps<{
  today: string
  openTasks: Task[]
  doneTasks: Task[]
  overdueCount: number
}>()

const emit = defineEmits<{
  open: [task: Task]
  toggle: [task: Task]
  focus: [task: Task]
  added: []
}>()

type FilterMode = 'all' | 'open' | 'done'
const filter = ref<FilterMode>('all')
const doneCollapsed = ref(false)

const total = computed(() => props.openTasks.length + props.doneTasks.length)
const showOpen = computed(() => filter.value === 'all' || filter.value === 'open')
const showDone = computed(() => filter.value === 'all' || filter.value === 'done')
</script>

<template>
  <section class="tile surface">
    <header class="tile__head">
      <div class="tile__title-wrap">
        <h2><Icon icon="lucide:square-check-big" />今日任务</h2>
        <span v-if="overdueCount" class="tile__alert">{{ overdueCount }} 项逾期</span>
      </div>

      <div class="tile__controls">
        <div class="seg" role="tablist" aria-label="任务筛选">
          <button type="button" role="tab" :aria-selected="filter === 'all'" :class="{ 'is-on': filter === 'all' }" @click="filter = 'all'">
            全部<span>{{ total }}</span>
          </button>
          <button type="button" role="tab" :aria-selected="filter === 'open'" :class="{ 'is-on': filter === 'open' }" @click="filter = 'open'">
            待办<span>{{ openTasks.length }}</span>
          </button>
          <button type="button" role="tab" :aria-selected="filter === 'done'" :class="{ 'is-on': filter === 'done' }" @click="filter = 'done'">
            已完成<span>{{ doneTasks.length }}</span>
          </button>
        </div>

        <router-link class="tile__more" to="/tasks" title="打开任务模块">
          <span>全部</span>
          <Icon icon="lucide:arrow-up-right" />
        </router-link>
      </div>
    </header>

    <div class="tile__quick">
      <TaskQuickAdd
        :default-date="today"
        :default-list-id="null"
        placeholder="添加任务，例如「下午3点 回电话 !2 #工作」"
        @added="emit('added')"
      />
    </div>

    <div class="tile__body">
      <div v-if="!total" class="empty">
        <Icon icon="lucide:check-circle-2" class="empty__ico" />
        <div>
          <b>今天还没有任务</b>
          <p>在上方直接输入添加，或去 <router-link to="/tasks?v=inbox">收件箱</router-link> 挑选几项安排到今天。</p>
        </div>
      </div>

      <template v-else>
        <div v-if="filter === 'open' && !openTasks.length" class="empty empty--calm">
          <Icon icon="lucide:sparkles" class="empty__ico" />
          <div>
            <b>今日待办已全部清空</b>
            <p>已完成 {{ doneTasks.length }} 项任务，可以切到「已完成」回顾或进入晚间回顾。</p>
          </div>
        </div>

        <div v-if="filter === 'done' && !doneTasks.length" class="empty empty--calm">
          <Icon icon="lucide:circle-dashed" class="empty__ico" />
          <div>
            <b>今天还没有已完成的任务</b>
            <p>先从最轻的一件事开始勾选吧。</p>
          </div>
        </div>

        <ul v-if="showOpen && openTasks.length" class="rows">
          <TaskRow
            v-for="t in openTasks"
            :key="t.id"
            :task="t"
            :show-date="t.dueDate !== today"
            @open="emit('open', t)"
            @toggle="emit('toggle', t)"
            @focus="emit('focus', t)"
          />
        </ul>

        <div v-if="showDone && doneTasks.length" class="done-block">
          <button
            v-if="filter === 'all' && openTasks.length"
            type="button"
            class="done-toggle"
            :aria-expanded="!doneCollapsed"
            @click="doneCollapsed = !doneCollapsed"
          >
            <Icon :icon="doneCollapsed ? 'lucide:chevron-right' : 'lucide:chevron-down'" />
            <span>已完成</span>
            <b>{{ doneTasks.length }}</b>
          </button>

          <ul v-if="!doneCollapsed || filter === 'done' || !openTasks.length" class="rows rows--done">
            <TaskRow
              v-for="t in doneTasks"
              :key="t.id"
              :task="t"
              :show-date="false"
              @open="emit('open', t)"
              @toggle="emit('toggle', t)"
              @focus="emit('focus', t)"
            />
          </ul>
        </div>
      </template>
    </div>
  </section>
</template>

<style scoped>
.tile {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
}

.tile__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  padding: 0.85rem 1.1rem;
  border-bottom: 1px solid var(--color-border);
}

.tile__title-wrap {
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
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

.tile__alert {
  padding: 0.1rem 0.45rem;
  border-radius: 999px;
  background: var(--color-danger-soft);
  color: var(--color-danger);
  font-size: 0.72rem;
  font-weight: 700;
}

.tile__controls {
  display: flex;
  align-items: center;
  gap: 0.65rem;
}

.seg {
  display: inline-flex;
  padding: 0.15rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.seg button {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  padding: 0.22rem 0.52rem;
  border: 0;
  border-radius: calc(var(--radius-md) - 2px);
  background: none;
  color: var(--color-text-secondary);
  font-size: 0.76rem;
  font-weight: 600;
  cursor: pointer;
  transition:
    background 0.14s ease,
    color 0.14s ease;
}

.seg button span {
  font-family: var(--font-mono);
  font-size: 0.7rem;
  font-variant-numeric: tabular-nums;
  opacity: 0.8;
}

.seg button:hover {
  color: var(--color-text-primary);
}

.seg button.is-on {
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  box-shadow: var(--shadow-sm);
}

.tile__more {
  display: inline-flex;
  align-items: center;
  gap: 0.15rem;
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.tile__more:hover {
  color: var(--color-brand);
}

.tile__more svg {
  width: 0.88rem;
  height: 0.88rem;
}

.tile__quick {
  padding: 0.85rem 1.1rem 0.65rem;
  border-bottom: 1px solid var(--color-border);
  background: color-mix(in srgb, var(--color-bg-canvas) 45%, var(--color-bg-surface));
}

.tile__body {
  display: flex;
  flex-direction: column;
  padding: 0.35rem 0.45rem 0.65rem;
}

.rows {
  margin: 0;
  padding: 0;
  list-style: none;
}

.rows--done {
  opacity: 0.85;
}

.done-block {
  display: flex;
  flex-direction: column;
}

.done-toggle {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  align-self: flex-start;
  margin: 0.55rem 0.65rem 0.2rem;
  padding: 0.2rem 0.5rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  color: var(--color-text-secondary);
  font-size: 0.74rem;
  font-weight: 600;
  cursor: pointer;
}

.done-toggle:hover {
  color: var(--color-text-primary);
}

.done-toggle svg {
  width: 0.85rem;
  height: 0.85rem;
}

.done-toggle b {
  font-family: var(--font-mono);
  font-variant-numeric: tabular-nums;
}

.empty {
  display: flex;
  align-items: flex-start;
  gap: 0.7rem;
  margin: 0.6rem 0.65rem;
  padding: 0.95rem 1rem;
  border: 1px dashed var(--color-border-strong);
  border-radius: var(--radius-lg);
  background: color-mix(in srgb, var(--color-bg-canvas) 55%, var(--color-bg-surface));
}

.empty__ico {
  width: 1.15rem;
  height: 1.15rem;
  margin-top: 0.12rem;
  color: var(--color-accent);
  flex: none;
}

.empty b {
  display: block;
  font-size: 0.88rem;
  color: var(--color-text-primary);
}

.empty p {
  margin-top: 0.2rem;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.empty a {
  color: var(--color-brand);
  font-weight: 600;
}
</style>
