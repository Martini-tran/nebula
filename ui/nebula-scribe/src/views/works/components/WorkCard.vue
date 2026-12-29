<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElTag } from 'element-plus'
import { formatCount, formatRelative } from '../../../utils/format'
import {
  resolveWorkModules,
  resolveWorkType,
  WORK_STATUS_LABEL,
  WORK_TYPE_SHORT_LABEL,
  type WorkListItem,
} from '../../../types/work'

export interface WorkDramaStats {
  castingGroupCount: number
  episodeCount: number
  shotCount: number
  publishedCount: number
}

const props = defineProps<{
  work: WorkListItem
  dramaStats?: WorkDramaStats | null
}>()

const router = useRouter()

const progress = computed(() => {
  const target = props.work.targetWordCount
  if (!target || target <= 0) return null
  return Math.min(1, props.work.wordCount / target)
})

const workType = computed(() => resolveWorkType(props.work))
const modules = computed(() => resolveWorkModules(props.work))
const hasCasting = computed(() => modules.value.includes('casting'))
const hasStoryboard = computed(() => modules.value.includes('storyboard'))
const hasEpisodes = computed(() => modules.value.includes('episodes'))
const hasEditor = computed(() => modules.value.includes('editor'))

const typeTagEffect = computed<'primary' | 'success' | 'warning' | 'info'>(() => {
  switch (workType.value) {
    case 'short_drama':
      return 'warning'
    case 'script':
      return 'success'
    case 'world_ip':
      return 'info'
    default:
      return 'primary'
  }
})

const statusTone = computed(() => {
  switch (props.work.status) {
    case 'serializing':
      return 'tag--brand'
    case 'finished':
      return 'tag--accent'
    default:
      return ''
  }
})
</script>

<template>
  <article class="work surface" @click="router.push(`/works/${work.id}`)">
    <header class="work__head">
      <h3 class="work__title">{{ work.title }}</h3>
      <div class="work__badges">
        <ElTag :type="typeTagEffect" size="small" effect="plain">
          {{ WORK_TYPE_SHORT_LABEL[workType] }}
        </ElTag>
        <span class="tag" :class="statusTone">{{ WORK_STATUS_LABEL[work.status] }}</span>
      </div>
    </header>

    <p class="work__summary">{{ work.summary || '还没有写简介。' }}</p>

    <div class="work__tags">
      <span v-if="work.genre" class="tag">{{ work.genre }}</span>
      <span v-for="tag in work.tags ?? []" :key="tag" class="tag">{{ tag }}</span>
    </div>

    <div v-if="progress !== null" class="work__progress" :title="`目标 ${formatCount(work.targetWordCount)} 字`">
      <div class="work__progress-bar">
        <span :style="{ width: `${progress * 100}%` }" />
      </div>
      <span class="work__progress-text">{{ Math.round(progress * 100) }}%</span>
    </div>

    <div v-if="dramaStats && (hasCasting || hasStoryboard || hasEpisodes)" class="work__drama" aria-label="制片进度">
      <button
        v-if="hasCasting"
        type="button"
        class="drama-pill"
        @click.stop="router.push({ name: 'casting', query: { workId: String(work.id) } })"
      >
        <Icon icon="lucide:clapperboard" />
        定妆 {{ dramaStats.castingGroupCount }} 组
      </button>
      <button
        v-if="hasStoryboard"
        type="button"
        class="drama-pill"
        @click.stop="router.push({ name: 'storyboard', query: { workId: String(work.id) } })"
      >
        <Icon icon="lucide:film" />
        分镜 {{ dramaStats.episodeCount }} 集·{{ dramaStats.shotCount }} 镜
      </button>
      <button
        v-if="hasEpisodes"
        type="button"
        class="drama-pill drama-pill--pub"
        @click.stop="router.push({ name: 'episodes', query: { workId: String(work.id) } })"
      >
        <Icon icon="lucide:tv" />
        上线 {{ dramaStats.publishedCount }}/{{ dramaStats.episodeCount }}
      </button>
    </div>

    <footer class="work__meta">
      <span><Icon icon="lucide:file-text" />{{ formatCount(work.wordCount) }} 字</span>
      <span><Icon icon="lucide:list" />{{ work.chapterCount }} {{ workType === 'short_drama' ? '集' : '章' }}</span>
      <span><Icon icon="lucide:clock" />{{ formatRelative(work.updateTime) }}</span>
    </footer>

    <button
      class="btn btn--primary work__cta"
      type="button"
      @click.stop="router.push(hasEditor ? `/editor/${work.id}` : `/works/${work.id}`)"
    >
      <Icon :icon="hasEditor ? 'lucide:pen-line' : 'lucide:book-marked'" />
      {{ hasEditor ? (workType === 'short_drama' || workType === 'script' ? '写剧本' : '继续写') : '管理设定' }}
    </button>
  </article>
</template>

<style scoped lang="scss">
.work {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 0.78rem;
  padding: 1.35rem 1.4rem;
  overflow: hidden;
  cursor: pointer;
  transition:
    transform 0.24s var(--ease-soft),
    box-shadow 0.24s var(--ease-soft),
    border-color 0.24s var(--ease-soft);
}

.work::before {
  content: '';
  position: absolute;
  inset: 0 auto 0 0;
  width: 3px;
  background: var(--color-brand);
  opacity: 0;
  transition: opacity 0.22s var(--ease-soft);
}

.work:hover {
  transform: translateY(-3px);
  border-color: color-mix(in srgb, var(--color-brand) 40%, var(--color-border));
  box-shadow:
    inset 0 1px 0 var(--color-surface-highlight),
    var(--shadow-md);
}

.work:hover::before {
  opacity: 1;
}

.work:hover .work__cta {
  opacity: 1;
}

.work__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.75rem;
}

.work__badges {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  flex-shrink: 0;
}

.work__title {
  font-family: var(--font-serif);
  font-size: 1.18rem;
  font-weight: 700;
  line-height: 1.35;
  letter-spacing: -0.01em;
}

.work__summary {
  font-size: 0.92rem;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.work__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.work__progress {
  display: flex;
  align-items: center;
  gap: 0.6rem;
}

.work__progress-bar {
  flex: 1;
  height: 0.35rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  overflow: hidden;
}

.work__progress-bar span {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--color-brand);
}

.work__progress-text {
  font-size: 0.75rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.work__drama {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
  padding-top: 0.2rem;
}

.drama-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.18rem 0.48rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  color: var(--color-text-secondary);
  font-size: 0.72rem;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  cursor: pointer;
  transition:
    border-color 0.14s var(--ease-soft),
    color 0.14s var(--ease-soft),
    background-color 0.14s var(--ease-soft);
}

.drama-pill svg {
  width: 0.75rem;
  height: 0.75rem;
}

.drama-pill:hover {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.drama-pill--pub:hover {
  border-color: var(--color-accent);
  background: var(--color-accent-soft);
  color: var(--color-accent-text);
}

.work__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 0.9rem;
  margin-top: auto;
  padding-top: 0.35rem;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.work__meta span {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
}

.work__meta svg {
  width: 0.9rem;
  height: 0.9rem;
}

.work__cta {
  margin-top: 0.3rem;
  opacity: 0;
  transition: opacity 0.2s ease;
}

.work__cta svg {
  width: 1rem;
  height: 1rem;
}

/* 触屏设备没有 hover，操作按钮常驻 */
@media (hover: none) {
  .work__cta {
    opacity: 1;
  }
}
</style>
