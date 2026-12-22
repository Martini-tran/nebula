<script setup lang="ts">
import { computed } from 'vue'
import { Icon } from '@iconify/vue'
import { useThemeStore } from '../stores/theme'
import { THEME_PRESETS, getThemePreset } from '../utils/theme'

const themeStore = useThemeStore()

const current = computed(() => getThemePreset(themeStore.currentTheme))

const cycle = () => {
  const index = THEME_PRESETS.findIndex((item) => item.id === themeStore.currentTheme)
  const next = THEME_PRESETS[(index + 1) % THEME_PRESETS.length]!
  themeStore.apply(next.id)
}
</script>

<template>
  <button
    type="button"
    class="theme-toggle"
    :title="`当前：${current.label}主题，点击切换`"
    :aria-label="`切换主题，当前为${current.label}`"
    @click="cycle"
  >
    <Icon :icon="current.icon" class="theme-toggle__icon" />
  </button>
</template>

<style scoped lang="scss">
.theme-toggle {
  display: inline-grid;
  place-items: center;
  width: 2.25rem;
  height: 2.25rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-secondary);
  box-shadow:
    inset 0 1px 0 var(--color-surface-highlight),
    var(--shadow-xs);
  cursor: pointer;
  transition:
    border-color 0.2s var(--ease-soft),
    color 0.2s var(--ease-soft),
    background-color 0.2s var(--ease-soft),
    transform 0.18s var(--ease-soft);
}

.theme-toggle:hover {
  border-color: color-mix(in srgb, var(--color-brand) 45%, var(--color-border));
  background: color-mix(in srgb, var(--color-brand-soft) 45%, var(--color-bg-surface));
  color: var(--color-brand);
  transform: translateY(-1px);
}

.theme-toggle__icon {
  width: 1.05rem;
  height: 1.05rem;
}
</style>
