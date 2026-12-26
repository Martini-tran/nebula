<script setup lang="ts">
/**
 * 批量向定妆组添加多张参考图弹窗：
 * - 模式一：本地多图拖拽 / 选择上传（逐张指定镜头视角与标题）
 * - 模式二：批量贴入图片 URL（每行一张，快速接入生图工具产出的外链）
 */
import { ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElSegmented,
  ElSelect,
  ElUpload,
  type UploadFile,
} from 'element-plus'
import { fileToImageAsset } from '../../../api/casting'
import {
  SHOT_ROLE_LABEL,
  type CharacterImageAddItem,
  type ShotRole,
} from '../../../types/casting'

const props = defineProps<{
  open: boolean
  saving?: boolean
  groupName: string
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
}

const mode = ref<'upload' | 'url'>('upload')
const modeOptions = [
  { label: '本地批量上传', value: 'upload' },
  { label: '贴入图片链接', value: 'url' },
]

const roleOptions = Object.entries(SHOT_ROLE_LABEL) as Array<[ShotRole, string]>

const defaultRole = ref<ShotRole>('front')
const pendingFiles = ref<PendingLocalItem[]>([])
const processing = ref(false)
const urlText = ref('')

watch(
  () => props.open,
  (isOpen) => {
    if (!isOpen) return
    mode.value = 'upload'
    defaultRole.value = 'front'
    pendingFiles.value = []
    urlText.value = ''
  },
)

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
  if (mode.value === 'upload') {
    if (pendingFiles.value.length === 0) {
      ElMessage.warning('请先选择至少一张图片')
      return
    }
    const items: CharacterImageAddItem[] = pendingFiles.value.map((item) => ({
      url: item.previewUrl,
      role: item.role,
      label: item.label.trim() || SHOT_ROLE_LABEL[item.role],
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
    width="640px"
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

    <!-- 本地多图上传 -->
    <template v-if="mode === 'upload'">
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

      <div v-if="pendingFiles.length" class="queue">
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

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton
        type="primary"
        :loading="saving || processing"
        @click="onSubmit"
      >
        {{ mode === 'upload' ? `确认加入（${pendingFiles.length} 张）` : '批量导入链接' }}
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
  .queue__list {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
