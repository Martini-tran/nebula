<script setup lang="ts">
/**
 * 今天收藏 Bento 模块：展示当日新增的书签，按域名生成稳定的色标徽章，一键打开原链接。
 */
import { Icon } from '@iconify/vue'
import { hmOf } from '../../../utils/date'
import type { Bookmark } from '../../../types/space'

defineProps<{
  bookmarks: Bookmark[]
}>()

const BADGE_TONES = [
  { bg: '#ebf2ff', fg: '#1d4ed8' },
  { bg: '#e6f5f3', fg: '#0f766e' },
  { bg: '#fef3e2', fg: '#b45309' },
  { bg: '#f3ebff', fg: '#6d28d9' },
  { bg: '#fcecf1', fg: '#be185d' },
  { bg: '#eaf6ee', fg: '#15803d' },
]

const hostOf = (b: Bookmark) => {
  if (b.domain) return b.domain.replace(/^www\./, '')
  try {
    return new URL(b.url).hostname.replace(/^www\./, '')
  } catch {
    return ''
  }
}

const toneOf = (seed: string) => {
  let hash = 0
  for (let i = 0; i < seed.length; i++) hash = (hash * 31 + seed.charCodeAt(i)) >>> 0
  return BADGE_TONES[hash % BADGE_TONES.length]!
}
</script>

<template>
  <section class="tile surface">
    <header class="tile__head">
      <div class="tile__title-wrap">
        <h2><Icon icon="lucide:bookmark" />今天收藏</h2>
        <span class="tile__count">{{ bookmarks.length }}</span>
      </div>
      <router-link class="tile__more" to="/bookmarks">
        <span>书签库</span>
        <Icon icon="lucide:arrow-up-right" />
      </router-link>
    </header>

    <div class="tile__body">
      <div v-if="!bookmarks.length" class="empty">
        <p>今天还没有收藏。随时按 <kbd>Ctrl</kbd> <kbd>Shift</kbd> <kbd>Space</kbd> 粘贴网址即可快速收进书签。</p>
      </div>

      <ul v-else class="bms">
        <li v-for="b in bookmarks" :key="b.id">
          <a :href="b.url" target="_blank" rel="noopener noreferrer" class="bm">
            <span
              class="bm__ico"
              :style="{
                background: toneOf(hostOf(b) || b.title).bg,
                color: toneOf(hostOf(b) || b.title).fg,
              }"
            >
              {{ (b.title || hostOf(b) || '?').charAt(0).toUpperCase() }}
            </span>

            <span class="bm__info">
              <strong class="bm__title">{{ b.title }}</strong>
              <small v-if="hostOf(b)" class="bm__host">{{ hostOf(b) }}</small>
            </span>

            <span class="bm__right">
              <time v-if="b.createTime" class="bm__time">{{ hmOf(b.createTime) }}</time>
              <Icon icon="lucide:external-link" class="bm__ext" />
            </span>
          </a>
        </li>
      </ul>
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

.tile__body {
  padding: 0.65rem 0.85rem 0.85rem;
}

.empty {
  padding: 0.9rem 0.85rem;
  border: 1px dashed var(--color-border-strong);
  border-radius: var(--radius-lg);
  font-size: 0.82rem;
  line-height: 1.7;
  color: var(--color-text-secondary);
}

.bms {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.bm {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  padding: 0.5rem 0.55rem;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  transition:
    background 0.14s ease,
    border-color 0.14s ease;
}

.bm:hover {
  background: var(--color-bg-canvas);
  border-color: var(--color-border);
}

.bm__ico {
  display: grid;
  place-items: center;
  flex: none;
  width: 2rem;
  height: 2rem;
  border-radius: var(--radius-md);
  font-size: 0.8rem;
  font-weight: 800;
}

.bm__info {
  display: flex;
  flex-direction: column;
  min-width: 0;
  flex: 1;
}

.bm__title {
  font-size: 0.86rem;
  font-weight: 600;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bm:hover .bm__title {
  color: var(--color-brand);
}

.bm__host {
  font-size: 0.74rem;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bm__right {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  flex: none;
  color: var(--color-text-secondary);
}

.bm__time {
  font-family: var(--font-mono);
  font-size: 0.74rem;
  font-variant-numeric: tabular-nums;
}

.bm__ext {
  width: 0.82rem;
  height: 0.82rem;
  opacity: 0;
  transition: opacity 0.14s ease;
}

.bm:hover .bm__ext {
  opacity: 1;
  color: var(--color-brand);
}
</style>
