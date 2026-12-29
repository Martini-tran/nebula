<script setup lang="ts">
/**
 * 导演分镜表视图（按需懒加载，避免默认故事板模式首屏加载 ElTable 体积）。
 */
import { Icon } from '@iconify/vue'
import { ElButton, ElTable, ElTableColumn, ElTag } from 'element-plus'
import { estimateDialogueSeconds, formatShotCode, getSelectedTake } from '../../../api/storyboard'
import type { CharacterVoiceProfile } from '../../../types/casting'
import {
  CAMERA_MOVE_LABEL,
  CONTINUITY_LABEL,
  PLOT_BEAT_LABEL,
  SHOT_SIZE_LABEL,
  SHOT_STATUS_LABEL,
  VOICE_MODE_LABEL,
  type PlotBeatType,
  type ShotStatus,
  type StoryboardShot,
} from '../../../types/storyboard'

const props = defineProps<{
  shots: StoryboardShot[]
  voices: CharacterVoiceProfile[]
  codeMap?: Record<string, string>
}>()

const emit = defineEmits<{
  previewImage: [shotId: string]
  openInspector: [shotId: string]
}>()

const BEAT_TAG_TYPE: Record<PlotBeatType, 'primary' | 'info' | 'warning' | 'danger' | 'success'> = {
  hook: 'primary',
  setup: 'info',
  conflict: 'warning',
  twist: 'warning',
  climax: 'danger',
  cliffhanger: 'danger',
}

const STATUS_TAG_TYPE: Record<ShotStatus, 'info' | 'warning' | 'primary' | 'success'> = {
  draft: 'info',
  keyframe_ready: 'warning',
  video_ready: 'primary',
  approved: 'success',
}

const speechCheckOf = (shot: StoryboardShot) => estimateDialogueSeconds(shot, props.voices)
</script>

<template>
  <div class="table-wrap surface">
    <ElTable :data="shots" row-key="id" style="width: 100%">
      <ElTableColumn label="镜号" width="60">
        <template #default="{ row, $index }">
          <strong>{{ codeMap?.[(row as StoryboardShot).id] ?? formatShotCode($index) }}</strong>
        </template>
      </ElTableColumn>
      <ElTableColumn label="首帧" width="70">
        <template #default="{ row }">
          <button
            v-if="getSelectedTake(row as StoryboardShot)?.imageUrl"
            type="button"
            class="tbl-thumb-btn"
            title="点击放大查看首帧"
            aria-label="放大查看首帧"
            @click.stop="emit('previewImage', (row as StoryboardShot).id)"
          >
            <img
              :src="getSelectedTake(row as StoryboardShot)!.imageUrl"
              class="tbl-thumb"
              loading="lazy"
              decoding="async"
              alt=""
            />
            <span class="tbl-thumb-btn__mask" aria-hidden="true">
              <Icon icon="lucide:zoom-in" />
            </span>
          </button>
          <span v-else class="tbl-thumb tbl-thumb--empty">-</span>
        </template>
      </ElTableColumn>
      <ElTableColumn label="节拍 / 张力" width="106">
        <template #default="{ row }">
          <div class="tbl-stack">
            <ElTag size="small" :type="BEAT_TAG_TYPE[row.beatType as PlotBeatType]" effect="plain">
              {{ PLOT_BEAT_LABEL[row.beatType as PlotBeatType] }}
            </ElTag>
            <small>张力 {{ row.tension }}/5</small>
          </div>
        </template>
      </ElTableColumn>
      <ElTableColumn label="镜头语言 & 续接" width="132">
        <template #default="{ row }">
          <div class="tbl-stack">
            <span>{{ SHOT_SIZE_LABEL[row.shotSize as keyof typeof SHOT_SIZE_LABEL] }} · {{ CAMERA_MOVE_LABEL[row.cameraMove as keyof typeof CAMERA_MOVE_LABEL] }}</span>
            <small>{{ CONTINUITY_LABEL[row.continuity as keyof typeof CONTINUITY_LABEL] }}</small>
          </div>
        </template>
      </ElTableColumn>
      <ElTableColumn label="时长 / 语速" width="96">
        <template #default="{ row }">
          <div class="tbl-stack">
            <strong>{{ row.durationSec }}s</strong>
            <ElTag
              v-if="speechCheckOf(row as StoryboardShot).isOverrun"
              size="small"
              type="danger"
              effect="plain"
            >
              超速 {{ speechCheckOf(row as StoryboardShot).estimatedSec }}s
            </ElTag>
            <small v-else>{{ VOICE_MODE_LABEL[row.voiceMode as keyof typeof VOICE_MODE_LABEL] }}</small>
          </div>
        </template>
      </ElTableColumn>
      <ElTableColumn label="画面动作 & 台词" min-width="210">
        <template #default="{ row }">
          <p class="tbl-action">{{ row.visualAction || '—' }}</p>
          <p v-if="row.dialogue && row.voiceMode !== 'silent'" class="tbl-dial">
            “{{ row.dialogue }}”
          </p>
        </template>
      </ElTableColumn>
      <ElTableColumn label="状态" width="88">
        <template #default="{ row }">
          <ElTag size="small" :type="STATUS_TAG_TYPE[row.status as ShotStatus]" effect="plain">
            {{ SHOT_STATUS_LABEL[row.status as ShotStatus] }}
          </ElTag>
        </template>
      </ElTableColumn>
      <ElTableColumn label="操作" width="68" fixed="right">
        <template #default="{ row }">
          <ElButton size="small" type="primary" link @click="emit('openInspector', row.id)">精修</ElButton>
        </template>
      </ElTableColumn>
    </ElTable>
  </div>
</template>

<style scoped lang="scss">
.table-wrap {
  padding: 0.4rem;
  overflow: hidden;
}

.tbl-thumb-btn {
  position: relative;
  display: inline-block;
  padding: 0;
  border: 0;
  background: transparent;
  cursor: zoom-in;
  line-height: 0;
}

.tbl-thumb {
  width: 2.8rem;
  height: 3.6rem;
  border-radius: var(--radius-sm);
  object-fit: cover;
  display: block;
}

.tbl-thumb-btn__mask {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--color-bg-elevated) 46%, transparent);
  color: var(--color-on-brand);
  opacity: 0;
  transition: opacity 0.15s var(--ease-soft);
}

.tbl-thumb-btn__mask svg {
  width: 0.95rem;
  height: 0.95rem;
}

.tbl-thumb-btn:hover .tbl-thumb-btn__mask {
  opacity: 1;
}

.tbl-thumb--empty {
  display: inline-grid;
  place-items: center;
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-size: 0.75rem;
}

.tbl-stack {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  font-size: 0.78rem;
}

.tbl-stack small {
  font-size: 0.7rem;
  color: var(--color-text-secondary);
}

.tbl-action {
  font-size: 0.8rem;
  line-height: 1.5;
}

.tbl-dial {
  margin-top: 0.25rem;
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}
</style>
