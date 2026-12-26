<script setup lang="ts">
/**
 * 单集 & 全季 AI 短剧制作成本估算面板（ElDialog）：
 * 根据本集实际镜头数、总秒数、实拍对口型镜头数与台词总字数，结合抽卡倍率测算制作成本，
 * 并直观展示通过 VO/OS 规避口型同步所省下的算力预算。
 */
import { computed, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDialog,
  ElInputNumber,
  ElSegmented,
  ElTag,
} from 'element-plus'
import { countDialogueChars } from '../../../api/storyboard'
import type { StoryboardEpisode } from '../../../types/storyboard'

const props = defineProps<{
  open: boolean
  episode: StoryboardEpisode | null
  plannedEpisodes: number
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

type QualityTier = 'economy' | 'standard' | 'cinema'

const tier = ref<QualityTier>('standard')
const tierOptions = [
  { label: '经济档 · 漫剧', value: 'economy' },
  { label: '标准档 · 可灵/即梦', value: 'standard' },
  { label: '精品档 · 影视级', value: 'cinema' },
]

const params = reactive({
  imageUnitPrice: 0.25,
  imageRetries: 3,
  videoPricePerSec: 0.6,
  videoRetries: 2.2,
  lipsyncUnitPrice: 1.5,
  ttsPricePer1kChars: 0.8,
  seasonEpisodes: 24,
})

const applyTier = (next: QualityTier) => {
  if (next === 'economy') {
    params.imageUnitPrice = 0.12
    params.imageRetries = 2
    params.videoPricePerSec = 0.3
    params.videoRetries = 1.6
    params.lipsyncUnitPrice = 0.8
    params.ttsPricePer1kChars = 0.5
  } else if (next === 'cinema') {
    params.imageUnitPrice = 0.45
    params.imageRetries = 4
    params.videoPricePerSec = 1.2
    params.videoRetries = 3
    params.lipsyncUnitPrice = 2.5
    params.ttsPricePer1kChars = 1.5
  } else {
    params.imageUnitPrice = 0.25
    params.imageRetries = 3
    params.videoPricePerSec = 0.6
    params.videoRetries = 2.2
    params.lipsyncUnitPrice = 1.5
    params.ttsPricePer1kChars = 0.8
  }
}

watch(tier, applyTier)

watch(
  () => [props.open, props.plannedEpisodes] as const,
  ([isOpen, total]) => {
    if (!isOpen) return
    params.seasonEpisodes = Math.max(1, total || 24)
  },
  { immediate: true },
)

const breakdown = computed(() => {
  const shots = props.episode?.shots ?? []
  const shotCount = shots.length
  const totalSec = shots.reduce((s, i) => s + i.durationSec, 0)
  const lipsyncCount = shots.filter((s) => s.voiceMode === 'lipsync').length
  const voOsCount = shots.filter((s) => s.voiceMode === 'vo' || s.voiceMode === 'os').length
  const totalChars = shots.reduce(
    (s, i) => s + (i.voiceMode === 'silent' ? 0 : countDialogueChars(i.dialogue)),
    0,
  )

  const imageCost = shotCount * params.imageRetries * params.imageUnitPrice
  const videoCost = totalSec * params.videoRetries * params.videoPricePerSec
  const lipsyncCost = lipsyncCount * params.lipsyncUnitPrice
  const ttsCost = (totalChars / 1000) * params.ttsPricePer1kChars
  const episodeTotal = imageCost + videoCost + lipsyncCost + ttsCost
  const savedByVoOs = voOsCount * params.lipsyncUnitPrice
  const seasonTotal = episodeTotal * params.seasonEpisodes

  return {
    shotCount,
    totalSec,
    lipsyncCount,
    voOsCount,
    totalChars,
    imageCost,
    videoCost,
    lipsyncCost,
    ttsCost,
    episodeTotal,
    savedByVoOs,
    seasonTotal,
  }
})
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="`AI 制作成本估算 · ${episode?.title ?? ''}`"
    width="620px"
    top="7vh"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <div class="cost-wrap">
      <div class="tier-bar">
        <ElSegmented v-model="tier" :options="tierOptions" block />
      </div>

      <!-- 顶部总预算卡片 -->
      <div class="hero-metrics">
        <div class="hero-box">
          <span>本集预估制作费</span>
          <strong>¥{{ breakdown.episodeTotal.toFixed(1) }}</strong>
          <small>{{ breakdown.shotCount }} 镜 · {{ breakdown.totalSec }} 秒</small>
        </div>
        <div class="hero-box">
          <span>按全季 {{ params.seasonEpisodes }} 集推算</span>
          <strong>¥{{ Math.round(breakdown.seasonTotal).toLocaleString() }}</strong>
          <small>含平均抽卡损耗</small>
        </div>
      </div>

      <div v-if="breakdown.voOsCount > 0" class="saving-banner">
        <Icon icon="lucide:sparkles" />
        <span>
          本集有 <strong>{{ breakdown.voOsCount }}</strong> 镜采用画外音（VO）/ 内心独白（OS）替代实拍对口型，预计单集节省口型算力
          <strong>¥{{ breakdown.savedByVoOs.toFixed(1) }}</strong>（全季约省 ¥{{ Math.round(breakdown.savedByVoOs * params.seasonEpisodes) }}）。
        </span>
      </div>

      <!-- 分项明细 -->
      <ul class="breakdown-list">
        <li>
          <div>
            <strong>首帧参考图生成</strong>
            <small>{{ breakdown.shotCount }} 镜 × {{ params.imageRetries }} 次抽卡 × ¥{{ params.imageUnitPrice }}/张</small>
          </div>
          <ElTag size="small" type="info" effect="plain">¥{{ breakdown.imageCost.toFixed(2) }}</ElTag>
        </li>
        <li>
          <div>
            <strong>图生视频片段（I2V）</strong>
            <small>{{ breakdown.totalSec }} 秒 × {{ params.videoRetries }} 次抽卡 × ¥{{ params.videoPricePerSec }}/秒</small>
          </div>
          <ElTag size="small" type="primary" effect="plain">¥{{ breakdown.videoCost.toFixed(2) }}</ElTag>
        </li>
        <li>
          <div>
            <strong>口型同步（Lip-Sync）</strong>
            <small>仅实拍对口型 {{ breakdown.lipsyncCount }} 镜 × ¥{{ params.lipsyncUnitPrice }}/镜</small>
          </div>
          <ElTag size="small" type="warning" effect="plain">¥{{ breakdown.lipsyncCost.toFixed(2) }}</ElTag>
        </li>
        <li>
          <div>
            <strong>角色 TTS 语音合成</strong>
            <small>有效对白 {{ breakdown.totalChars }} 字 × ¥{{ params.ttsPricePer1kChars }}/千字</small>
          </div>
          <ElTag size="small" type="success" effect="plain">¥{{ breakdown.ttsCost.toFixed(2) }}</ElTag>
        </li>
      </ul>

      <!-- 单价与抽卡倍率微调 -->
      <div class="param-grid">
        <label class="param-item">
          <span>生图均抽次数</span>
          <ElInputNumber v-model="params.imageRetries" :min="1" :max="10" :step="0.5" size="small" />
        </label>
        <label class="param-item">
          <span>视频均抽次数</span>
          <ElInputNumber v-model="params.videoRetries" :min="1" :max="10" :step="0.2" size="small" />
        </label>
        <label class="param-item">
          <span>视频单价（¥/秒）</span>
          <ElInputNumber v-model="params.videoPricePerSec" :min="0.05" :max="10" :step="0.1" :precision="2" size="small" />
        </label>
        <label class="param-item">
          <span>全季推算集数</span>
          <ElInputNumber v-model="params.seasonEpisodes" :min="1" :max="200" size="small" />
        </label>
      </div>
    </div>

    <template #footer>
      <ElButton type="primary" @click="emit('update:open', false)">完成</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.cost-wrap {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.hero-metrics {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.75rem;
}

.hero-box {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  padding: 0.8rem 1rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.hero-box span {
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.hero-box strong {
  font-size: 1.45rem;
  font-weight: 800;
  color: var(--color-brand);
  font-variant-numeric: tabular-nums;
}

.hero-box small {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.saving-banner {
  display: flex;
  align-items: flex-start;
  gap: 0.45rem;
  padding: 0.6rem 0.8rem;
  border: 1px solid color-mix(in srgb, var(--color-success) 35%, transparent);
  border-radius: var(--radius-md);
  background: color-mix(in srgb, var(--color-success) 9%, transparent);
  font-size: 0.78rem;
  line-height: 1.5;
  color: var(--color-text-primary);
}

.saving-banner svg {
  width: 0.95rem;
  height: 0.95rem;
  color: var(--color-success);
  flex-shrink: 0;
  margin-top: 0.15rem;
}

.breakdown-list {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.breakdown-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.5rem 0.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
}

.breakdown-list strong {
  display: block;
  font-size: 0.82rem;
}

.breakdown-list small {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.param-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.6rem;
  padding-top: 0.5rem;
  border-top: 1px dashed var(--color-border);
}

.param-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}
</style>
