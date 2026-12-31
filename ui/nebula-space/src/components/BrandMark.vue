<script setup lang="ts">
/**
 * Space 品牌标识：建筑感圆角墨黑方块 + 几何书签切口 + 钴蓝锚点。
 */
withDefaults(defineProps<{ size?: number }>(), { size: 30 })
</script>

<template>
  <svg :width="size" :height="size" viewBox="0 0 64 64" role="img" aria-label="Space logo" class="brand-mark">
    <rect x="2" y="2" width="60" height="60" rx="16" fill="var(--color-ink)" />
    <path d="M22 15h20a2 2 0 0 1 2 2v32l-12-7.5L20 49V17a2 2 0 0 1 2-2z" fill="var(--color-on-ink)" />
    <circle cx="32" cy="27" r="4.5" fill="var(--color-brand)" />
  </svg>
</template>

<style scoped>
.brand-mark {
  display: block;
  flex: none;
}
</style>
