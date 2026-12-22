<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { ElButton, ElCheckbox, ElSegmented } from 'element-plus'
import { useThemeStore } from '../../../stores/theme'
import { THEME_PRESETS, type ThemeMode } from '../../../utils/theme'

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

const themeOptions = THEME_PRESETS.map((item) => ({ label: item.label, value: item.id }))
const fontFamilyOptions = [
  { label: '宋体（衬线）', value: 'serif' },
  { label: '黑体（无衬线）', value: 'sans' },
]
const fontSizeOptions = [15, 17, 19, 21].map((n) => ({ label: String(n), value: n }))
const lineHeightOptions = [
  { label: '紧凑', value: 1.75 },
  { label: '舒适', value: 2.0 },
  { label: '宽松', value: 2.25 },
]
const measureOptions = [
  { label: '窄栏', value: 'narrow' },
  { label: '标准', value: 'medium' },
  { label: '宽栏', value: 'wide' },
]
const dailyGoalOptions = [1000, 2000, 3000, 4000, 5000].map((g) => ({ label: `${g / 1000}k`, value: g }))

const patch = (partial: Partial<EditorPrefs>) => {
  emit('update:prefs', { ...props.prefs, ...partial })
}
</script>

<template>
  <div class="prefs-pop" role="dialog" aria-label="排版与写作设置">
    <section class="prefs-group">
      <span class="prefs-label">外观主题</span>
      <ElSegmented
        :model-value="themeStore.currentTheme"
        :options="themeOptions"
        size="small"
        block
        @update:model-value="(val) => themeStore.apply(val as ThemeMode)"
      />
    </section>

    <section class="prefs-group">
      <span class="prefs-label">正文字体</span>
      <ElSegmented
        :model-value="prefs.fontFamily"
        :options="fontFamilyOptions"
        size="small"
        block
        @update:model-value="(val) => patch({ fontFamily: val as EditorPrefs['fontFamily'] })"
      />
    </section>

    <section class="prefs-group">
      <span class="prefs-label">字号 · {{ prefs.fontSize }}px</span>
      <ElSegmented
        :model-value="prefs.fontSize"
        :options="fontSizeOptions"
        size="small"
        block
        @update:model-value="(val) => patch({ fontSize: Number(val) })"
      />
    </section>

    <section class="prefs-group">
      <span class="prefs-label">行距</span>
      <ElSegmented
        :model-value="prefs.lineHeight"
        :options="lineHeightOptions"
        size="small"
        block
        @update:model-value="(val) => patch({ lineHeight: Number(val) })"
      />
    </section>

    <section class="prefs-group">
      <span class="prefs-label">稿纸宽度</span>
      <ElSegmented
        :model-value="prefs.measure"
        :options="measureOptions"
        size="small"
        block
        @update:model-value="(val) => patch({ measure: val as EditorPrefs['measure'] })"
      />
    </section>

    <section class="prefs-group">
      <span class="prefs-label">今日码字目标</span>
      <ElSegmented
        :model-value="prefs.dailyGoal"
        :options="dailyGoalOptions"
        size="small"
        block
        @update:model-value="(val) => patch({ dailyGoal: Number(val) })"
      />
    </section>

    <section class="prefs-group">
      <ElCheckbox
        :model-value="prefs.indentParagraph"
        @update:model-value="(val) => patch({ indentParagraph: Boolean(val) })"
      >
        一键排版时自动段首缩进两格
      </ElCheckbox>
    </section>

    <div class="prefs-foot">
      <ElButton class="prefs-format-btn" @click="emit('formatContent')">
        <Icon icon="lucide:sparkles" class="prefs-format-btn__icon" />
        一键整理本章排版
      </ElButton>
    </div>
  </div>
</template>

<style scoped lang="scss">
.prefs-pop {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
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

.prefs-foot {
  padding-top: 0.55rem;
  border-top: 1px solid var(--color-border);
}

.prefs-format-btn {
  width: 100%;
}

.prefs-format-btn__icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.35rem;
}
</style>
