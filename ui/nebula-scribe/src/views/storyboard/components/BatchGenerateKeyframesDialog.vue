<script setup lang="ts">
/**
 * 分镜台「整集批量并发 AI 生成首帧」弹窗：
 * 1. 支持勾选待生首帧镜头或全集镜头，自主选择 1~5 路并发线程并行出图，大幅缩短整集出图耗时；
 * 2. 自动为每镜融合画风圣经、景别运镜与绑定人物/场景定妆参考图（最多 3 张），保证跨镜一致性；
 * 3. 每完成一镜立即回写落库并展示实时进度、耗时与缩略图，支持中途停止剩余任务与失败单镜重跑。
 */
import { computed, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElCheckbox,
  ElDialog,
  ElMessage,
  ElProgress,
  ElSegmented,
  ElTag,
} from 'element-plus'
import { generateImage } from '../../../api/ai'
import { getCharacterPrimaryImageUrl } from '../../../api/casting'
import { assembleShotImagePrompt, formatShotCode, getSelectedTake } from '../../../api/storyboard'
import {
  IMAGE_CONCURRENCY_OPTIONS,
  loadImageConcurrencyPref,
  runWithConcurrency,
  saveImageConcurrencyPref,
} from '../../../utils/concurrency'
import type { ImageGenerateResult } from '../../../types/ai'
import type { LoreEntry } from '../../../types/lore'
import type { CharacterImageGroup, WorkStyleBible } from '../../../types/casting'
import type { StoryboardEpisode, StoryboardShot } from '../../../types/storyboard'

export interface BatchKeyframeGeneratedEvent {
  shotId: string
  result: ImageGenerateResult
  setAsSelected: boolean
  usedPrompt: string
  refCount: number
}

const props = defineProps<{
  open: boolean
  episode: StoryboardEpisode | null
  loreMap: Map<string, LoreEntry>
  groupMap: Map<string, CharacterImageGroup>
  castingGroups: CharacterImageGroup[]
  styleBible: WorkStyleBible | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  shotGenerated: [payload: BatchKeyframeGeneratedEvent]
}>()

type ItemState = 'idle' | 'queued' | 'running' | 'done' | 'error'

interface ShotRunStatus {
  state: ItemState
  previewUrl?: string
  costMs?: number | null
  error?: string
}

const concurrency = ref<number>(loadImageConcurrencyPref(3))
const useBoundRefs = ref(true)
const setAsSelected = ref(true)
const selectedIds = ref<string[]>([])
const running = ref(false)
const cancelRequested = ref(false)
const statusMap = reactive<Record<string, ShotRunStatus>>({})

const shots = computed(() => props.episode?.shots ?? [])

watch(concurrency, (val) => {
  saveImageConcurrencyPref(val)
})

const hasExistingKeyframe = (shot: StoryboardShot) => Boolean(getSelectedTake(shot)?.imageUrl)

const selectMissingOnly = () => {
  selectedIds.value = shots.value.filter((s) => !hasExistingKeyframe(s)).map((s) => s.id)
}

const selectAllShots = () => {
  selectedIds.value = shots.value.map((s) => s.id)
}

const clearSelection = () => {
  selectedIds.value = []
}

watch(
  () => props.open,
  (isOpen) => {
    if (!isOpen) return
    running.value = false
    cancelRequested.value = false
    Object.keys(statusMap).forEach((k) => delete statusMap[k])
    const missing = shots.value.filter((s) => !hasExistingKeyframe(s)).map((s) => s.id)
    selectedIds.value = missing.length > 0 ? missing : shots.value.map((s) => s.id)
  },
)

const isSelected = (shotId: string) => selectedIds.value.includes(shotId)

const toggleShot = (shotId: string, checked: boolean) => {
  if (running.value) return
  if (checked) {
    if (!selectedIds.value.includes(shotId)) {
      selectedIds.value.push(shotId)
    }
  } else {
    selectedIds.value = selectedIds.value.filter((id) => id !== shotId)
  }
}

const collectBoundRefs = (shot: StoryboardShot): string[] => {
  if (!useBoundRefs.value) return []
  const urls: string[] = []
  const pushUnique = (url?: string | null) => {
    if (url && !urls.includes(url) && urls.length < 3) {
      urls.push(url)
    }
  }
  for (const b of shot.characterBindings) {
    if (b.groupId) {
      const grp = props.groupMap.get(b.groupId)
      const img = grp?.images.find((i) => i.isPrimary) ?? grp?.images[0]
      pushUnique(img?.url)
    } else {
      pushUnique(getCharacterPrimaryImageUrl(props.castingGroups, b.characterId))
    }
  }
  if (shot.locationGroupId) {
    const grp = props.groupMap.get(shot.locationGroupId)
    const img = grp?.images.find((i) => i.isPrimary) ?? grp?.images[0]
    pushUnique(img?.url)
  } else if (shot.locationId) {
    pushUnique(getCharacterPrimaryImageUrl(props.castingGroups, shot.locationId))
  }
  return urls
}

const resolvePromptForShot = (shot: StoryboardShot): string => {
  const existing = shot.imagePrompt?.trim()
  if (existing) return existing
  return assembleShotImagePrompt({
    shot,
    styleBible: props.styleBible,
    loreMap: props.loreMap,
    groupMap: props.groupMap,
  })
}

const generateSingleShot = async (shot: StoryboardShot) => {
  const prompt = resolvePromptForShot(shot)
  if (!prompt) {
    throw new Error('该镜头尚未填写画面描写或首帧生图提示词')
  }
  const refs = collectBoundRefs(shot)
  const res = await generateImage({
    prompt,
    negativePrompt: props.styleBible?.negativePrompt ?? undefined,
    aspectRatio: props.episode?.aspectRatio || props.styleBible?.aspectRatio || '9:16',
    referenceImages: refs.length > 0 ? refs : undefined,
  })
  return { res, prompt, refCount: refs.length }
}

const totalSelected = computed(() => selectedIds.value.length)
const doneCount = computed(
  () => selectedIds.value.filter((id) => statusMap[id]?.state === 'done').length,
)
const errorCount = computed(
  () => selectedIds.value.filter((id) => statusMap[id]?.state === 'error').length,
)
const activeCount = computed(
  () => selectedIds.value.filter((id) => statusMap[id]?.state === 'running').length,
)
const finishedCount = computed(() => doneCount.value + errorCount.value)
const progressPercent = computed(() =>
  totalSelected.value > 0 ? Math.round((finishedCount.value / totalSelected.value) * 100) : 0,
)

const startBatch = async () => {
  const targets = shots.value.filter((s) => selectedIds.value.includes(s.id))
  if (targets.length === 0) {
    ElMessage.warning('请先勾选至少一个要生成首帧的镜头')
    return
  }
  running.value = true
  cancelRequested.value = false
  targets.forEach((s) => {
    statusMap[s.id] = { state: 'queued' }
  })

  const summary = await runWithConcurrency(
    targets,
    concurrency.value,
    (shot) => generateSingleShot(shot),
    {
      isCancelled: () => cancelRequested.value,
      onStart: (shot) => {
        statusMap[shot.id] = { state: 'running' }
      },
      onSuccess: (shot, payload) => {
        statusMap[shot.id] = {
          state: 'done',
          previewUrl: payload.res.url,
          costMs: payload.res.costMs,
        }
        emit('shotGenerated', {
          shotId: shot.id,
          result: payload.res,
          setAsSelected: setAsSelected.value,
          usedPrompt: payload.prompt,
          refCount: payload.refCount,
        })
      },
      onError: (shot, err) => {
        statusMap[shot.id] = {
          state: 'error',
          error: err instanceof Error ? err.message : '生图失败',
        }
      },
    },
  )

  // 将被取消而未执行的镜头复位
  targets.forEach((s) => {
    if (statusMap[s.id]?.state === 'queued') {
      statusMap[s.id] = { state: 'idle' }
    }
  })

  running.value = false
  if (cancelRequested.value) {
    ElMessage.info(`已停止剩余任务：已完成 ${summary.succeeded} 镜，未执行 ${summary.skipped} 镜`)
  } else if (summary.failed === 0) {
    ElMessage.success(`批量并发生图完成！共成功生成 ${summary.succeeded} 镜首帧并已自动保存`)
  } else {
    ElMessage.warning(`完成 ${summary.succeeded} 镜，失败 ${summary.failed} 镜，可点击失败行右侧「重试」`)
  }
}

const retrySingleShot = async (shot: StoryboardShot) => {
  if (statusMap[shot.id]?.state === 'running') return
  statusMap[shot.id] = { state: 'running' }
  try {
    const payload = await generateSingleShot(shot)
    statusMap[shot.id] = {
      state: 'done',
      previewUrl: payload.res.url,
      costMs: payload.res.costMs,
    }
    emit('shotGenerated', {
      shotId: shot.id,
      result: payload.res,
      setAsSelected: setAsSelected.value,
      usedPrompt: payload.prompt,
      refCount: payload.refCount,
    })
    ElMessage.success('单镜重试生成成功并已保存')
  } catch (err) {
    statusMap[shot.id] = {
      state: 'error',
      error: err instanceof Error ? err.message : '重试失败',
    }
    ElMessage.error(statusMap[shot.id]!.error!)
  }
}

const stopRemaining = () => {
  cancelRequested.value = true
  ElMessage.info('正在停止未开始的任务，已发起的请求完成后将自动落库')
}
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="`批量并发 AI 生成首帧 · ${episode?.title ?? ''}`"
    width="760px"
    top="5vh"
    :close-on-click-modal="!running"
    :close-on-press-escape="!running"
    @update:model-value="(val) => !running && emit('update:open', val)"
  >
    <div class="batch">
      <!-- 并发线程数与策略配置 -->
      <section class="cfg-box">
        <div class="cfg-row">
          <span class="cfg-label">
            <Icon icon="lucide:zap" />
            并发线程数
          </span>
          <ElSegmented
            v-model="concurrency"
            :options="IMAGE_CONCURRENCY_OPTIONS"
            :disabled="running"
            size="small"
          />
        </div>
        <div class="cfg-row cfg-row--checks">
          <ElCheckbox v-model="useBoundRefs" :disabled="running">
            自动附带每镜绑定的人物/场景定妆参考图（最多 3 张，防跑脸）
          </ElCheckbox>
          <ElCheckbox v-model="setAsSelected" :disabled="running">
            生成后设为当前入片主图
          </ElCheckbox>
        </div>
      </section>

      <ElAlert
        v-if="concurrency >= 4"
        type="info"
        show-icon
        :closable="false"
        title="提示：4~5 路高并发出图更快，如上游生图接口触发限流（HTTP 429），可适当调回 2~3 路并发。"
      />

      <!-- 总进度条 -->
      <section v-if="running || finishedCount > 0" class="progress-box">
        <div class="progress-box__head">
          <span>
            {{ running ? `${concurrency} 路并发执行中（当前活跃 ${activeCount} 路）…` : '本轮批量任务已结束' }}
          </span>
          <strong>成功 {{ doneCount }} / 失败 {{ errorCount }} / 共 {{ totalSelected }} 镜</strong>
        </div>
        <ElProgress
          :percentage="progressPercent"
          :status="errorCount > 0 && !running ? 'warning' : doneCount === totalSelected && totalSelected > 0 ? 'success' : undefined"
          :stroke-width="8"
        />
      </section>

      <!-- 镜头选择工具栏 -->
      <div class="pick-bar">
        <span class="pick-bar__stat">已选 {{ totalSelected }} / {{ shots.length }} 镜</span>
        <div class="pick-bar__ops">
          <ElButton size="small" plain :disabled="running" @click="selectMissingOnly">
            仅选待生首帧
          </ElButton>
          <ElButton size="small" plain :disabled="running" @click="selectAllShots">
            全选本集
          </ElButton>
          <ElButton size="small" text :disabled="running" @click="clearSelection">
            清空
          </ElButton>
        </div>
      </div>

      <!-- 镜头列表 -->
      <ul class="shot-list">
        <li
          v-for="(shot, idx) in shots"
          :key="shot.id"
          :class="['shot-row', { 'shot-row--checked': isSelected(shot.id) }]"
        >
          <ElCheckbox
            :model-value="isSelected(shot.id)"
            :disabled="running"
            @update:model-value="(val) => toggleShot(shot.id, Boolean(val))"
          />

          <div class="shot-row__thumb">
            <img
              v-if="statusMap[shot.id]?.previewUrl || getSelectedTake(shot)?.imageUrl"
              :src="statusMap[shot.id]?.previewUrl || getSelectedTake(shot)!.imageUrl"
              alt=""
            />
            <Icon v-else icon="lucide:image" class="thumb-empty-ic" />
          </div>

          <div class="shot-row__info">
            <div class="shot-row__head">
              <strong>{{ formatShotCode(idx) }}</strong>
              <ElTag v-if="hasExistingKeyframe(shot)" size="small" type="info" effect="plain">已有首帧</ElTag>
              <ElTag v-else size="small" type="warning" effect="plain">待生成</ElTag>
              <span v-if="collectBoundRefs(shot).length" class="ref-hint">
                {{ collectBoundRefs(shot).length }} 张定妆参考
              </span>
            </div>
            <p class="shot-row__desc">{{ shot.visualAction || shot.videoPrompt || '（尚未填写画面描述）' }}</p>
            <p v-if="statusMap[shot.id]?.error" class="shot-row__err">
              {{ statusMap[shot.id]?.error }}
            </p>
          </div>

          <div class="shot-row__status">
            <ElTag v-if="statusMap[shot.id]?.state === 'queued'" size="small" type="info">排队中</ElTag>
            <ElTag v-else-if="statusMap[shot.id]?.state === 'running'" size="small" type="primary">
              生成中…
            </ElTag>
            <ElTag v-else-if="statusMap[shot.id]?.state === 'done'" size="small" type="success">
              完成{{ statusMap[shot.id]?.costMs ? ` ${(statusMap[shot.id]!.costMs! / 1000).toFixed(1)}s` : '' }}
            </ElTag>
            <template v-else-if="statusMap[shot.id]?.state === 'error'">
              <ElTag size="small" type="danger">失败</ElTag>
              <ElButton size="small" link type="primary" :disabled="running" @click="retrySingleShot(shot)">
                重试
              </ElButton>
            </template>
          </div>
        </li>
      </ul>
    </div>

    <template #footer>
      <div class="foot">
        <span class="foot__hint">每生成完一镜自动保存到本集 Takes 池，无需担心中途丢失。</span>
        <div class="foot__btns">
          <ElButton v-if="running" type="warning" plain @click="stopRemaining">
            停止剩余任务
          </ElButton>
          <ElButton :disabled="running" @click="emit('update:open', false)">关闭</ElButton>
          <ElButton
            type="primary"
            :loading="running"
            :disabled="totalSelected === 0"
            @click="startBatch"
          >
            <Icon v-if="!running" icon="lucide:zap" class="btn-ic" />
            {{ running ? `并发生成中（${finishedCount}/${totalSelected}）…` : `以 ${concurrency} 路并发生成 ${totalSelected} 镜` }}
          </ElButton>
        </div>
      </div>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.batch {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.cfg-box {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
  padding: 0.85rem 1rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
}

.cfg-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.65rem;
}

.cfg-row--checks {
  justify-content: flex-start;
  gap: 0.5rem 1.25rem;
}

.cfg-label {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.progress-box {
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
  padding: 0.7rem 0.9rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.progress-box__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.progress-box__head strong {
  color: var(--color-text-primary);
}

.pick-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.pick-bar__stat {
  font-size: 0.8rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.pick-bar__ops {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
}

.shot-list {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  max-height: 22rem;
  overflow-y: auto;
  margin: 0;
  padding: 0;
  list-style: none;
}

.shot-row {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  padding: 0.55rem 0.7rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  transition: border-color 0.15s var(--ease-soft);
}

.shot-row--checked {
  border-color: color-mix(in srgb, var(--color-brand) 45%, var(--color-border));
}

.shot-row__thumb {
  width: 2.5rem;
  height: 3.3rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  overflow: hidden;
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.shot-row__thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.thumb-empty-ic {
  width: 1rem;
  height: 1rem;
  color: var(--color-text-secondary);
  opacity: 0.6;
}

.shot-row__info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.shot-row__head {
  display: flex;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.82rem;
}

.ref-hint {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.shot-row__desc {
  margin: 0;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.shot-row__err {
  margin: 0;
  font-size: 0.74rem;
  color: var(--color-danger);
}

.shot-row__status {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  flex-shrink: 0;
}

.foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.65rem;
}

.foot__hint {
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.foot__btns {
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
}

.btn-ic {
  width: 0.9rem;
  height: 0.9rem;
  margin-right: 0.25rem;
}
</style>
