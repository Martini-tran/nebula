<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'

const props = defineProps<{
  content: string
  showReplace: boolean
}>()

const emit = defineEmits<{
  close: []
  'update:showReplace': [value: boolean]
  /** 通知父组件在正文 textarea 中选中 [start, end] 区间 */
  selectRange: [start: number, end: number]
  /** 通知父组件替换文本 */
  replaceContent: [nextContent: string, selectStart?: number, selectEnd?: number]
}>()

const query = ref('')
const replacement = ref('')
const caseSensitive = ref(false)
const activeIndex = ref(0)

const queryEl = ref<HTMLInputElement | null>(null)

const focusInput = () => {
  nextTick(() => {
    queryEl.value?.focus()
    queryEl.value?.select()
  })
}

defineExpose({ focusInput })

/** 计算所有匹配位置 [start, end] */
const matches = computed<Array<[number, number]>>(() => {
  const q = query.value
  if (!q) return []
  const source = caseSensitive.value ? props.content : props.content.toLowerCase()
  const needle = caseSensitive.value ? q : q.toLowerCase()
  const list: Array<[number, number]> = []
  let idx = 0
  while (idx <= source.length - needle.length) {
    const found = source.indexOf(needle, idx)
    if (found === -1) break
    list.push([found, found + needle.length])
    idx = found + Math.max(1, needle.length)
  }
  return list
})

watch([query, caseSensitive], () => {
  activeIndex.value = 0
  if (matches.value.length > 0) {
    const [start, end] = matches.value[0]!
    emit('selectRange', start, end)
  }
})

watch(
  () => matches.value.length,
  (len) => {
    if (len === 0) {
      activeIndex.value = 0
    } else if (activeIndex.value >= len) {
      activeIndex.value = 0
    }
  },
)

const step = (delta: 1 | -1) => {
  const len = matches.value.length
  if (len === 0) return
  activeIndex.value = (activeIndex.value + delta + len) % len
  const [start, end] = matches.value[activeIndex.value]!
  emit('selectRange', start, end)
}

const replaceCurrent = () => {
  const len = matches.value.length
  if (len === 0) return
  const idx = Math.min(activeIndex.value, len - 1)
  const [start, end] = matches.value[idx]!
  const next = props.content.slice(0, start) + replacement.value + props.content.slice(end)
  emit('replaceContent', next, start, start + replacement.value.length)
}

const replaceAll = () => {
  const list = matches.value
  if (list.length === 0) return
  let result = ''
  let cursor = 0
  for (const [start, end] of list) {
    result += props.content.slice(cursor, start) + replacement.value
    cursor = end
  }
  result += props.content.slice(cursor)
  emit('replaceContent', result)
}

const onQueryKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Enter') {
    event.preventDefault()
    step(event.shiftKey ? -1 : 1)
  } else if (event.key === 'Escape') {
    event.preventDefault()
    emit('close')
  }
}
</script>

<template>
  <div class="find-bar" role="search" aria-label="章内查找与替换">
    <div class="find-bar__row">
      <button
        class="find-bar__toggle"
        type="button"
        :title="showReplace ? '收起替换' : '展开替换'"
        @click="emit('update:showReplace', !showReplace)"
      >
        <Icon :icon="showReplace ? 'lucide:chevron-down' : 'lucide:chevron-right'" />
      </button>

      <input
        ref="queryEl"
        v-model="query"
        class="find-bar__input"
        type="text"
        placeholder="在当前章查找…"
        @keydown="onQueryKeydown"
      />

      <button
        type="button"
        :class="['find-bar__flag', { 'find-bar__flag--on': caseSensitive }]"
        title="区分大小写"
        :aria-pressed="caseSensitive"
        @click="caseSensitive = !caseSensitive"
      >
        Aa
      </button>

      <span class="find-bar__count">
        <template v-if="!query">0 / 0</template>
        <template v-else-if="matches.length === 0">无匹配</template>
        <template v-else>{{ activeIndex + 1 }} / {{ matches.length }}</template>
      </span>

      <button
        class="find-bar__btn"
        type="button"
        title="上一个 (Shift+Enter)"
        :disabled="matches.length === 0"
        @click="step(-1)"
      >
        <Icon icon="lucide:arrow-up" />
      </button>
      <button
        class="find-bar__btn"
        type="button"
        title="下一个 (Enter)"
        :disabled="matches.length === 0"
        @click="step(1)"
      >
        <Icon icon="lucide:arrow-down" />
      </button>
      <button class="find-bar__btn" type="button" title="关闭 (Esc)" @click="emit('close')">
        <Icon icon="lucide:x" />
      </button>
    </div>

    <div v-if="showReplace" class="find-bar__row find-bar__row--replace">
      <span class="find-bar__indent" aria-hidden="true" />
      <input
        v-model="replacement"
        class="find-bar__input"
        type="text"
        placeholder="替换为…"
        @keydown.enter.prevent="replaceCurrent"
        @keydown.esc.prevent="emit('close')"
      />
      <button
        class="find-bar__text-btn"
        type="button"
        :disabled="matches.length === 0"
        @click="replaceCurrent"
      >
        替换
      </button>
      <button
        class="find-bar__text-btn"
        type="button"
        :disabled="matches.length === 0"
        @click="replaceAll"
      >
        全部替换
      </button>
    </div>
  </div>
</template>

<style scoped lang="scss">
.find-bar {
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
  width: min(26rem, calc(100% - 2rem));
  padding: 0.5rem 0.6rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  box-shadow: var(--shadow-md);
}

.find-bar__row {
  display: flex;
  align-items: center;
  gap: 0.3rem;
}

.find-bar__toggle,
.find-bar__btn {
  display: inline-grid;
  place-items: center;
  width: 1.75rem;
  height: 1.75rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  cursor: pointer;
  flex-shrink: 0;
}

.find-bar__toggle:hover,
.find-bar__btn:hover:not(:disabled) {
  background: var(--color-bg-soft);
  color: var(--color-text-primary);
}

.find-bar__btn:disabled,
.find-bar__text-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.find-bar__toggle svg,
.find-bar__btn svg {
  width: 0.95rem;
  height: 0.95rem;
}

.find-bar__indent {
  width: 1.75rem;
  flex-shrink: 0;
}

.find-bar__input {
  flex: 1;
  min-width: 0;
  padding: 0.32rem 0.55rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  color: var(--color-text-primary);
  font-size: 0.84rem;
}

.find-bar__input:focus {
  outline: none;
  border-color: var(--color-brand);
}

.find-bar__flag {
  padding: 0.22rem 0.4rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 0.74rem;
  font-weight: 700;
  cursor: pointer;
}

.find-bar__flag--on {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.find-bar__count {
  min-width: 3.4rem;
  text-align: center;
  font-size: 0.76rem;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
  white-space: nowrap;
}

.find-bar__text-btn {
  padding: 0.3rem 0.55rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  color: var(--color-text-primary);
  font-size: 0.78rem;
  white-space: nowrap;
  cursor: pointer;
}

.find-bar__text-btn:hover:not(:disabled) {
  border-color: var(--color-brand);
  color: var(--color-brand);
}
</style>
