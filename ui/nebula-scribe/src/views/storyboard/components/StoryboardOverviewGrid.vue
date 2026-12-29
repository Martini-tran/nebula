<script setup lang="ts">
/**
 * 分镜全貌总览墙（Contact Sheet / 导演灯箱视图）：
 * 高密度一屏纵览 15~36 个镜头，支持三档缩略图密度、画幅适配、状态色条与快速精修/放大预览。
 */
import { computed } from 'vue'
import { Icon } from '@iconify/vue'
import { ElTooltip } from 'element-plus'
import { estimateDialogueSeconds, formatShotCode, getSelectedTake } from '../../../api/storyboard'
import type { CharacterVoiceProfile } from '../../../types/casting'
import {
  CAMERA_MOVE_LABEL,
  PLOT_BEAT_LABEL,
  SHOT_SIZE_LABEL,
  SHOT_STATUS_LABEL,
  type PlotBeatType,
  type ShotStatus,
  type StoryboardShot,
} from '../../../types/storyboard'

export type OverviewDensity = 'compact' | 'medium' | 'comfortable'

export interface OverviewShotEntry {
  shot: StoryboardShot
  originalIndex: number
}

const props = defineProps<{
  entries: OverviewShotEntry[]
  selectedShotId: string
  aspectRatio?: string
  density: OverviewDensity
  voices: CharacterVoiceProfile[]
}>()

const emit = defineEmits<{
  select: [shotId: string]
  openInspector: [shotId: string]
  previewImage: [shotId: string]
  refineImage: [shot: StoryboardShot]
}>()

const isLandscape = computed(() => {
  const ratio = props.aspectRatio || '9:16'
  return ratio === '16:9' || ratio === '2.39:1' || ratio === '4:3'
})

const BEAT_TONE: Record<PlotBeatType, string> = {
  hook: 'brand',
  setup: 'info',
  conflict: 'warning',
  twist: 'warning',
  climax: 'danger',
  cliffhanger: 'danger',
}

const STATUS_TONE: Record<ShotStatus, string> = {
  draft: 'muted',
  keyframe_ready: 'warning',
  video_ready: 'brand',
  approved: 'success',
}

const cards = computed(() =>
  props.entries.map(({ shot, originalIndex }) => {
    const take = getSelectedTake(shot)
    const speech = estimateDialogueSeconds(shot, props.voices)
    return {
      shot,
      code: formatShotCode(originalIndex),
      take,
      speech,
      beatTone: BEAT_TONE[shot.beatType],
      statusTone: STATUS_TONE[shot.status],
    }
  }),
)
</script>

<template>
  <div
    :class="[
      'overview-grid',
      `overview-grid--${density}`,
      { 'overview-grid--landscape': isLandscape },
    ]"
    role="list"
    aria-label="分镜全貌总览"
  >
    <article
      v-for="{ shot, code, take, speech, beatTone, statusTone } in cards"
      :key="shot.id"
      role="listitem"
      :class="[
        'ov-card surface',
        `ov-card--status-${statusTone}`,
        { 'ov-card--active': shot.id === selectedShotId },
      ]"
      @click="emit('select', shot.id)"
      @dblclick="emit('openInspector', shot.id)"
    >
      <div
        :class="['ov-card__media', { 'ov-card__media--landscape': isLandscape }]"
        @click.stop="take?.imageUrl ? emit('previewImage', shot.id) : emit('openInspector', shot.id)"
      >
        <img
          v-if="take?.imageUrl"
          :src="take.imageUrl"
          :alt="shot.visualAction || code"
          loading="lazy"
          decoding="async"
        />
        <video
          v-else-if="take?.videoUrl"
          :src="take.videoUrl || undefined"
          muted
          playsinline
          preload="metadata"
        />
        <div v-else class="ov-card__blank">
          <Icon icon="lucide:clapperboard" />
          <span v-if="density !== 'compact'">待生图</span>
        </div>

        <!-- 左上：镜号 + 节拍点 -->
        <div class="ov-card__top-left">
          <span class="ov-pill ov-pill--code">{{ code }}</span>
          <ElTooltip :content="`${PLOT_BEAT_LABEL[shot.beatType]} · 张力 ${shot.tension}/5`" placement="top">
            <span :class="['ov-dot', `ov-dot--${beatTone}`]" />
          </ElTooltip>
        </div>

        <!-- 右上：状态 & 快捷操作 -->
        <div class="ov-card__top-right">
          <span v-if="take?.videoUrl" class="ov-pill ov-pill--video" title="已生成视频">
            <Icon icon="lucide:video" />
          </span>
          <span
            v-if="speech.isOverrun"
            class="ov-pill ov-pill--warn"
            :title="`台词语速偏快：预计 ${speech.estimatedSec}s / 镜长 ${shot.durationSec}s`"
          >
            !
          </span>
        </div>

        <!-- 悬浮操作层 -->
        <div class="ov-card__hover-ops">
          <button
            v-if="take?.imageUrl"
            type="button"
            class="ov-op-btn"
            title="放大预览"
            aria-label="放大预览"
            @click.stop="emit('previewImage', shot.id)"
          >
            <Icon icon="lucide:zoom-in" />
          </button>
          <button
            v-if="take?.imageUrl"
            type="button"
            class="ov-op-btn"
            title="精修改图"
            aria-label="精修改图"
            @click.stop="emit('refineImage', shot)"
          >
            <Icon icon="lucide:wand-sparkles" />
          </button>
          <button
            type="button"
            class="ov-op-btn"
            title="镜头精修 / Takes"
            aria-label="镜头精修"
            @click.stop="emit('openInspector', shot.id)"
          >
            <Icon icon="lucide:sliders-horizontal" />
          </button>
        </div>

        <!-- 底部叠加：时长 / 张力 / 状态 -->
        <div class="ov-card__bottom">
          <span class="ov-meta-chip">{{ shot.durationSec }}s · T{{ shot.tension }}</span>
          <span :class="['ov-status-tag', `ov-status-tag--${statusTone}`]">
            {{ SHOT_STATUS_LABEL[shot.status] }}
          </span>
        </div>
      </div>

      <div class="ov-card__info" @click.stop="emit('openInspector', shot.id)">
        <p class="ov-card__action" :title="shot.visualAction || '点击补充画面描述'">
          {{ shot.visualAction || '待补充画面描述…' }}
        </p>
        <p class="ov-card__sub" :title="shot.dialogue || `${SHOT_SIZE_LABEL[shot.shotSize]} · ${CAMERA_MOVE_LABEL[shot.cameraMove]}`">
          <template v-if="shot.voiceMode !== 'silent' && shot.dialogue">
            “{{ shot.dialogue }}”
          </template>
          <template v-else>
            {{ SHOT_SIZE_LABEL[shot.shotSize] }} · {{ CAMERA_MOVE_LABEL[shot.cameraMove] }}
          </template>
        </p>
      </div>
    </article>
  </div>
</template>

<style scoped lang="scss">
.overview-grid {
  display: grid;
  gap: 0.65rem;
}

.overview-grid--compact {
  grid-template-columns: repeat(auto-fill, minmax(8.25rem, 1fr));
}

.overview-grid--medium {
  grid-template-columns: repeat(auto-fill, minmax(10.5rem, 1fr));
}

.overview-grid--comfortable {
  grid-template-columns: repeat(auto-fill, minmax(13.25rem, 1fr));
}

.overview-grid--landscape.overview-grid--compact {
  grid-template-columns: repeat(auto-fill, minmax(10.5rem, 1fr));
}

.overview-grid--landscape.overview-grid--medium {
  grid-template-columns: repeat(auto-fill, minmax(13.5rem, 1fr));
}

.overview-grid--landscape.overview-grid--comfortable {
  grid-template-columns: repeat(auto-fill, minmax(16.5rem, 1fr));
}

.ov-card {
  position: relative;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-radius: var(--radius-lg);
  cursor: pointer;
  content-visibility: auto;
  contain-intrinsic-size: 160px 260px;
  transition:
    transform 0.15s var(--ease-soft),
    border-color 0.15s var(--ease-soft),
    box-shadow 0.15s var(--ease-soft);
}

.ov-card::before {
  content: '';
  position: absolute;
  inset: 0 0 auto 0;
  height: 2.5px;
  z-index: 4;
  background: var(--color-border-strong);
}

.ov-card--status-warning::before {
  background: var(--color-warning);
}

.ov-card--status-brand::before {
  background: var(--color-brand);
}

.ov-card--status-success::before {
  background: var(--color-success);
}

.ov-card:hover {
  transform: translateY(-2px);
  border-color: color-mix(in srgb, var(--color-brand) 48%, var(--color-border));
  box-shadow: var(--shadow-sm);
}

.ov-card--active {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--color-brand) 22%, transparent);
}

.ov-card__media {
  position: relative;
  aspect-ratio: 9 / 13;
  background: var(--color-bg-soft);
  overflow: hidden;
}

.ov-card__media--landscape {
  aspect-ratio: 16 / 10;
}

.ov-card__media img,
.ov-card__media video {
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center top;
  display: block;
}

.ov-card__blank {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.28rem;
  color: var(--color-text-secondary);
  font-size: 0.72rem;
}

.ov-card__blank svg {
  width: 1.35rem;
  height: 1.35rem;
  opacity: 0.45;
}

.ov-card__top-left {
  position: absolute;
  top: 0.38rem;
  left: 0.38rem;
  z-index: 3;
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
}

.ov-card__top-right {
  position: absolute;
  top: 0.38rem;
  right: 0.38rem;
  z-index: 3;
  display: inline-flex;
  align-items: center;
  gap: 0.22rem;
}

.ov-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 1.2rem;
  padding: 0 0.34rem;
  border-radius: var(--radius-sm);
  font-size: 0.66rem;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  line-height: 1;
}

.ov-pill--code {
  background: color-mix(in srgb, var(--color-text-primary) 76%, transparent);
  color: var(--color-bg-surface);
  backdrop-filter: blur(4px);
}

.ov-pill--video {
  background: var(--color-success);
  color: var(--color-on-brand);
  padding: 0 0.26rem;
}

.ov-pill--video svg {
  width: 0.72rem;
  height: 0.72rem;
}

.ov-pill--warn {
  width: 1.2rem;
  padding: 0;
  border-radius: 999px;
  background: var(--color-danger);
  color: var(--color-on-brand);
}

.ov-dot {
  width: 0.48rem;
  height: 0.48rem;
  border-radius: 999px;
  border: 1.5px solid var(--color-bg-surface);
  background: var(--color-text-secondary);
}

.ov-dot--brand {
  background: var(--color-brand);
}

.ov-dot--info {
  background: var(--color-accent);
}

.ov-dot--warning {
  background: var(--color-warning);
}

.ov-dot--danger {
  background: var(--color-danger);
}

.ov-card__hover-ops {
  position: absolute;
  inset: 0;
  z-index: 3;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.35rem;
  background: color-mix(in srgb, var(--color-text-primary) 42%, transparent);
  opacity: 0;
  transition: opacity 0.15s var(--ease-soft);
}

.ov-card:hover .ov-card__hover-ops,
.ov-card:focus-within .ov-card__hover-ops {
  opacity: 1;
}

.ov-op-btn {
  display: inline-grid;
  place-items: center;
  width: 1.85rem;
  height: 1.85rem;
  border: 1px solid color-mix(in srgb, var(--color-bg-surface) 38%, transparent);
  border-radius: 999px;
  background: color-mix(in srgb, var(--color-bg-surface) 92%, transparent);
  color: var(--color-text-primary);
  cursor: pointer;
  transition:
    transform 0.14s var(--ease-soft),
    background-color 0.14s var(--ease-soft),
    color 0.14s var(--ease-soft);
}

.ov-op-btn svg {
  width: 0.9rem;
  height: 0.9rem;
}

.ov-op-btn:hover {
  background: var(--color-brand);
  border-color: var(--color-brand);
  color: var(--color-on-brand);
  transform: scale(1.06);
}

.ov-card__bottom {
  position: absolute;
  inset: auto 0.35rem 0.35rem 0.35rem;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.25rem;
  pointer-events: none;
}

.ov-meta-chip {
  padding: 0.12rem 0.34rem;
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--color-bg-surface) 88%, transparent);
  backdrop-filter: blur(4px);
  color: var(--color-text-primary);
  font-size: 0.66rem;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.ov-status-tag {
  padding: 0.1rem 0.32rem;
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--color-bg-surface) 90%, transparent);
  backdrop-filter: blur(4px);
  font-size: 0.64rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.ov-status-tag--warning {
  color: var(--color-warning);
}

.ov-status-tag--brand {
  color: var(--color-brand);
}

.ov-status-tag--success {
  color: var(--color-success);
}

.ov-card__info {
  display: flex;
  flex-direction: column;
  gap: 0.18rem;
  padding: 0.42rem 0.5rem 0.48rem;
}

.ov-card__action {
  font-size: 0.75rem;
  font-weight: 500;
  line-height: 1.35;
  color: var(--color-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ov-card__sub {
  font-size: 0.68rem;
  line-height: 1.3;
  color: var(--color-text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
