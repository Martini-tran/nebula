<script setup lang="ts">
/**
 * 有声动态预演播放器（Animatic Player）：
 * - 按各镜头秒数连续轮播选定首帧 + 实时底部字幕（含说话人与 VO/OS 标记）
 * - 支持结合「视觉定妆 -> 角色音色卡」的语速与声线特征，通过 Web Speech API 实时朗读台词试听
 * - 支持可选的轻量切镜节拍提示音（Web Audio API），帮助编导在花算力生视频前听出节奏问题
 */
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import { ElButton, ElImageViewer, ElProgress, ElSegmented, ElSwitch, ElTag } from 'element-plus'
import { formatShotCode, getSelectedTake } from '../../../api/storyboard'
import type { LoreEntry } from '../../../types/lore'
import type { CharacterVoiceProfile } from '../../../types/casting'
import {
  CAMERA_MOVE_LABEL,
  CONTINUITY_LABEL,
  PLOT_BEAT_LABEL,
  SHOT_SIZE_LABEL,
  VOICE_MODE_LABEL,
  type StoryboardEpisode,
  type StoryboardShot,
} from '../../../types/storyboard'

const props = defineProps<{
  episode: StoryboardEpisode
  loreMap: Map<string, LoreEntry>
  voices: CharacterVoiceProfile[]
}>()

const emit = defineEmits<{
  editShot: [shotId: string]
}>()

const currentIndex = ref(0)
const playing = ref(false)
const elapsedInShot = ref(0)

const ttsEnabled = ref(true)
const cutBeepEnabled = ref(false)
const speed = ref<number>(1)
const speedOptions = [
  { label: '0.8x', value: 0.8 },
  { label: '1.0x', value: 1 },
  { label: '1.25x', value: 1.25 },
]

const speechSupported = computed(
  () => typeof window !== 'undefined' && 'speechSynthesis' in window,
)
const isSpeaking = ref(false)

let timer: number | null = null
let audioCtx: AudioContext | null = null

const currentShot = computed(() => props.episode.shots[currentIndex.value] ?? null)
const currentTake = computed(() => (currentShot.value ? getSelectedTake(currentShot.value) : null))

const totalDuration = computed(() =>
  props.episode.shots.reduce((sum, s) => sum + s.durationSec, 0),
)

const elapsedBeforeCurrent = computed(() =>
  props.episode.shots
    .slice(0, currentIndex.value)
    .reduce((sum, s) => sum + s.durationSec, 0),
)

const totalElapsed = computed(() => elapsedBeforeCurrent.value + elapsedInShot.value)

const progressPercent = computed(() => {
  if (!totalDuration.value) return 0
  return Math.min(100, Math.round((totalElapsed.value / totalDuration.value) * 100))
})

const speakerName = computed(() => {
  const id = currentShot.value?.speakerId
  return id ? props.loreMap.get(String(id))?.name ?? '' : ''
})

const speakerVoice = computed(() => {
  const id = currentShot.value?.speakerId
  if (!id) return null
  return props.voices.find((v) => String(v.characterId) === String(id)) ?? null
})

const stopSpeech = () => {
  if (speechSupported.value) {
    window.speechSynthesis.cancel()
  }
  isSpeaking.value = false
}

const playCutCue = () => {
  if (!cutBeepEnabled.value || typeof window === 'undefined') return
  try {
    const AudioCtor =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext
    if (!AudioCtor) return
    if (!audioCtx) audioCtx = new AudioCtor()
    const osc = audioCtx.createOscillator()
    const gain = audioCtx.createGain()
    osc.type = 'sine'
    osc.frequency.value = 520
    gain.gain.setValueAtTime(0.06, audioCtx.currentTime)
    gain.gain.exponentialRampToValueAtTime(0.0001, audioCtx.currentTime + 0.08)
    osc.connect(gain)
    gain.connect(audioCtx.destination)
    osc.start()
    osc.stop(audioCtx.currentTime + 0.09)
  } catch {
    // 忽略音频上下文权限异常
  }
}

const speakShotDialogue = (shot: StoryboardShot | null) => {
  stopSpeech()
  if (!shot || !ttsEnabled.value || !speechSupported.value) return
  if (shot.voiceMode === 'silent' || !shot.dialogue?.trim()) return

  try {
    const utter = new SpeechSynthesisUtterance(shot.dialogue.trim())
    utter.lang = 'zh-CN'

    const voice = shot.speakerId
      ? props.voices.find((v) => String(v.characterId) === String(shot.speakerId))
      : null
    const baseRate = voice ? voice.speakingRate / 4.3 : 1
    utter.rate = Math.min(1.8, Math.max(0.7, Number((baseRate * speed.value).toFixed(2))))

    const tone = voice?.voiceTone ?? ''
    if (/女|清亮|御姐|柔/.test(tone)) utter.pitch = 1.15
    else if (/老|苍老|沙哑|烟嗓/.test(tone)) utter.pitch = 0.78
    else if (/低沉|男/.test(tone)) utter.pitch = 0.88
    else utter.pitch = 1.0

    utter.onstart = () => {
      isSpeaking.value = true
    }
    utter.onend = () => {
      isSpeaking.value = false
    }
    utter.onerror = () => {
      isSpeaking.value = false
    }
    window.speechSynthesis.speak(utter)
  } catch {
    isSpeaking.value = false
  }
}

const stopTimer = () => {
  if (timer !== null) {
    window.clearInterval(timer)
    timer = null
  }
  playing.value = false
  stopSpeech()
}

const togglePlay = () => {
  if (!props.episode.shots.length) return
  if (playing.value) {
    stopTimer()
    return
  }
  if (
    currentIndex.value === props.episode.shots.length - 1 &&
    elapsedInShot.value >= (currentShot.value?.durationSec ?? 0)
  ) {
    currentIndex.value = 0
    elapsedInShot.value = 0
  }
  playing.value = true
  playCutCue()
  speakShotDialogue(currentShot.value)

  timer = window.setInterval(() => {
    const shot = currentShot.value
    if (!shot) {
      stopTimer()
      return
    }
    elapsedInShot.value = Number((elapsedInShot.value + 0.1 * speed.value).toFixed(2))
    if (elapsedInShot.value >= shot.durationSec) {
      if (currentIndex.value < props.episode.shots.length - 1) {
        currentIndex.value += 1
        elapsedInShot.value = 0
        playCutCue()
        speakShotDialogue(props.episode.shots[currentIndex.value] ?? null)
      } else {
        elapsedInShot.value = shot.durationSec
        stopTimer()
      }
    }
  }, 100)
}

const jumpTo = (index: number) => {
  if (index < 0 || index >= props.episode.shots.length) return
  currentIndex.value = index
  elapsedInShot.value = 0
  if (playing.value) {
    playCutCue()
    speakShotDialogue(props.episode.shots[index] ?? null)
  } else {
    stopSpeech()
  }
}

const replay = () => {
  stopTimer()
  currentIndex.value = 0
  elapsedInShot.value = 0
  togglePlay()
}

watch(
  () => props.episode.id,
  () => {
    stopTimer()
    currentIndex.value = 0
    elapsedInShot.value = 0
  },
)

watch(ttsEnabled, (on) => {
  if (!on) stopSpeech()
})

onBeforeUnmount(() => {
  stopTimer()
  audioCtx?.close().catch(() => {})
})

// ----------------------------------------------------------------- 监视器首帧大图预览

const viewerOpen = ref(false)
const viewerIndex = ref(0)

const animaticImages = computed(() =>
  props.episode.shots
    .map((shot) => ({
      shotId: shot.id,
      url: getSelectedTake(shot)?.imageUrl || '',
    }))
    .filter((item) => Boolean(item.url)),
)

const viewerUrls = computed(() => animaticImages.value.map((item) => item.url))

const openMonitorPreview = () => {
  if (!currentShot.value) return
  const idx = animaticImages.value.findIndex((item) => item.shotId === currentShot.value!.id)
  if (idx === -1) return
  if (playing.value) stopTimer()
  viewerIndex.value = idx
  viewerOpen.value = true
}
</script>

<template>
  <section class="animatic surface" aria-label="有声动态预演播放器">
    <div v-if="!currentShot" class="animatic__empty">本集暂无镜头可预演。</div>

    <template v-else>
      <div class="animatic__stage">
        <div :class="['monitor', episode.aspectRatio === '16:9' ? 'monitor--wide' : 'monitor--vertical']">
          <video
            v-if="currentTake?.videoUrl"
            :key="currentTake.videoUrl"
            :src="currentTake.videoUrl"
            :poster="currentTake.imageUrl || undefined"
            controls
            autoplay
            muted
            playsinline
            class="monitor__img"
          />
          <img
            v-else-if="currentTake?.imageUrl"
            :src="currentTake.imageUrl"
            :alt="currentShot.visualAction"
            class="monitor__img monitor__img--zoomable"
            title="点击放大查看首帧大图"
            @click="openMonitorPreview"
          />
          <div v-else class="monitor__placeholder">
            <strong>{{ formatShotCode(currentIndex) }}</strong>
            <p>{{ currentShot.visualAction || '暂未上传首帧参考图' }}</p>
          </div>

          <div class="monitor__hud-top">
            <ElTag size="small" effect="dark" type="primary">{{ formatShotCode(currentIndex) }}</ElTag>
            <ElTag size="small" effect="dark">{{ PLOT_BEAT_LABEL[currentShot.beatType] }}</ElTag>
            <ElTag size="small" effect="dark" type="info">{{ currentShot.durationSec }}s</ElTag>
            <ElTag v-if="isSpeaking" size="small" effect="dark" type="success">配音朗读中</ElTag>
          </div>

          <button
            v-if="currentTake?.imageUrl"
            type="button"
            class="monitor__zoom-btn"
            title="放大查看首帧大图"
            aria-label="放大查看首帧大图"
            @click.stop="openMonitorPreview"
          >
            <Icon icon="lucide:zoom-in" />
          </button>

          <div v-if="currentShot.dialogue && currentShot.voiceMode !== 'silent'" class="monitor__subtitle">
            <span class="monitor__sub-meta">
              {{ speakerName || '旁白' }} · {{ VOICE_MODE_LABEL[currentShot.voiceMode] }}
            </span>
            <p>{{ currentShot.dialogue }}</p>
          </div>
        </div>

        <div class="inspector">
          <div class="inspector__head">
            <h3>{{ formatShotCode(currentIndex) }} · {{ SHOT_SIZE_LABEL[currentShot.shotSize] }}</h3>
            <div class="inspector__head-ops">
              <ElButton
                v-if="speechSupported && currentShot.dialogue && currentShot.voiceMode !== 'silent'"
                size="small"
                plain
                @click="speakShotDialogue(currentShot)"
              >
                <Icon icon="lucide:volume-2" class="btn-ic" />
                试听本镜配音
              </ElButton>
              <ElButton size="small" plain @click="emit('editShot', currentShot.id)">精修此镜</ElButton>
            </div>
          </div>

          <div class="inspector__tags">
            <ElTag size="small" type="info" effect="plain">{{ CAMERA_MOVE_LABEL[currentShot.cameraMove] }}</ElTag>
            <ElTag size="small" type="info" effect="plain">{{ CONTINUITY_LABEL[currentShot.continuity] }}</ElTag>
            <ElTag size="small" type="warning" effect="plain">张力 {{ currentShot.tension }}/5</ElTag>
            <ElTag v-if="speakerVoice" size="small" type="success" effect="plain">
              音色：{{ speakerVoice.voiceTone.split(/[，,]/)[0] }}（{{ speakerVoice.speakingRate }}字/s）
            </ElTag>
          </div>

          <div class="inspector__block">
            <label>画面动作</label>
            <p>{{ currentShot.visualAction || '暂无画面描述' }}</p>
          </div>

          <div v-if="currentShot.sfx" class="inspector__block">
            <label>音效 / BGM</label>
            <p>{{ currentShot.sfx }}</p>
          </div>

          <div v-if="currentShot.sourceQuote" class="inspector__block">
            <label>锚定小说原文</label>
            <p class="quote">{{ currentShot.sourceQuote }}</p>
          </div>

          <!-- 音频与倍速控制条 -->
          <div class="audio-bar">
            <label class="audio-toggle">
              <ElSwitch v-model="ttsEnabled" size="small" :disabled="!speechSupported" />
              <span>有声配音朗读</span>
            </label>
            <label class="audio-toggle">
              <ElSwitch v-model="cutBeepEnabled" size="small" />
              <span>切镜节拍音</span>
            </label>
            <ElSegmented v-model="speed" :options="speedOptions" size="small" />
          </div>

          <div class="controls">
            <div class="controls__btns">
              <ElButton :disabled="currentIndex === 0" @click="jumpTo(currentIndex - 1)">
                <Icon icon="lucide:skip-back" />
              </ElButton>
              <ElButton type="primary" @click="togglePlay">
                <Icon :icon="playing ? 'lucide:pause' : 'lucide:play'" class="btn-ic" />
                {{ playing ? '暂停预演' : '有声连续预演' }}
              </ElButton>
              <ElButton
                :disabled="currentIndex === episode.shots.length - 1"
                @click="jumpTo(currentIndex + 1)"
              >
                <Icon icon="lucide:skip-forward" />
              </ElButton>
              <ElButton @click="replay">
                <Icon icon="lucide:rotate-ccw" class="btn-ic" />
                从头播放
              </ElButton>
            </div>

            <div class="controls__progress">
              <div class="controls__bar">
                <ElProgress :percentage="progressPercent" :stroke-width="8" :show-text="false" />
              </div>
              <span>{{ totalElapsed.toFixed(1) }}s / {{ totalDuration }}s</span>
            </div>
          </div>
        </div>
      </div>

      <div class="timeline-strip" role="list" aria-label="预演时间轴">
        <button
          v-for="(shot, idx) in episode.shots"
          :key="shot.id"
          type="button"
          :style="{ flexGrow: shot.durationSec }"
          :class="['strip-seg', { 'strip-seg--active': idx === currentIndex }]"
          @click="jumpTo(idx)"
        >
          <strong>{{ formatShotCode(idx) }}</strong>
          <span>{{ shot.durationSec }}s · {{ PLOT_BEAT_LABEL[shot.beatType] }}</span>
        </button>
      </div>
    </template>

    <ElImageViewer
      v-if="viewerOpen"
      :url-list="viewerUrls"
      :initial-index="viewerIndex"
      :z-index="3500"
      show-progress
      hide-on-click-modal
      teleported
      @close="viewerOpen = false"
    />
  </section>
</template>

<style scoped lang="scss">
.animatic {
  display: flex;
  flex-direction: column;
  gap: 1rem;
  padding: 1.2rem;
}

.animatic__empty {
  padding: 2.5rem 1rem;
  text-align: center;
  color: var(--color-text-secondary);
}

.animatic__stage {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 1.35rem;
  align-items: start;
}

.monitor {
  position: relative;
  border-radius: var(--radius-lg);
  overflow: hidden;
  border: 1px solid var(--color-border-strong);
  background: var(--color-bg-elevated);
  box-shadow: var(--shadow-md);
}

.monitor--vertical {
  width: 17.5rem;
  aspect-ratio: 9 / 16;
}

.monitor--wide {
  width: 28rem;
  aspect-ratio: 16 / 9;
}

.monitor__img--zoomable {
  cursor: zoom-in;
}

.monitor__zoom-btn {
  position: absolute;
  top: 0.6rem;
  right: 0.6rem;
  z-index: 4;
  display: inline-grid;
  place-items: center;
  width: 1.9rem;
  height: 1.9rem;
  border: 1px solid var(--color-border-strong);
  border-radius: 999px;
  background: color-mix(in srgb, var(--color-bg-surface) 86%, transparent);
  backdrop-filter: blur(6px);
  color: var(--color-text-primary);
  cursor: pointer;
  transition:
    background-color 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft),
    transform 0.16s var(--ease-soft);
}

.monitor__zoom-btn svg {
  width: 0.95rem;
  height: 0.95rem;
}

.monitor__zoom-btn:hover {
  background: var(--color-brand);
  border-color: var(--color-brand);
  color: var(--color-on-brand);
  transform: scale(1.06);
}

.monitor__img {
  width: 100%;
  height: 100%;
  object-fit: contain;
  display: block;
}

.monitor__placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.5rem;
  height: 100%;
  padding: 1.5rem;
  text-align: center;
  color: var(--color-on-brand);
}

.monitor__hud-top {
  position: absolute;
  top: 0.65rem;
  left: 0.65rem;
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.monitor__subtitle {
  position: absolute;
  left: 0.65rem;
  right: 0.65rem;
  bottom: 0.85rem;
  padding: 0.55rem 0.7rem;
  border-radius: var(--radius-md);
  background: color-mix(in srgb, var(--color-bg-elevated) 82%, transparent);
  color: var(--color-on-brand);
  text-align: center;
}

.monitor__sub-meta {
  display: block;
  font-size: 0.68rem;
  opacity: 0.78;
  margin-bottom: 0.2rem;
}

.monitor__subtitle p {
  font-size: 0.88rem;
  font-weight: 600;
  line-height: 1.45;
}

.inspector {
  display: flex;
  flex-direction: column;
  gap: 0.8rem;
  min-width: 0;
}

.inspector__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.inspector__head h3 {
  font-family: var(--font-serif);
  font-size: 1.1rem;
  font-weight: 700;
}

.inspector__head-ops {
  display: inline-flex;
  gap: 0.4rem;
}

.inspector__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.inspector__block label {
  display: block;
  font-size: 0.74rem;
  font-weight: 700;
  color: var(--color-text-secondary);
  margin-bottom: 0.25rem;
}

.inspector__block p {
  font-size: 0.85rem;
  line-height: 1.65;
  color: var(--color-text-primary);
}

.inspector__block .quote {
  padding: 0.55rem 0.7rem;
  border-left: 3px solid var(--color-brand);
  border-radius: 0 var(--radius-sm) var(--radius-sm) 0;
  background: var(--color-bg-canvas);
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.audio-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.65rem;
  padding: 0.55rem 0.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.audio-toggle {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.78rem;
  color: var(--color-text-primary);
  cursor: pointer;
}

.controls {
  margin-top: auto;
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
  padding-top: 0.75rem;
  border-top: 1px solid var(--color-border);
}

.controls__btns {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
}

.btn-ic {
  width: 0.9rem;
  height: 0.9rem;
  margin-right: 0.25rem;
}

.controls__progress {
  display: flex;
  align-items: center;
  gap: 0.75rem;
}

.controls__bar {
  flex: 1;
}

.controls__progress span {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.timeline-strip {
  display: flex;
  gap: 0.35rem;
  overflow-x: auto;
  padding-top: 0.65rem;
  border-top: 1px solid var(--color-border);
}

.strip-seg {
  min-width: 5.5rem;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.15rem;
  padding: 0.45rem 0.6rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  color: var(--color-text-primary);
  cursor: pointer;
  transition:
    border-color 0.14s var(--ease-soft),
    background-color 0.14s var(--ease-soft);
}

.strip-seg:hover {
  border-color: var(--color-border-strong);
}

.strip-seg--active {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
}

.strip-seg strong {
  font-size: 0.8rem;
}

.strip-seg span {
  font-size: 0.7rem;
  color: var(--color-text-secondary);
  white-space: nowrap;
}

@media (max-width: 820px) {
  .animatic__stage {
    grid-template-columns: minmax(0, 1fr);
  }

  .monitor--vertical,
  .monitor--wide {
    width: 100%;
    max-width: 19rem;
    margin: 0 auto;
  }
}
</style>
