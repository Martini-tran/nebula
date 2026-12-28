<script setup lang="ts">
/**
 * 视频画布右侧镜头详单抽屉：
 * 聚焦单个镜头的生视频提示词、全部 Take 版本管理、上传视频/首帧或粘贴直链，
 * 与分镜台共享同一份 episode/shots 数据，改动即时同步。
 */
import { computed, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDrawer,
  ElInput,
  ElMessage,
  ElPopconfirm,
  ElTag,
} from 'element-plus'
import {
  assembleShotVideoPrompt,
  formatShotCode,
} from '../../../api/storyboard'
import { uploadScribeMedia } from '../../../api/media'
import {
  CAMERA_ANGLE_LABEL,
  CAMERA_MOVE_LABEL,
  CONTINUITY_LABEL,
  PLOT_BEAT_LABEL,
  SHOT_SIZE_LABEL,
  SHOT_STATUS_LABEL,
  VOICE_MODE_LABEL,
  type ShotTake,
  type StoryboardShot,
} from '../../../types/storyboard'
import type { LoreEntry } from '../../../types/lore'
import type { CharacterImageGroup, WorkStyleBible } from '../../../types/casting'
import type { EntityId } from '../../../types/work'
import type { ShotRefAsset } from '../types'

const props = defineProps<{
  modelValue: boolean
  workId: EntityId | null
  shot: StoryboardShot | null
  shotIndex: number
  refs: ShotRefAsset[]
  styleBible: WorkStyleBible | null
  loreMap: Map<string, LoreEntry>
  groupMap: Map<string, CharacterImageGroup>
  saving: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [val: boolean]
  savePrompt: [payload: { shotId: string; videoPrompt: string }]
  selectTake: [payload: { shotId: string; takeId: string }]
  appendTake: [payload: { shotId: string; take: ShotTake }]
  deleteTake: [payload: { shotId: string; takeId: string }]
  openVideoLightbox: [payload: { shotId: string; takeId?: string }]
  openImagePreview: [imageUrl: string]
  goStoryboard: []
}>()

const promptDraft = ref('')
const linkUrl = ref('')
const linkLabel = ref('')
const uploading = ref(false)
const fileInputRef = ref<HTMLInputElement | null>(null)

const shotCode = computed(() =>
  props.shotIndex >= 0 ? formatShotCode(props.shotIndex) : 'S--',
)

watch(
  () => props.shot,
  (shot) => {
    promptDraft.value = shot?.videoPrompt ?? ''
    linkUrl.value = ''
    linkLabel.value = ''
  },
  { immediate: true },
)

const triggerAutoAssemble = () => {
  if (!props.shot) return
  promptDraft.value = assembleShotVideoPrompt({
    shot: props.shot,
    styleBible: props.styleBible,
    loreMap: props.loreMap,
    groupMap: props.groupMap,
  })
  ElMessage.success('已按画风圣经与绑定定妆拼装生视频提示词')
}

const copyPrompt = async () => {
  const text = promptDraft.value.trim()
  if (!text) {
    ElMessage.warning('提示词为空，可先点击「自动拼装」')
    return
  }
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制生视频提示词')
  } catch {
    ElMessage.error('复制失败，请手动选中复制')
  }
}

const savePrompt = () => {
  if (!props.shot) return
  emit('savePrompt', { shotId: props.shot.id, videoPrompt: promptDraft.value.trim() })
}

const triggerUpload = () => {
  fileInputRef.value?.click()
}

const onFileChange = async (event: Event) => {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || !props.shot) return

  const isVideo = file.type.startsWith('video/') || /\.(mp4|webm|mov|m4v)$/i.test(file.name)
  const isImage = file.type.startsWith('image/') || /\.(png|jpe?g|webp|gif)$/i.test(file.name)
  if (!isVideo && !isImage) {
    ElMessage.warning('仅支持上传图片（PNG/JPG/WebP）或视频（MP4/WebM/MOV）')
    return
  }

  uploading.value = true
  try {
    const uploaded = await uploadScribeMedia(file, {
      workId: props.workId ? String(props.workId) : undefined,
      category: isVideo ? 'video' : 'storyboard',
    })
    const existingPoster =
      props.shot.takes.find((t) => t.selected && t.imageUrl)?.imageUrl ??
      props.shot.takes.find((t) => t.imageUrl)?.imageUrl ??
      ''
    const nextNum = props.shot.takes.length + 1
    const newTake: ShotTake = {
      id: `take-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      label: isVideo ? `视频版 #${nextNum}` : `首帧版 #${nextNum}`,
      kind: isVideo ? 'video' : 'keyframe',
      imageUrl: isVideo ? existingPoster : uploaded.url,
      videoUrl: isVideo ? uploaded.url : null,
      model: isVideo ? '本地上传视频' : '本地上传首帧',
      note: file.name,
      selected: true,
      createTime: new Date().toISOString(),
    }
    emit('appendTake', { shotId: props.shot.id, take: newTake })
    ElMessage.success(isVideo ? '视频已上传并设为入片主版' : '首帧已上传并设为入片主版')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '上传失败，请重试')
  } finally {
    uploading.value = false
  }
}

const addByUrl = () => {
  if (!props.shot) return
  const raw = linkUrl.value.trim()
  if (!raw) {
    ElMessage.warning('请输入有效的视频或图片直链 URL')
    return
  }
  const isVideo = /\.(mp4|webm|mov|m4v|m3u8)(\?.*)?$/i.test(raw) || raw.includes('/video/')
  const existingPoster =
    props.shot.takes.find((t) => t.selected && t.imageUrl)?.imageUrl ??
    props.shot.takes.find((t) => t.imageUrl)?.imageUrl ??
    ''
  const nextNum = props.shot.takes.length + 1
  const newTake: ShotTake = {
    id: `take-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    label: linkLabel.value.trim() || (isVideo ? `视频直链 #${nextNum}` : `首帧直链 #${nextNum}`),
    kind: isVideo ? 'video' : 'keyframe',
    imageUrl: isVideo ? existingPoster : raw,
    videoUrl: isVideo ? raw : null,
    model: isVideo ? '外部视频直链' : '外部图片直链',
    selected: true,
    createTime: new Date().toISOString(),
  }
  emit('appendTake', { shotId: props.shot.id, take: newTake })
  linkUrl.value = ''
  linkLabel.value = ''
}
</script>

<template>
  <ElDrawer
    :model-value="modelValue"
    size="min(460px, 94vw)"
    :destroy-on-close="false"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <template #header>
      <div class="ins-head">
        <ElTag size="small" type="primary" effect="dark">{{ shotCode }}</ElTag>
        <span class="ins-head__title">镜头资产与视频管理</span>
        <ElTag v-if="shot" size="small" type="info" effect="plain">
          {{ SHOT_STATUS_LABEL[shot.status] }}
        </ElTag>
      </div>
    </template>

    <div v-if="shot" class="ins-body">
      <!-- 1. 镜号与脚本速览 -->
      <section class="ins-card">
        <div class="ins-tags">
          <ElTag size="small" type="warning" effect="plain">
            {{ PLOT_BEAT_LABEL[shot.beatType] }}
          </ElTag>
          <ElTag size="small" type="info" effect="plain">
            {{ SHOT_SIZE_LABEL[shot.shotSize] }} · {{ CAMERA_MOVE_LABEL[shot.cameraMove] }} ·
            {{ CAMERA_ANGLE_LABEL[shot.cameraAngle] }}
          </ElTag>
          <ElTag size="small" effect="plain">{{ shot.durationSec }}s · 张力 {{ shot.tension }}</ElTag>
          <ElTag v-if="shot.continuity !== 'cut'" size="small" type="success" effect="plain">
            {{ CONTINUITY_LABEL[shot.continuity] }}
          </ElTag>
        </div>

        <p class="ins-action">{{ shot.visualAction || '暂无画面动作描述' }}</p>

        <div v-if="shot.dialogue" class="ins-dialogue">
          <small>{{ VOICE_MODE_LABEL[shot.voiceMode] }}</small>
          <p>“{{ shot.dialogue }}”</p>
        </div>

        <div v-if="refs.length > 0" class="ins-refs">
          <div v-for="refItem in refs" :key="refItem.key" class="ins-ref-chip">
            <img v-if="refItem.imageUrl" :src="refItem.imageUrl" :alt="refItem.name" />
            <span v-else class="ins-ref-chip__fallback">
              <Icon :icon="refItem.kind === 'location' ? 'lucide:map-pin' : 'lucide:user'" />
            </span>
            <span class="ins-ref-chip__text">
              {{ refItem.name }}
              <small v-if="refItem.groupName">· {{ refItem.groupName }}</small>
            </span>
          </div>
        </div>
      </section>

      <!-- 2. 图生视频提示词 -->
      <section class="ins-card">
        <div class="ins-section-head">
          <h4>图生视频提示词（I2V Prompt）</h4>
          <div class="ins-section-ops">
            <ElButton size="small" text type="primary" @click="triggerAutoAssemble">
              自动拼装
            </ElButton>
            <ElButton size="small" text @click="copyPrompt">复制</ElButton>
          </div>
        </div>

        <ElInput
          v-model="promptDraft"
          type="textarea"
          :rows="4"
          placeholder="填写或自动拼装动静分离的 I2V 运镜提示词..."
        />

        <div class="ins-prompt-foot">
          <ElButton size="small" type="primary" :loading="saving" @click="savePrompt">
            保存提示词
          </ElButton>
          <ElButton size="small" plain @click="emit('goStoryboard')">
            <Icon icon="lucide:external-link" class="btn-ic" />
            去分镜台编辑完整脚本
          </ElButton>
        </div>
      </section>

      <!-- 3. 上传 / 贴链新增视频或首帧 -->
      <section class="ins-card">
        <div class="ins-section-head">
          <h4>新增视频片段或首帧 Take</h4>
          <ElButton size="small" type="primary" :loading="uploading" @click="triggerUpload">
            <Icon icon="lucide:upload" class="btn-ic" />
            上传本地视频/图片
          </ElButton>
        </div>
        <input
          ref="fileInputRef"
          type="file"
          accept="video/mp4,video/webm,video/quicktime,image/png,image/jpeg,image/webp"
          class="hidden-file"
          @change="onFileChange"
        />

        <div class="ins-url-form">
          <ElInput v-model="linkUrl" size="small" clearable placeholder="粘贴 MP4/WebM 视频或首帧直链 URL..." />
          <div class="ins-url-row">
            <ElInput v-model="linkLabel" size="small" clearable placeholder="版本备注（可选，如 Kling 2.1）" />
            <ElButton size="small" plain :disabled="!linkUrl.trim()" @click="addByUrl">
              添加版本
            </ElButton>
          </div>
        </div>
      </section>

      <!-- 4. 全部 Take 版本池 -->
      <section class="ins-card">
        <div class="ins-section-head">
          <h4>抽卡版本池（{{ shot.takes.length }} 版）</h4>
        </div>

        <p v-if="shot.takes.length === 0" class="ins-empty">
          暂无首帧或视频版本，可在上方上传本地文件，或通过 MCP 推送成片。
        </p>

        <div v-else class="ins-takes">
          <article
            v-for="take in shot.takes"
            :key="take.id"
            :class="['ins-take', { 'ins-take--selected': take.selected }]"
          >
            <div class="ins-take__media">
              <video
                v-if="take.videoUrl"
                :src="take.videoUrl"
                :poster="take.imageUrl || undefined"
                controls
                playsinline
                preload="metadata"
              />
              <img
                v-else-if="take.imageUrl"
                :src="take.imageUrl"
                :alt="take.label"
                @click="emit('openImagePreview', take.imageUrl)"
              />
              <div v-else class="ins-take__blank">无媒体预览</div>
            </div>

            <div class="ins-take__meta">
              <div class="ins-take__title-row">
                <strong>{{ take.label }}</strong>
                <div class="ins-take__badges">
                  <ElTag v-if="take.videoUrl" size="small" type="success" effect="dark">视频</ElTag>
                  <ElTag v-else size="small" type="info" effect="plain">首帧</ElTag>
                  <ElTag v-if="take.selected" size="small" type="primary">入片主版</ElTag>
                </div>
              </div>
              <small v-if="take.model || take.note" class="ins-take__sub">
                {{ [take.model, take.note].filter(Boolean).join(' · ') }}
              </small>

              <div class="ins-take__ops">
                <ElButton
                  v-if="!take.selected"
                  size="small"
                  type="primary"
                  plain
                  @click="emit('selectTake', { shotId: shot.id, takeId: take.id })"
                >
                  设为主版
                </ElButton>
                <ElButton
                  v-if="take.videoUrl"
                  size="small"
                  plain
                  @click="emit('openVideoLightbox', { shotId: shot.id, takeId: take.id })"
                >
                  大屏播放
                </ElButton>
                <ElButton
                  v-else-if="take.imageUrl"
                  size="small"
                  plain
                  @click="emit('openImagePreview', take.imageUrl)"
                >
                  放大看图
                </ElButton>

                <ElPopconfirm
                  title="确认删除该版本？"
                  confirm-button-text="删除"
                  cancel-button-text="取消"
                  @confirm="emit('deleteTake', { shotId: shot.id, takeId: take.id })"
                >
                  <template #reference>
                    <ElButton size="small" type="danger" text>删除</ElButton>
                  </template>
                </ElPopconfirm>
              </div>
            </div>
          </article>
        </div>
      </section>
    </div>
  </ElDrawer>
</template>

<style scoped lang="scss">
.ins-head {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.ins-head__title {
  font-weight: 600;
  color: var(--color-text-primary);
}

.ins-body {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.ins-card {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
  padding: 0.85rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
}

.ins-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.ins-action {
  margin: 0;
  font-size: 0.88rem;
  line-height: 1.55;
  color: var(--color-text-primary);
}

.ins-dialogue {
  padding: 0.5rem 0.65rem;
  border-left: 2px solid var(--color-brand);
  background: var(--color-bg-surface);
  border-radius: 0 var(--radius-sm) var(--radius-sm) 0;
}

.ins-dialogue small {
  display: block;
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.ins-dialogue p {
  margin: 0.2rem 0 0;
  font-size: 0.85rem;
  color: var(--color-text-primary);
}

.ins-refs {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
}

.ins-ref-chip {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.22rem 0.5rem 0.22rem 0.25rem;
  border-radius: var(--radius-pill);
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  font-size: 0.76rem;
  color: var(--color-text-primary);
}

.ins-ref-chip img,
.ins-ref-chip__fallback {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  object-fit: cover;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
}

.ins-ref-chip__text small {
  color: var(--color-text-secondary);
}

.ins-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.ins-section-head h4 {
  margin: 0;
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.ins-section-ops {
  display: flex;
  align-items: center;
  gap: 0.2rem;
}

.ins-prompt-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.hidden-file {
  display: none;
}

.ins-url-form {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.ins-url-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 0.45rem;
}

.ins-empty {
  margin: 0;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.ins-takes {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.ins-take {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
  padding: 0.6rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
}

.ins-take--selected {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 1px var(--color-brand-soft);
}

.ins-take__media {
  width: 100%;
  max-height: 240px;
  border-radius: var(--radius-xs);
  overflow: hidden;
  background: var(--color-bg-elevated);
  display: flex;
  align-items: center;
  justify-content: center;
}

.ins-take__media video,
.ins-take__media img {
  width: 100%;
  max-height: 240px;
  object-fit: contain;
  cursor: pointer;
}

.ins-take__blank {
  padding: 1.5rem;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.ins-take__meta {
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
}

.ins-take__title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
}

.ins-take__title-row strong {
  font-size: 0.84rem;
  color: var(--color-text-primary);
}

.ins-take__badges {
  display: flex;
  align-items: center;
  gap: 0.25rem;
}

.ins-take__sub {
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.ins-take__ops {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.35rem;
  margin-top: 0.15rem;
}

.btn-ic {
  margin-right: 0.3rem;
}
</style>
