<script setup lang="ts">
/**
 * 整集视频播放与成片管理弹窗（/episodes 与 /storyboard 通用）：
 * - 整集成片模式：直接播放已上传/绑定的完整 MP4 成片，支持下载与替换；
 * - 分镜连播模式：按镜头顺序无缝串联播放各镜头视频片段（无视频镜头按首帧静图定格占位并叠字幕），
 *   底部提供可点击的分镜进度条，随时查看整集连贯观感。
 */
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import { ElButton, ElDialog, ElMessage, ElSegmented, ElSwitch, ElTag } from 'element-plus'
import { formatShotCode, saveEpisodeFinalVideo } from '../../../api/storyboard'
import { uploadScribeMedia } from '../../../api/media'
import { toDisplayMediaUrl } from '../../../utils/mediaUrl'
import type { EntityId } from '../../../types/work'
import type { ShotTake, StoryboardEpisode, StoryboardShot } from '../../../types/storyboard'

const props = defineProps<{
  open: boolean
  workId: EntityId
  episode: StoryboardEpisode | null
}>()

const emit = defineEmits<{
  'update:open': [val: boolean]
  updated: [episode: StoryboardEpisode]
  openCanvas: [episodeId: string]
}>()

const visible = computed({
  get: () => props.open,
  set: (val: boolean) => emit('update:open', val),
})

type PlayerMode = 'final' | 'sequence'
const mode = ref<PlayerMode>('sequence')
const currentIndex = ref(0)
const autoAdvance = ref(true)
const showSubtitles = ref(true)
const stillCountdown = ref(0)
const uploading = ref(false)
const fileInputRef = ref<HTMLInputElement | null>(null)

const resolveUrl = (url?: string | null) => (url ? toDisplayMediaUrl(url) : '')

let stillTimer: number | null = null

const shots = computed<StoryboardShot[]>(() => props.episode?.shots ?? [])
const currentShot = computed<StoryboardShot | null>(() => shots.value[currentIndex.value] ?? null)

const hasFinalVideo = computed(() => Boolean(props.episode?.finalVideoUrl))
const resolvedFinalVideoUrl = computed(() => resolveUrl(props.episode?.finalVideoUrl))

const modeOptions = computed(() => [
  { label: hasFinalVideo.value ? '完整成片 MP4' : '完整成片（未上传）', value: 'final' as PlayerMode },
  { label: `分镜连播（${shots.value.length} 镜）`, value: 'sequence' as PlayerMode },
])

const preferredVideoTake = (shot: StoryboardShot | null): ShotTake | null => {
  if (!shot) return null
  const takes = shot.takes ?? []
  return takes.find((t) => t.selected && t.videoUrl) ?? takes.find((t) => Boolean(t.videoUrl)) ?? null
}

const preferredKeyframeTake = (shot: StoryboardShot | null): ShotTake | null => {
  if (!shot) return null
  const takes = shot.takes ?? []
  return takes.find((t) => t.selected && t.imageUrl) ?? takes.find((t) => Boolean(t.imageUrl)) ?? null
}

const videoReadyCount = computed(() => shots.value.filter((s) => Boolean(preferredVideoTake(s)?.videoUrl)).length)
const currentVideoUrl = computed(() => resolveUrl(preferredVideoTake(currentShot.value)?.videoUrl))
const currentKeyframeUrl = computed(() => resolveUrl(preferredKeyframeTake(currentShot.value)?.imageUrl))

const clearStillTimer = () => {
  if (stillTimer !== null) {
    window.clearInterval(stillTimer)
    stillTimer = null
  }
  stillCountdown.value = 0
}

const goNextShot = () => {
  if (currentIndex.value < shots.value.length - 1) {
    currentIndex.value += 1
  } else {
    clearStillTimer()
  }
}

const goPrevShot = () => {
  if (currentIndex.value > 0) {
    currentIndex.value -= 1
  }
}

const startStillTimerIfNeeded = () => {
  clearStillTimer()
  if (!props.open || mode.value !== 'sequence' || !autoAdvance.value) return
  const shot = currentShot.value
  if (!shot || currentVideoUrl.value) return
  const sec = Math.max(2, Math.min(shot.durationSec || 4, 12))
  stillCountdown.value = sec
  stillTimer = window.setInterval(() => {
    stillCountdown.value -= 1
    if (stillCountdown.value <= 0) {
      clearStillTimer()
      goNextShot()
    }
  }, 1000)
}

watch(
  () => [props.open, props.episode?.id],
  ([open]) => {
    clearStillTimer()
    if (open) {
      currentIndex.value = 0
      mode.value = hasFinalVideo.value ? 'final' : 'sequence'
      startStillTimerIfNeeded()
    }
  },
)

watch([mode, currentIndex, autoAdvance], () => {
  startStillTimerIfNeeded()
})

onBeforeUnmount(clearStillTimer)

const onSeqVideoEnded = () => {
  if (autoAdvance.value) {
    goNextShot()
  }
}

const triggerUpload = () => {
  fileInputRef.value?.click()
}

const onFileSelected = async (e: Event) => {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || !props.episode) return

  uploading.value = true
  try {
    const uploaded = await uploadScribeMedia(file, { workId: String(props.workId), category: 'video' })
    const totalSec = shots.value.reduce((sum, s) => sum + (s.durationSec || 0), 0)
    const updated = await saveEpisodeFinalVideo(
      props.workId,
      props.episode.id,
      uploaded.url,
      totalSec > 0 ? totalSec : undefined,
    )
    emit('updated', updated)
    mode.value = 'final'
    ElMessage.success('整集成片上传成功')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '上传整集成片失败')
  } finally {
    uploading.value = false
  }
}

const clearFinalVideo = async () => {
  if (!props.episode) return
  uploading.value = true
  try {
    const updated = await saveEpisodeFinalVideo(props.workId, props.episode.id, null)
    emit('updated', updated)
    mode.value = 'sequence'
    ElMessage.success('已清除整集成片链接')
  } catch {
    ElMessage.error('清除失败')
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <ElDialog
    v-model="visible"
    :title="episode ? `整集播放 · ${episode.title}` : '整集播放'"
    width="860px"
    destroy-on-close
  >
    <div v-if="episode" class="player-wrap">
      <input
        ref="fileInputRef"
        type="file"
        accept="video/mp4,video/webm,video/quicktime"
        style="display: none"
        @change="onFileSelected"
      />

      <!-- 顶部模式切换与成片上传 -->
      <div class="player-bar">
        <ElSegmented v-model="mode" :options="modeOptions" size="small" />

        <div class="player-bar__right">
          <ElTag size="small" type="info" effect="plain">
            视频镜 {{ videoReadyCount }} / {{ shots.length }}
          </ElTag>
          <ElButton size="small" type="primary" plain :loading="uploading" @click="triggerUpload">
            <Icon icon="lucide:upload" class="btn-ic" />
            {{ hasFinalVideo ? '替换整片 MP4' : '上传整片 MP4' }}
          </ElButton>
          <ElButton
            v-if="hasFinalVideo && mode === 'final'"
            size="small"
            link
            type="danger"
            :disabled="uploading"
            @click="clearFinalVideo"
          >
            移除成片
          </ElButton>
        </div>
      </div>

      <!-- 模式 1：完整成片 MP4 -->
      <div v-if="mode === 'final'" class="stage">
        <template v-if="resolvedFinalVideoUrl">
          <video
            :key="resolvedFinalVideoUrl"
            :src="resolvedFinalVideoUrl"
            class="stage__video"
            controls
            autoplay
            playsinline
          />
          <div class="final-foot">
            <span class="final-foot__hint">
              已绑定整集成片 MP4
              <template v-if="episode.finalVideoDurationSec"> · {{ episode.finalVideoDurationSec }}s</template>
            </span>
            <a :href="resolvedFinalVideoUrl" target="_blank" rel="noopener" download class="download-link">
              <Icon icon="lucide:download" />
              下载 / 新窗口打开
            </a>
          </div>
        </template>

        <div v-else class="stage__empty">
          <Icon icon="lucide:film" class="stage__empty-icon" />
          <p class="stage__empty-title">本集尚未上传完整合成的 MP4 成片</p>
          <p class="stage__empty-desc">
            你可以直接切到「分镜连播」按镜头顺序预览整集，或将外部剪辑好的 MP4 成片上传归档。
          </p>
          <div class="stage__empty-actions">
            <ElButton type="primary" :loading="uploading" @click="triggerUpload">
              <Icon icon="lucide:upload" class="btn-ic" />
              上传整集成片 MP4
            </ElButton>
            <ElButton @click="mode = 'sequence'">切换到分镜连播</ElButton>
          </div>
        </div>
      </div>

      <!-- 模式 2：分镜顺序连播 -->
      <div v-else class="stage">
        <div v-if="shots.length === 0" class="stage__empty">
          <Icon icon="lucide:clapperboard" class="stage__empty-icon" />
          <p class="stage__empty-title">本集还没有分镜镜头</p>
          <p class="stage__empty-desc">请先前往分镜台或视频画布拆镜并生成视频。</p>
        </div>

        <template v-else-if="currentShot">
          <div class="viewport">
            <video
              v-if="currentVideoUrl"
              :key="currentVideoUrl"
              :src="currentVideoUrl"
              class="stage__video"
              controls
              autoplay
              playsinline
              @ended="onSeqVideoEnded"
            />
            <div v-else-if="currentKeyframeUrl" class="still-frame">
              <img :src="currentKeyframeUrl" alt="首帧占位" class="stage__img" />
              <span class="still-badge">
                首帧占位<template v-if="stillCountdown > 0"> · {{ stillCountdown }}s 后切下镜</template>
              </span>
            </div>
            <div v-else class="stage__empty stage__empty--inline">
              <Icon icon="lucide:video-off" class="stage__empty-icon" />
              <p class="stage__empty-title">
                {{ formatShotCode(currentIndex) }} 尚未生成首帧或视频
              </p>
              <p class="stage__empty-desc">{{ currentShot.visualAction || '无画面描述' }}</p>
            </div>

            <div v-if="showSubtitles && currentShot.dialogue" class="subtitle-bar">
              {{ currentShot.dialogue }}
            </div>
          </div>

          <!-- 播放控制条 -->
          <div class="seq-controls">
            <div class="seq-controls__nav">
              <ElButton size="small" :disabled="currentIndex === 0" @click="goPrevShot">
                <Icon icon="lucide:skip-back" class="btn-ic" />
                上一镜
              </ElButton>
              <span class="seq-controls__pos">
                {{ formatShotCode(currentIndex) }} / {{ shots.length }}（{{ currentShot.durationSec }}s）
              </span>
              <ElButton size="small" :disabled="currentIndex >= shots.length - 1" @click="goNextShot">
                下一镜
                <Icon icon="lucide:skip-forward" class="btn-ic btn-ic--right" />
              </ElButton>
            </div>

            <div class="seq-controls__toggles">
              <label class="toggle-item">
                <span>自动连播</span>
                <ElSwitch v-model="autoAdvance" size="small" />
              </label>
              <label class="toggle-item">
                <span>字幕</span>
                <ElSwitch v-model="showSubtitles" size="small" />
              </label>
              <ElButton size="small" link type="primary" @click="emit('openCanvas', episode.id)">
                在视频画布中精修 →
              </ElButton>
            </div>
          </div>

          <!-- 可点击的分镜时间轴 -->
          <div class="timeline-strip" role="tablist" aria-label="分镜时间轴">
            <button
              v-for="(shot, idx) in shots"
              :key="shot.id"
              type="button"
              :class="[
                'shot-pill',
                {
                  'shot-pill--active': idx === currentIndex,
                  'shot-pill--video': Boolean(preferredVideoTake(shot)?.videoUrl),
                },
              ]"
              :title="shot.visualAction || formatShotCode(idx)"
              @click="currentIndex = idx"
            >
              <Icon
                :icon="preferredVideoTake(shot)?.videoUrl ? 'lucide:video' : 'lucide:image'"
                class="shot-pill__ic"
              />
              <span>{{ formatShotCode(idx) }}</span>
            </button>
          </div>
        </template>
      </div>
    </div>
  </ElDialog>
</template>

<style scoped lang="scss">
.player-wrap {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.player-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
}

.player-bar__right {
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
}

.stage {
  display: flex;
  flex-direction: column;
  gap: 0.7rem;
}

.viewport {
  position: relative;
  display: grid;
  place-items: center;
  min-height: 24rem;
  max-height: 58vh;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  overflow: hidden;
}

.stage__video,
.stage__img {
  width: 100%;
  max-height: 56vh;
  object-fit: contain;
  display: block;
}

.still-frame {
  position: relative;
  width: 100%;
  display: grid;
  place-items: center;
}

.still-badge {
  position: absolute;
  top: 0.65rem;
  right: 0.75rem;
  padding: 0.2rem 0.55rem;
  border-radius: 999px;
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  color: var(--color-text-secondary);
  font-size: 0.75rem;
  font-weight: 600;
}

.subtitle-bar {
  position: absolute;
  left: 1rem;
  right: 1rem;
  bottom: 0.9rem;
  padding: 0.45rem 0.75rem;
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--color-bg-surface) 88%, transparent);
  border: 1px solid var(--color-border);
  color: var(--color-text-primary);
  font-size: 0.9rem;
  text-align: center;
}

.stage__empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.45rem;
  min-height: 18rem;
  padding: 1.5rem;
  border-radius: var(--radius-md);
  border: 1px dashed var(--color-border-strong);
  background: var(--color-bg-canvas);
  text-align: center;
}

.stage__empty--inline {
  border: 0;
  background: transparent;
}

.stage__empty-icon {
  width: 2.2rem;
  height: 2.2rem;
  color: var(--color-text-secondary);
}

.stage__empty-title {
  margin: 0;
  font-size: 0.96rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.stage__empty-desc {
  margin: 0;
  max-width: 30rem;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.stage__empty-actions {
  display: flex;
  gap: 0.5rem;
  margin-top: 0.4rem;
}

.final-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.download-link {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  color: var(--color-brand);
  font-weight: 600;
  text-decoration: none;
}

.seq-controls {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
}

.seq-controls__nav,
.seq-controls__toggles {
  display: inline-flex;
  align-items: center;
  gap: 0.6rem;
}

.seq-controls__pos {
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--color-text-primary);
  font-variant-numeric: tabular-nums;
}

.toggle-item {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.timeline-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
  padding-top: 0.4rem;
  border-top: 1px solid var(--color-border);
}

.shot-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.24rem 0.5rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  color: var(--color-text-secondary);
  font-size: 0.74rem;
  font-weight: 600;
  cursor: pointer;
}

.shot-pill--video {
  border-color: color-mix(in srgb, var(--color-brand) 40%, var(--color-border));
  color: var(--color-text-primary);
}

.shot-pill--active {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.shot-pill__ic,
.btn-ic {
  width: 0.85rem;
  height: 0.85rem;
}

.btn-ic {
  margin-right: 0.25rem;
}

.btn-ic--right {
  margin-right: 0;
  margin-left: 0.25rem;
}
</style>
