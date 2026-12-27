<script setup lang="ts">
/**
 * 批量向定妆组添加多张参考图弹窗：
 * - 模式一：AI 生图（接入站内 Rova OpenAI 兼容文生图 / 参考图图生图，自动融合画风圣经与定妆词）
 * - 模式二：本地多图拖拽 / 选择上传（逐张指定镜头视角与标题）
 * - 模式三：批量贴入图片 URL（每行一张，快速接入生图工具产出的外链）
 */
import { computed, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElProgress,
  ElSegmented,
  ElSelect,
  ElTag,
  ElUpload,
  type UploadFile,
} from 'element-plus'
import { fetchImageGenStatus, generateImage } from '../../../api/ai'
import { fileToImageAsset } from '../../../api/casting'
import {
  loadImageConcurrencyPref,
  runWithConcurrency,
  saveImageConcurrencyPref,
} from '../../../utils/concurrency'
import type { ImageGenerateStatus } from '../../../types/ai'
import {
  ASPECT_RATIO_LABEL,
  SHOT_ROLE_LABEL,
  type CharacterImageAddItem,
  type CharacterImageGroup,
  type DramaAspectRatio,
  type ShotRole,
  type WorkStyleBible,
} from '../../../types/casting'

const props = defineProps<{
  open: boolean
  saving?: boolean
  groupName: string
  assetName?: string
  group?: CharacterImageGroup | null
  styleBible?: WorkStyleBible | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [items: CharacterImageAddItem[]]
}>()

interface PendingLocalItem {
  uid: string
  previewUrl: string
  fileName: string
  width?: number
  height?: number
  role: ShotRole
  label: string
  note?: string
}

const mode = ref<'ai' | 'upload' | 'url'>('upload')
const modeOptions = [
  { label: 'AI 生图', value: 'ai' },
  { label: '本地批量上传', value: 'upload' },
  { label: '贴入图片链接', value: 'url' },
]

const roleOptions = Object.entries(SHOT_ROLE_LABEL) as Array<[ShotRole, string]>
const aspectOptions = Object.entries(ASPECT_RATIO_LABEL) as Array<[DramaAspectRatio, string]>

const ROLE_PROMPT_GUIDANCE: Record<ShotRole, string> = {
  front: '正面胸上特写定妆照，清晰五官与发型细节，头顶留白完整，干净纯色背景',
  turnaround: '角色正面/侧面/背面三视图设定稿，比例统一、服饰材质与配饰细节清晰',
  full_body: '正面自然站姿全身立绘，头顶到鞋履完整入画，清晰展现服饰轮廓与配饰',
  profile: '侧面半身特写，展现侧脸轮廓、发饰与衣领质感，电影级柔和侧光',
  expression: '面部神态与情绪特写，眼神富有层次与戏剧张力',
  action: '关键动态剧照构图，极具电影镜头感与光影氛围',
  establishing: '宽阔大远景环境概念图，建筑空间层次与光影气候清晰，画面无人',
  lighting: '关键时段光线与材质氛围参考图，明暗对比富有电影质感',
  detail: '道具/材质高精度特写，纹理、划痕与光泽细节清晰，浅景深电影质感',
  other: '单幅干净高质量视觉参考图，无文字、无水印、无拼贴',
}

const defaultRole = ref<ShotRole>('front')
const pendingFiles = ref<PendingLocalItem[]>([])
const processing = ref(false)
const urlText = ref('')

// ----------------------------------------------------------------- AI 生图状态

const aiStatus = ref<ImageGenerateStatus | null>(null)
const aiPrompt = ref('')
const aiNegativePrompt = ref('')
const aiAspectRatio = ref<DramaAspectRatio>('9:16')
const aiRefImageId = ref<string>('')
const aiGenerating = ref(false)
const aiBatchCount = ref<number>(1)
const aiConcurrency = ref<number>(Math.min(4, loadImageConcurrencyPref(3)))
const aiProgressDone = ref(0)
const aiProgressTotal = ref(0)
const aiCancelRequested = ref(false)

const aiBatchCountOptions = [
  { label: '1 张', value: 1 },
  { label: '2 张', value: 2 },
  { label: '3 张', value: 3 },
  { label: '4 张', value: 4 },
]

const aiConcurrencyOptions = [
  { label: '单线程 (1)', value: 1 },
  { label: '2 路并发', value: 2 },
  { label: '3 路并发', value: 3 },
  { label: '4 路并发', value: 4 },
]

watch(aiConcurrency, (val) => {
  saveImageConcurrencyPref(val)
})

const existingGroupImages = computed(() => props.group?.images ?? [])

const buildSuggestedPrompt = (role: ShotRole) => {
  const parts: string[] = []
  const ratio = aiAspectRatio.value || props.group?.aspectRatio || props.styleBible?.aspectRatio || '9:16'
  parts.push(`画幅 ${ratio}，单幅高质量参考图，无文字、无水印、无拼贴。`)
  if (props.styleBible?.stylePrompt?.trim()) {
    parts.push(props.styleBible.stylePrompt.trim())
  }
  if (props.assetName?.trim()) {
    parts.push(`主体：${props.assetName.trim()}（${props.groupName}）。`)
  }
  if (props.group?.visualPrompt?.trim()) {
    parts.push(props.group.visualPrompt.trim())
  } else if (props.group?.description?.trim()) {
    parts.push(props.group.description.trim())
  }
  parts.push(ROLE_PROMPT_GUIDANCE[role] ?? ROLE_PROMPT_GUIDANCE.other)
  if (aiRefImageId.value) {
    parts.push('严格参考上传的定妆参考图，保持人物五官脸型、发型、服饰配色与画风高度一致。')
  }
  return parts.join('\n')
}

const refillAiPrompt = () => {
  aiPrompt.value = buildSuggestedPrompt(defaultRole.value)
  const negParts = [props.styleBible?.negativePrompt?.trim(), props.group?.negativePrompt?.trim()].filter(Boolean)
  aiNegativePrompt.value = negParts.join('，')
}

const loadAiImageStatus = async () => {
  try {
    aiStatus.value = await fetchImageGenStatus()
  } catch {
    aiStatus.value = {
      available: false,
      provider: 'rova',
      defaultSize: '1024x1792',
      supportsReferenceEdit: true,
    }
  }
}

watch(
  () => props.open,
  (isOpen) => {
    if (!isOpen) return
    mode.value = 'ai'
    defaultRole.value = 'front'
    pendingFiles.value = []
    urlText.value = ''
    aiAspectRatio.value = props.group?.aspectRatio ?? props.styleBible?.aspectRatio ?? '9:16'
    const primaryImg = props.group?.images.find((i) => i.isPrimary) ?? props.group?.images[0]
    aiRefImageId.value = primaryImg ? primaryImg.id : ''
    refillAiPrompt()
    void loadAiImageStatus()
  },
)

const onGenerateAiImage = async () => {
  if (!aiPrompt.value.trim()) {
    ElMessage.warning('请先填写生图提示词，或点击「自动拼装定妆词」')
    return
  }
  const total = Math.max(1, Math.min(4, aiBatchCount.value))
  const threads = total === 1 ? 1 : Math.min(total, aiConcurrency.value)
  const role = defaultRole.value
  const refImg = aiRefImageId.value
    ? existingGroupImages.value.find((img) => img.id === aiRefImageId.value)
    : undefined

  aiGenerating.value = true
  aiCancelRequested.value = false
  aiProgressDone.value = 0
  aiProgressTotal.value = total

  try {
    const tasks = Array.from({ length: total }, (_, idx) => idx)
    const summary = await runWithConcurrency(
      tasks,
      threads,
      () =>
        generateImage({
          prompt: aiPrompt.value.trim(),
          negativePrompt: aiNegativePrompt.value.trim() || undefined,
          aspectRatio: aiAspectRatio.value,
          referenceImages: refImg ? [refImg.url] : undefined,
        }),
      {
        isCancelled: () => aiCancelRequested.value,
        onSuccess: (_task, res) => {
          aiProgressDone.value += 1
          const seq = pendingFiles.value.length + 1
          const costSec = res.costMs ? `${(res.costMs / 1000).toFixed(1)}s` : ''
          pendingFiles.value.push({
            uid: `ai-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
            previewUrl: res.url,
            fileName: `ai-${role}-${seq}.png`,
            width: res.width ?? undefined,
            height: res.height ?? undefined,
            role,
            label: `${SHOT_ROLE_LABEL[role]} · AI ${seq}`,
            note: `AI ${res.mode === 'i2i' ? '参考图生图' : '文生图'}（${res.provider}${costSec ? ` · ${costSec}` : ''}）`,
          })
        },
        onError: (_task, err) => {
          aiProgressDone.value += 1
          ElMessage.error(err instanceof Error ? err.message : '单张 AI 生图失败')
        },
      },
    )

    if (summary.succeeded > 0) {
      ElMessage.success(
        total === 1
          ? 'AI 生图完成，已加入待保存队列'
          : `并发出图完成：成功 ${summary.succeeded} / ${total} 张${summary.failed ? `（失败 ${summary.failed} 张）` : ''}，已加入待保存队列`,
      )
    }
  } finally {
    aiGenerating.value = false
  }
}

/** 根据文件名关键词智能猜测镜头视角，减少批量标注工作量 */
const guessRoleFromName = (name: string, fallback: ShotRole): ShotRole => {
  const lower = name.toLowerCase()
  if (/三视|turnaround|sheet|3view/.test(lower)) return 'turnaround'
  if (/全身|full|costume|outfit|立绘/.test(lower)) return 'full_body'
  if (/侧|profile|side|半身/.test(lower)) return 'profile'
  if (/表情|神态|mood|expr/.test(lower)) return 'expression'
  if (/动作|剧照|action|scene|fight/.test(lower)) return 'action'
  if (/正|脸|特写|front|face|portrait/.test(lower)) return 'front'
  return fallback
}

const cleanLabelFromFileName = (name: string) => name.replace(/\.[^.]+$/, '').slice(0, 32)

const onFileChange = async (uploadFile: UploadFile) => {
  const raw = uploadFile.raw
  if (!raw) return
  if (!raw.type.startsWith('image/')) {
    ElMessage.warning(`「${raw.name}」不是图片文件，已跳过`)
    return
  }
  if (raw.size > 15 * 1024 * 1024) {
    ElMessage.warning(`「${raw.name}」超过 15MB，请先压缩后上传`)
    return
  }
  processing.value = true
  try {
    const asset = await fileToImageAsset(raw)
    pendingFiles.value.push({
      uid: `${uploadFile.uid}-${Math.random().toString(36).slice(2, 6)}`,
      previewUrl: asset.url,
      fileName: asset.fileName,
      width: asset.width,
      height: asset.height,
      role: guessRoleFromName(raw.name, defaultRole.value),
      label: cleanLabelFromFileName(raw.name),
    })
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '读取图片失败')
  } finally {
    processing.value = false
  }
}

const removePending = (uid: string) => {
  pendingFiles.value = pendingFiles.value.filter((item) => item.uid !== uid)
}

const onSubmit = () => {
  if (mode.value === 'upload' || mode.value === 'ai') {
    if (pendingFiles.value.length === 0) {
      ElMessage.warning(mode.value === 'ai' ? '请先点击「AI 生成一张」产出参考图' : '请先选择至少一张图片')
      return
    }
    const items: CharacterImageAddItem[] = pendingFiles.value.map((item) => ({
      url: item.previewUrl,
      role: item.role,
      label: item.label.trim() || SHOT_ROLE_LABEL[item.role],
      note: item.note,
      fileName: item.fileName,
      width: item.width,
      height: item.height,
    }))
    emit('submit', items)
    return
  }

  const urls = urlText.value
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean)

  if (urls.length === 0) {
    ElMessage.warning('请至少输入一个图片链接（每行一条）')
    return
  }

  const invalid = urls.find((u) => !/^(https?:\/\/|data:image\/|\/)/i.test(u))
  if (invalid) {
    ElMessage.warning(`链接格式无效：${invalid.slice(0, 48)}`)
    return
  }

  const items: CharacterImageAddItem[] = urls.map((url, idx) => ({
    url,
    role: defaultRole.value,
    label: `${SHOT_ROLE_LABEL[defaultRole.value]} ${idx + 1}`,
  }))
  emit('submit', items)
}
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="`添加多张参考图 · ${groupName}`"
    width="680px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <div class="top-bar">
      <ElSegmented v-model="mode" :options="modeOptions" />
      <div class="default-role">
        <span>默认视角</span>
        <ElSelect v-model="defaultRole" size="small" style="width: 8.5rem">
          <ElOption v-for="[val, label] in roleOptions" :key="val" :label="label" :value="val" />
        </ElSelect>
      </div>
    </div>

    <!-- AI 生图 -->
    <template v-if="mode === 'ai'">
      <ElAlert
        v-if="aiStatus && !aiStatus.available"
        title="站内 AI 生图尚未启用，请在 nebula-scribe-local.yml 中配置 nebula.scribe.image.enabled=true 与 api-key"
        type="warning"
        show-icon
        :closable="false"
        class="ai-alert"
      />

      <ElForm label-position="top" class="ai-form">
        <div class="ai-row">
          <ElFormItem label="出图画幅" class="ai-row__item">
            <ElSelect v-model="aiAspectRatio" size="default" style="width: 100%">
              <ElOption v-for="[val, label] in aspectOptions" :key="val" :label="label" :value="val" />
            </ElSelect>
          </ElFormItem>

          <ElFormItem label="一致性参考图（可选 · 图生图）" class="ai-row__item">
            <ElSelect
              v-model="aiRefImageId"
              size="default"
              clearable
              placeholder="不选则纯文生图"
              style="width: 100%"
            >
              <ElOption
                v-for="img in existingGroupImages"
                :key="img.id"
                :label="`${img.label || SHOT_ROLE_LABEL[img.role]}${img.isPrimary ? '（主参考）' : ''}`"
                :value="img.id"
              />
            </ElSelect>
          </ElFormItem>
        </div>

        <ElFormItem>
          <template #label>
            <div class="ai-prompt-label">
              <span>生图提示词</span>
              <ElButton size="small" type="primary" link @click="refillAiPrompt">
                <Icon icon="lucide:sparkles" class="btn-ic" />
                按当前视角重拼定妆词
              </ElButton>
            </div>
          </template>
          <ElInput
            v-model="aiPrompt"
            type="textarea"
            :rows="4"
            placeholder="描述角色外貌、服饰、构图、光线与画风（可点右上角自动融合画风圣经与本组定妆词）"
          />
        </ElFormItem>

        <ElFormItem label="负向排除词（可选）">
          <ElInput
            v-model="aiNegativePrompt"
            placeholder="如：文字、水印、多手指、拼贴、低清晰度"
          />
        </ElFormItem>

        <div class="ai-parallel-bar">
          <div class="ai-parallel-item">
            <span class="ai-parallel-label">本次生成张数</span>
            <ElSegmented
              v-model="aiBatchCount"
              :options="aiBatchCountOptions"
              :disabled="aiGenerating"
              size="small"
            />
          </div>
          <div class="ai-parallel-item">
            <span class="ai-parallel-label">并发线程</span>
            <ElSegmented
              v-model="aiConcurrency"
              :options="aiConcurrencyOptions"
              :disabled="aiGenerating || aiBatchCount === 1"
              size="small"
            />
          </div>
        </div>

        <ElProgress
          v-if="aiGenerating && aiProgressTotal > 1"
          :percentage="Math.round((aiProgressDone / aiProgressTotal) * 100)"
          :stroke-width="6"
          class="ai-progress"
        />

        <div class="ai-action-bar">
          <div class="ai-action-bar__meta">
            <ElTag v-if="aiStatus?.available" size="small" type="success" effect="plain">
              已接入 {{ aiStatus.provider }}
            </ElTag>
            <span class="ai-action-bar__hint">
              {{ aiRefImageId ? '将基于所选参考图执行图生图（保持同一张脸/画风）' : '文生图模式 · 多张支持多线程并行加速' }}
            </span>
          </div>
          <div class="ai-action-bar__btns">
            <ElButton
              v-if="aiGenerating && aiBatchCount > 1"
              size="small"
              type="warning"
              plain
              @click="aiCancelRequested = true"
            >
              停止剩余
            </ElButton>
            <ElButton
              type="primary"
              :loading="aiGenerating"
              :disabled="aiStatus !== null && !aiStatus.available"
              @click="onGenerateAiImage"
            >
              <Icon v-if="!aiGenerating" icon="lucide:wand-sparkles" class="btn-ic" />
              {{
                aiGenerating
                  ? aiProgressTotal > 1
                    ? `并发生成中（${aiProgressDone}/${aiProgressTotal}）…`
                    : 'AI 生成中（约 30-50 秒）…'
                  : aiBatchCount > 1
                    ? `以 ${Math.min(aiBatchCount, aiConcurrency)} 路并发生成 ${aiBatchCount} 张`
                    : 'AI 生成一张并加入队列'
              }}
            </ElButton>
          </div>
        </div>
      </ElForm>
    </template>

    <!-- 本地多图上传 -->
    <template v-else-if="mode === 'upload'">
      <ElUpload
        class="drop-zone"
        drag
        multiple
        accept="image/png,image/jpeg,image/webp,image/gif,image/avif"
        :auto-upload="false"
        :show-file-list="false"
        :on-change="onFileChange"
      >
        <div class="drop-zone__inner">
          <Icon icon="lucide:images" class="drop-zone__icon" />
          <p class="drop-zone__title">拖拽多张人物定妆图到这里，或<em>点击批量选择</em></p>
          <p class="drop-zone__hint">支持 PNG / JPG / WebP，建议一次导入正面特写、三视图、全身与神态图</p>
        </div>
      </ElUpload>
    </template>

    <!-- 链接批量添加 -->
    <ElForm v-else label-position="top">
      <ElFormItem label="图片 URL 列表（每行一张，支持批量导入）">
        <ElInput
          v-model="urlText"
          type="textarea"
          :rows="6"
          placeholder="https://example.com/character-front.png&#10;https://example.com/character-turnaround.png&#10;https://example.com/character-fullbody.png"
        />
      </ElFormItem>
    </ElForm>

    <!-- AI 生图与本地上传共用待入库队列 -->
    <div v-if="(mode === 'upload' || mode === 'ai') && pendingFiles.length" class="queue">
      <div class="queue__head">
        <span>待加入本组（{{ pendingFiles.length }} 张）</span>
        <ElButton size="small" link type="danger" @click="pendingFiles = []">清空列表</ElButton>
      </div>
      <ul class="queue__list">
        <li v-for="item in pendingFiles" :key="item.uid" class="queue__item">
          <img :src="item.previewUrl" :alt="item.label" class="queue__thumb" />
          <div class="queue__fields">
            <ElInput v-model="item.label" size="small" maxlength="40" placeholder="图片标题（如：正面定妆）" />
            <ElSelect v-model="item.role" size="small" style="width: 100%">
              <ElOption v-for="[val, label] in roleOptions" :key="val" :label="label" :value="val" />
            </ElSelect>
          </div>
          <ElButton
            size="small"
            text
            type="danger"
            title="移除"
            @click="removePending(item.uid)"
          >
            <Icon icon="lucide:trash-2" />
          </ElButton>
        </li>
      </ul>
    </div>

    <template #footer>
      <ElButton :disabled="aiGenerating" @click="emit('update:open', false)">取消</ElButton>
      <ElButton
        type="primary"
        :loading="saving || processing"
        :disabled="aiGenerating"
        @click="onSubmit"
      >
        {{ mode === 'url' ? '批量导入链接' : `确认加入（${pendingFiles.length} 张）` }}
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.top-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 1rem;
}

.default-role {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.ai-alert {
  margin-bottom: 0.85rem;
}

.ai-form {
  display: flex;
  flex-direction: column;
}

.ai-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.75rem;
}

.ai-prompt-label {
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  width: 100%;
}

.ai-action-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.7rem 0.85rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.ai-parallel-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  padding: 0.55rem 0.75rem;
  margin-bottom: 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
}

.ai-parallel-item {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
}

.ai-parallel-label {
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.ai-progress {
  margin-bottom: 0.6rem;
}

.ai-action-bar__btns {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
}

.ai-action-bar__meta {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.ai-action-bar__hint {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.btn-ic {
  width: 0.9rem;
  height: 0.9rem;
  margin-right: 0.25rem;
}

.drop-zone {
  width: 100%;
}

.drop-zone__inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.35rem;
  padding: 0.6rem 0.5rem;
}

.drop-zone__icon {
  width: 2rem;
  height: 2rem;
  color: var(--color-brand);
}

.drop-zone__title {
  font-size: 0.9rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.drop-zone__title em {
  font-style: normal;
  color: var(--color-brand);
}

.drop-zone__hint {
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.queue {
  margin-top: 1rem;
}

.queue__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.55rem;
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.queue__list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.65rem;
  max-height: 260px;
  overflow-y: auto;
  margin: 0;
  padding: 0;
  list-style: none;
}

.queue__item {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.45rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.queue__thumb {
  width: 3.1rem;
  height: 4rem;
  border-radius: var(--radius-sm);
  object-fit: cover;
  flex-shrink: 0;
  background: var(--color-bg-soft);
}

.queue__fields {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
}

@media (max-width: 640px) {
  .ai-row,
  .queue__list {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
