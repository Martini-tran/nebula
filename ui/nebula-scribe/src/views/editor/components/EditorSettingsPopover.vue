<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { useThemeStore } from '../../../stores/theme'
import { THEME_PRESETS } from '../../../utils/theme'

export interface EditorPrefs {
  fontFamily: 'serif' | 'sans'
  fontSize: number
  lineHeight: number
  measure: 'narrow' | 'medium' | 'wide'
  indentParagraph: boolean
  dailyGoal: number
}

const props = defineProps<{
  prefs: EditorPrefs
}>()

const emit = defineEmits<{
  'update:prefs': [value: EditorPrefs]
  /** 一键整理正文排版（去行尾空格、规范空行、可选首行缩进） */
  formatContent: []
}>()

const themeStore = useThemeStore()

const FONT_SIZES = [15, 17, 19, 21]
const LINE_HEIGHTS = [
  { value: 1.75, label: '紧凑' },
  { value: 2.0, label: '舒适' },
  { value: 2.25, label: '宽松' },
]
const MEASURES: Array<{ value: EditorPrefs['measure']; label: string }> = [
  { value: 'narrow', label: '窄栏' },
  { value: 'medium', label: '标准' },
  { value: 'wide', label: '宽栏' },
]
const DAILY_GOALS = [1000, 2000, 3000, 4000, 5000]

const patch = (partial: Partial<EditorPrefs>) => {
  emit('update:prefs', { ...props.prefs, ...partial })
}
</script>

<template>
  <div class="prefs-pop ui-popover" role="dialog" aria-label="排版与写作设置">
    <section class="prefs-group">
      <span class="prefs-label">外观主题</span>
      <div class="ui-seg">
        <button
          v-for="item in THEME_PRESETS"
          :key="item.id"
          type="button"
          :class="['ui-seg__btn', { 'ui-seg__btn--on': themeStore.currentTheme === item.id }]"
          @click="themeStore.apply(item.id)"
        >
          <Icon :icon="item.icon" />
          {{ item.label }}
        </button>
      </div>
    </section>

    <section class="prefs-group">
      <span class="prefs-label">正文字体</span>
      <div class="ui-seg">
        <button
          type="button"
          :class="['ui-seg__btn', { 'ui-seg__btn--on': prefs.fontFamily === 'serif' }]"
          @click="patch({ fontFamily: 'serif' })"
        >
          宋体（衬线）
        </button>
        <button
          type="button"
          :class="['ui-seg__btn', { 'ui-seg__btn--on': prefs.fontFamily === 'sans' }]"
          @click="patch({ fontFamily: 'sans' })"
        >
          黑体（无衬线）
        </button>
      </div>
    </section>

    <section class="prefs-group">
      <span class="prefs-label">字号 · {{ prefs.fontSize }}px</span>
      <div class="ui-seg">
        <button
          v-for="size in FONT_SIZES"
          :key="size"
          type="button"
          :class="['ui-seg__btn', { 'ui-seg__btn--on': prefs.fontSize === size }]"
          @click="patch({ fontSize: size })"
        >
          {{ size }}
        </button>
      </div>
    </section>

    <section class="prefs-group">
      <span class="prefs-label">行距</span>
      <div class="ui-seg">
        <button
          v-for="item in LINE_HEIGHTS"
          :key="item.value"
          type="button"
          :class="['ui-seg__btn', { 'ui-seg__btn--on': prefs.lineHeight === item.value }]"
          @click="patch({ lineHeight: item.value })"
        >
          {{ item.label }}
        </button>
      </div>
    </section>

    <section class="prefs-group">
      <span class="prefs-label">稿纸宽度</span>
      <div class="ui-seg">
        <button
          v-for="item in MEASURES"
          :key="item.value"
          type="button"
          :class="['ui-seg__btn', { 'ui-seg__btn--on': prefs.measure === item.value }]"
          @click="patch({ measure: item.value })"
        >
          {{ item.label }}
        </button>
      </div>
    </section>

    <section class="prefs-group">
      <span class="prefs-label">今日码字目标</span>
      <div class="ui-seg">
        <button
          v-for="goal in DAILY_GOALS"
          :key="goal"
          type="button"
          :class="['ui-seg__btn', { 'ui-seg__btn--on': prefs.dailyGoal === goal }]"
          @click="patch({ dailyGoal: goal })"
        >
          {{ goal / 1000 }}k
        </button>
      </div>
    </section>

    <section class="prefs-group prefs-group--row">
      <label class="prefs-check">
        <input
          type="checkbox"
          :checked="prefs.indentParagraph"
          @change="patch({ indentParagraph: ($event.target as HTMLInputElement).checked })"
        />
        <span>一键排版时自动段首缩进两格</span>
      </label>
    </section>

    <div class="prefs-foot">
      <button class="btn btn--ghost prefs-format-btn" type="button" @click="emit('formatContent')">
        <Icon icon="lucide:sparkles" />
        一键整理本章排版
      </button>
    </div>
  </div>
</template>

<style scoped lang="scss">
.prefs-pop {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
  width: 18.5rem;
  padding: 0.95rem 1rem;
}

.prefs-group {
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
}

.prefs-label {
  font-size: 0.76rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.prefs-check {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
  cursor: pointer;
}

.prefs-check input {
  accent-color: var(--color-brand);
}

.prefs-foot {
  padding-top: 0.55rem;
  border-top: 1px solid var(--color-border);
}

.prefs-format-btn {
  width: 100%;
  justify-content: center;
  padding: 0.45rem 0.75rem;
  font-size: 0.82rem;
}

.prefs-format-btn svg {
  width: 0.95rem;
  height: 0.95rem;
}
</style>
