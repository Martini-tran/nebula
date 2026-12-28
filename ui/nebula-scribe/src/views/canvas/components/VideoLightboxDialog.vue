<script setup lang="ts">
/**
 * 影院级视频灯箱与整集连播播放器：
 * - 单镜审片：高清晰度播放指定镜头的视频片段，支持在同一镜头的多版视频 Take 间切换并设为主版本。
 * - 整集连播：按镜头顺序自动串联播放整集视频，未生成视频的镜头自动按首帧静图定时定格占位并叠加字幕。
 */
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import { ElButton, ElDialog, ElSwitch, ElTag } from 'element-plus'
import { formatShotCode } from '../../../api/storyboard'
import {
  CAMERA_MOVE_LABEL,
  PLOT_BEAT_LABEL,
  SHOT_SIZE_LABEL,
  VOICE_MODE_LABEL,
  type ShotTake,
  type StoryboardEpisode,
  type StoryboardShot,
} from '../../../types/storyboard'
import type { LoreEntry } from '../../../types/lore'
import { getPreferredKeyframeTake, getPreferredVideoTake } from '../types'

const props = defineProps<{
  modelValue: boolean
  episode: StoryboardEpisode | null
  initialShotId: string | null
  initialTakeId?: string | null
  sequenceMode?: boolean
  loreMap: Map<string, LoreEntry>
}>()

const emit = defineEmits<{
  'update:modelValue': [val: boolean]
  selectPrimaryTake: [payload: { shotId: string; takeId: string }]
  openInspector: [shotId: string]
}>()

const currentIndex = ref(0)
const activeTakeId = ref<string | null>(null)
const autoAdvance = ref(true)
const showSubtitles = ref(true)
const stillCountdown = ref(0)
const videoRef = ref<HTMLVideoElement | null>(null)

let stillTimer: number | null = null

const shots = computed<StoryboardShot[]>(() => props.episode?.shots ?? [])

const currentShot = computed<StoryboardShot | null>(() => shots.value[currentIndex.value] ?? null)

const videoTakes = computed<ShotTake[]>(() =>
  (currentShot.value?.takes ?? []).filter((t) => Boolean(t.videoUrl)),
)

const currentVideoTake = computed<ShotTake | null>(() => {
  const shot = currentShot.value
  if (!shot) return null
  if (activeTakeId.value) {
    const matched = shot.takes.find((t) => t.id === activeTakeId.value && t.videoUrl)
    if (matched) return matched
  }
  return getPreferredVideoTake(shot)
})

const currentKeyframeTake = computed<ShotTake | null>(() =>
  currentShot.value ? getPreferredKeyframeTake(currentShot.value) : null,
)

const speakerName = computed(() => {
  const id = currentShot.value?.speakerId
  if (!id) return ''
  return props.loreMap.get(String(id))?.name ?? ''
})

const clearStillTimer = () => {
  if (stillTimer !== null) {
    window.clearInterval(stillTimer)
    stillTimer = null
  }
  stillCountdown.value = 0
}

const syncTakeForCurrentShot = (preferredTakeId?: string | null) => {
  const shot = currentShot.value
  if (!shot) {
    activeTakeId.value = null
    return
  }
  if (preferredTakeId && shot.takes.some((t) => t.id === preferredTakeId && t.videoUrl)) {
    activeTakeId.value = preferredTakeId
    return
  }
  activeTakeId.value = getPreferredVideoTake(shot)?.id ?? null
}

const startStillAutoAdvanceIfNeeded = () => {
  clearStillTimer()
  if (!props.modelValue || !autoAdvance.value) return
  const shot = currentShot.value
  if (!shot || currentVideoTake.value?.videoUrl) return
  // 无视频时，在连播模式下按镜头时长定格（上限 4 秒防止审片等待过久）
  const holdSec = Math.max(2, Math.min(4, Math.round(shot.durationSec || 3)))
  stillCountdown.value = holdSec
  stillTimer = window.setInterval(() => {
    stillCountdown.value -= 1
    if (stillCountdown.value <= 0) {
      clearStillTimer()
      if (currentIndex.value < shots.value.length - 1) {
        goToIndex(currentIndex.value + 1)
      }
    }
  }, 1000)
}

const goToIndex = (nextIdx: number) => {
  if (shots.value.length === 0) return
  const clamped = Math.max(0, Math.min(shots.value.length - 1, nextIdx))
  currentIndex.value = clamped
  syncTakeForCurrentShot(null)
  startStillAutoAdvanceIfNeeded()
}

const onVideoEnded = () => {
  if (!autoAdvance.value) return
  if (currentIndex.value < shots.value.length - 1) {
    goToIndex(currentIndex.value + 1)
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (!open) {
      clearStillTimer()
      videoRef.value?.pause()
      return
    }
    autoAdvance.value = Boolean(props.sequenceMode)
    const idx = props.initialShotId
      ? shots.value.findIndex((s) => s.id === props.initialShotId)
      : 0
    currentIndex.value = idx >= 0 ? idx : 0
    syncTakeForCurrentShot(props.initialTakeId)
    startStillAutoAdvanceIfNeeded()
  },
)

watch(autoAdvance, (val) => {
  if (val) {
    startStillAutoAdvanceIfNeeded()
  } else {
    clearStillTimer()
  }
})

onBeforeUnmount(() => {
  clearStillTimer()
})

const close = () => emit('update:modelValue', false)

const pickTake = (take: ShotTake) => {
  activeTakeId.value = take.id
  clearStillTimer()
}

const setPrimary = () => {
  if (!currentShot.value || !currentVideoTake.value) return
  emit('selectPrimaryTake', {
    shotId: currentShot.value.id,
    takeId: currentVideoTake.value.id,
  })
}
</script>

<template>
  <ElDialog
    :model-value="modelValue"
    width="min(1040px, 94vw)"
    top="4vh"
    :destroy-on-close="false"
    class="video-lightbox-dialog"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <template #header>
      <div class="lb-head">
        <div class="lb-head__left">
          <ElTag v-if="currentShot" size="small" type="primary" effect="dark">
            {{ formatShotCode(currentIndex) }}
          </ElTag>
          <span class="lb-head__title">
            {{ episode ? `第 ${episode.episodeNo} 集 · ${episode.title}` : '成片审片播放器' }}
          </span>
          <ElTag v-if="currentShot" size="small" type="info" effect="plain">
            {{ PLOT_BEAT_LABEL[currentShot.beatType] }} · {{ SHOT_SIZE_LABEL[currentShot.shotSize] }} ·
            {{ CAMERA_MOVE_LABEL[currentShot.cameraMove] }} · {{ currentShot.durationSec }}s
          </ElTag>
        </div>

        <div class="lb-head__controls">
          <label class="lb-toggle">
            <span>字幕</span>
            <ElSwitch v-model="showSubtitles" size="small" />
          </label>
          <label class="lb-toggle">
            <span>自动连播</span>
            <ElSwitch v-model="autoAdvance" size="small" />
          </label>
        </div>
      </div>
    </template>

    <div v-if="currentShot" class="lb-body">
      <div class="lb-stage-wrap">
        <div
          :class="[
            'lb-stage',
            episode?.aspectRatio === '16:9' ? 'lb-stage--wide' : 'lb-stage--vertical',
          ]"
        >
          <video
            v-if="currentVideoTake?.videoUrl"
            ref="videoRef"
            :key="currentVideoTake.videoUrl"
            :src="currentVideoTake.videoUrl"
            :poster="currentVideoTake.imageUrl || currentKeyframeTake?.imageUrl || undefined"
            controls
            autoplay
            playsinline
            class="lb-video"
            @ended="onVideoEnded"
          />
          <template v-else-if="currentKeyframeTake?.imageUrl">
            <img
              :src="currentKeyframeTake.imageUrl"
              :alt="currentShot.visualAction"
              class="lb-still"
            />
            <div class="lb-still-badge">
              <Icon icon="lucide:image" />
              <span>
                首帧定格占位（待出视频）
                <template v-if="stillCountdown > 0">· {{ stillCountdown }}s 后切下一镜</template>
              </span>
            </div>
          </template>
          <div v-else class="lb-empty-stage">
            <Icon icon="lucide:film" />
            <p>该镜头暂未上传首帧或视频</p>
          </div>

          <div
            v-if="showSubtitles && currentShot.dialogue && currentShot.voiceMode !== 'silent'"
            class="lb-subtitle"
          >
            <small>{{ speakerName || '旁白' }} · {{ VOICE_MODE_LABEL[currentShot.voiceMode] }}</small>
            <p>{{ currentShot.dialogue }}</p>
          </div>
        </div>

        <!-- 右侧当前镜详情与多版视频 Take 切换 -->
        <aside class="lb-side">
          <div class="lb-side__section">
            <h4>画面动作</h4>
            <p class="lb-side__desc">{{ currentShot.visualAction || '暂无画面描述' }}</p>
          </div>

          <div v-if="currentShot.dialogue" class="lb-side__section">
            <h4>台词 / 旁白</h4>
            <p class="lb-side__quote">“{{ currentShot.dialogue }}”</p>
          </div>

          <div class="lb-side__section">
            <div class="lb-side__row">
              <h4>本镜视频版本（{{ videoTakes.length }}）</h4>
              <ElButton
                v-if="currentVideoTake && !currentVideoTake.selected"
                type="primary"
                size="small"
                @click="setPrimary"
              >
                设为入片主视频
              </ElButton>
              <ElTag v-else-if="currentVideoTake?.selected" size="small" type="success">
                当前入片
              </ElTag>
            </div>

            <div v-if="videoTakes.length > 0" class="lb-takes">
              <button
                v-for="take in videoTakes"
                :key="take.id"
                type="button"
                :class="['lb-take-btn', { 'lb-take-btn--active': take.id === currentVideoTake?.id }]"
                @click="pickTake(take)"
              >
                <span class="lb-take-btn__name">
                  <Icon icon="lucide:play-circle" />
                  {{ take.label }}
                </span>
                <ElTag v-if="take.selected" size="small" type="success" effect="plain">主版</ElTag>
              </button>
            </div>
            <p v-else class="lb-side__muted">该镜头尚未上传视频 Take，可在画布视频节点上传或贴入链接。</p>
          </div>

          <div class="lb-side__actions">
            <ElButton
              plain
              size="small"
              @click="
                () => {
                  close()
                  if (currentShot) emit('openInspector', currentShot.id)
                }
              "
            >
              <Icon icon="lucide:sliders-horizontal" class="btn-ic" />
              打开右侧详单
            </ElButton>
            <ElButton
              v-if="currentVideoTake?.videoUrl"
              plain
              size="small"
              tag="a"
              :href="currentVideoTake.videoUrl"
              target="_blank"
              rel="noopener"
            >
              <Icon icon="lucide:external-link" class="btn-ic" />
              新窗口打开视频
            </ElButton>
          </div>
        </aside>
      </div>

      <!-- 底部整集镜头跳转轨 -->
      <div class="lb-strip">
        <ElButton
          size="small"
          plain
          :disabled="currentIndex <= 0"
          @click="goToIndex(currentIndex - 1)"
        >
          <Icon icon="lucide:chevron-left" />
        </ElButton>

        <div class="lb-strip__list">
          <button
            v-for="(shot, idx) in shots"
            :key="shot.id"
            type="button"
            :class="[
              'lb-pill',
              {
                'lb-pill--active': idx === currentIndex,
                'lb-pill--video': Boolean(getPreferredVideoTake(shot)?.videoUrl),
              },
            ]"
            @click="goToIndex(idx)"
          >
            <span class="lb-pill__code">{{ formatShotCode(idx) }}</span>
            <Icon
              :icon="getPreferredVideoTake(shot)?.videoUrl ? 'lucide:film' : 'lucide:image'"
              class="lb-pill__ic"
            />
            <span class="lb-pill__dur">{{ shot.durationSec }}s</span>
          </button>
        </div>

        <ElButton
          size="small"
          plain
          :disabled="currentIndex >= shots.length - 1"
          @click="goToIndex(currentIndex + 1)"
        >
          <Icon icon="lucide:chevron-right" />
        </ElButton>
      </div>
    </div>
  </ElDialog>
</template>

<style scoped lang="scss">
.lb-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
  padding-right: 1.5rem;
}

.lb-head__left {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.lb-head__title {
  font-weight: 600;
  font-size: 0.96rem;
  color: var(--color-text-primary);
}

.lb-head__controls {
  display: flex;
  align-items: center;
  gap: 1rem;
}

.lb-toggle {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.lb-body {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.lb-stage-wrap {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 290px;
  gap: 1rem;
  align-items: stretch;
}

.lb-stage {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--color-bg-elevated);
  border-radius: var(--radius-md);
  overflow: hidden;
  border: 1px solid var(--color-border);
  min-height: 460px;
  max-height: 68vh;
}

.lb-stage--vertical .lb-video,
.lb-stage--vertical .lb-still {
  height: 100%;
  max-height: 66vh;
  width: auto;
  max-width: 100%;
  object-fit: contain;
}

.lb-stage--wide .lb-video,
.lb-stage--wide .lb-still {
  width: 100%;
  height: auto;
  max-height: 66vh;
  object-fit: contain;
}

.lb-still-badge {
  position: absolute;
  top: 0.75rem;
  left: 0.75rem;
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.28rem 0.6rem;
  border-radius: var(--radius-pill);
  background: color-mix(in srgb, var(--color-bg-elevated) 82%, transparent);
  color: var(--color-on-brand);
  font-size: 0.76rem;
  backdrop-filter: blur(8px);
}

.lb-empty-stage {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.5rem;
  color: var(--color-text-secondary);
  font-size: 0.88rem;
}

.lb-empty-stage svg {
  width: 2rem;
  height: 2rem;
}

.lb-subtitle {
  position: absolute;
  left: 1rem;
  right: 1rem;
  bottom: 3.4rem;
  padding: 0.55rem 0.8rem;
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--color-bg-elevated) 78%, transparent);
  color: var(--color-on-brand);
  text-align: center;
  pointer-events: none;
  backdrop-filter: blur(6px);
}

.lb-subtitle small {
  display: block;
  font-size: 0.72rem;
  opacity: 0.8;
  margin-bottom: 0.15rem;
}

.lb-subtitle p {
  margin: 0;
  font-size: 0.94rem;
  line-height: 1.45;
}

.lb-side {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
  padding: 0.85rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  overflow-y: auto;
  max-height: 68vh;
}

.lb-side__section h4 {
  margin: 0 0 0.35rem;
  font-size: 0.8rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.lb-side__desc,
.lb-side__quote {
  margin: 0;
  font-size: 0.86rem;
  line-height: 1.55;
  color: var(--color-text-primary);
}

.lb-side__quote {
  padding: 0.5rem 0.65rem;
  border-left: 2px solid var(--color-brand);
  background: var(--color-bg-surface);
  border-radius: 0 var(--radius-sm) var(--radius-sm) 0;
}

.lb-side__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.4rem;
}

.lb-side__row h4 {
  margin: 0;
}

.lb-side__muted {
  margin: 0;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
  line-height: 1.45;
}

.lb-takes {
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
}

.lb-take-btn {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.45rem;
  width: 100%;
  padding: 0.5rem 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  font-size: 0.82rem;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease;
}

.lb-take-btn:hover {
  border-color: var(--color-brand);
}

.lb-take-btn--active {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
}

.lb-take-btn__name {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lb-side__actions {
  margin-top: auto;
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  padding-top: 0.6rem;
  border-top: 1px solid var(--color-border);
}

.btn-ic {
  margin-right: 0.3rem;
}

.lb-strip {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.lb-strip__list {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 0.4rem;
  overflow-x: auto;
  padding: 0.2rem 0.1rem;
}

.lb-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  flex-shrink: 0;
  padding: 0.35rem 0.6rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  color: var(--color-text-secondary);
  font-size: 0.78rem;
  cursor: pointer;
  transition: border-color 0.15s ease, color 0.15s ease, background-color 0.15s ease;
}

.lb-pill--video {
  border-color: color-mix(in srgb, var(--color-success) 45%, var(--color-border));
  color: var(--color-text-primary);
}

.lb-pill--active {
  border-color: var(--color-brand);
  background: var(--color-brand);
  color: var(--color-on-brand);
}

.lb-pill__code {
  font-weight: 600;
}

.lb-pill__ic {
  width: 0.85rem;
  height: 0.85rem;
}

.lb-pill__dur {
  opacity: 0.82;
}

@media (max-width: 860px) {
  .lb-stage-wrap {
    grid-template-columns: 1fr;
  }

  .lb-stage {
    min-height: 300px;
  }
}
</style>
