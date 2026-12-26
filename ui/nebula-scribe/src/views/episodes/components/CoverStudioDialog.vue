<script setup lang="ts">
/**
 * 剧集竖版封面与平台安全区预览弹窗（9:16）：
 * - 支持上传本地竖版海报、或一键选取本集任意分镜的首帧图作为封面
 * - 实时叠加「抖音 / 红果」与「微信视频号」真实 UI 遮挡安全区参考线，防止标题花字被点赞栏与字幕区遮挡
 */
import { computed, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElSegmented,
  ElUpload,
  type UploadFile,
} from 'element-plus'
import { fileToImageAsset } from '../../../api/casting'
import { formatShotCode, getSelectedTake } from '../../../api/storyboard'
import type { StoryboardEpisode } from '../../../types/storyboard'
import type { EpisodeDistributionMeta } from '../../../types/episode'

const props = defineProps<{
  open: boolean
  saving?: boolean
  episode: StoryboardEpisode | null
  meta: EpisodeDistributionMeta | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  save: [payload: { coverUrl: string | null; coverTitle: string }]
}>()

const coverUrl = ref<string>('')
const coverTitle = ref<string>('')
const safeZone = ref<'douyin' | 'wechat' | 'none'>('douyin')
const safeZoneOptions = [
  { label: '抖音 / 红果', value: 'douyin' },
  { label: '微信视频号', value: 'wechat' },
  { label: '隐藏参考线', value: 'none' },
]

watch(
  () => [props.open, props.meta, props.episode] as const,
  ([isOpen, meta, ep]) => {
    if (!isOpen) return
    coverUrl.value = meta?.coverUrl ?? ''
    coverTitle.value = meta?.coverTitle ?? ep?.title ?? ''
    safeZone.value = 'douyin'
  },
  { immediate: true },
)

const shotFrames = computed(() => {
  if (!props.episode) return []
  return props.episode.shots
    .map((shot, idx) => ({
      id: shot.id,
      code: formatShotCode(idx),
      url: getSelectedTake(shot)?.imageUrl ?? '',
    }))
    .filter((item) => Boolean(item.url))
})

const onUploadCover = async (uploadFile: UploadFile) => {
  const raw = uploadFile.raw
  if (!raw || !raw.type.startsWith('image/')) {
    ElMessage.warning('请上传图片文件')
    return
  }
  try {
    const asset = await fileToImageAsset(raw)
    coverUrl.value = asset.url
    ElMessage.success('已载入竖版封面预览')
  } catch {
    ElMessage.error('读取封面图失败')
  }
}

const onSave = () => {
  emit('save', {
    coverUrl: coverUrl.value || null,
    coverTitle: coverTitle.value.trim(),
  })
}
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="`剧集竖版封面与安全区预览 · ${episode?.title ?? ''}`"
    width="680px"
    top="6vh"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <div class="cover-studio">
      <!-- 左侧 9:16 手机预览框 + 安全区遮罩 -->
      <div class="phone-preview">
        <div class="phone-screen">
          <img v-if="coverUrl" :src="coverUrl" alt="剧集封面预览" class="phone-img" />
          <div v-else class="phone-empty">
            <Icon icon="lucide:image" />
            <span>暂无封面图</span>
          </div>

          <div v-if="coverTitle" class="cover-headline">
            <span>{{ coverTitle }}</span>
          </div>

          <!-- 平台 UI 遮挡安全区参考线 -->
          <template v-if="safeZone !== 'none'">
            <div class="zone zone--top">顶部状态栏 / 返回区</div>
            <div
              :class="['zone', 'zone--right', { 'zone--right-wechat': safeZone === 'wechat' }]"
            >
              <span>点赞</span>
              <span>评论</span>
              <span>追剧</span>
              <span>转发</span>
            </div>
            <div
              :class="['zone', 'zone--bottom', { 'zone--bottom-wechat': safeZone === 'wechat' }]"
            >
              {{ safeZone === 'douyin' ? '抖音/红果 标题 · 选集条 · 进度条遮挡区' : '视频号 账号 · 文案 · 底部导航遮挡区' }}
            </div>
          </template>
        </div>
      </div>

      <!-- 右侧控制面板 -->
      <div class="cover-controls">
        <ElForm label-position="top">
          <ElFormItem label="平台安全区参考线">
            <ElSegmented v-model="safeZone" :options="safeZoneOptions" size="small" block />
          </ElFormItem>

          <ElFormItem label="封面主标题花字（建议控制在 12 字内并避开红色遮挡区）">
            <ElInput v-model="coverTitle" maxlength="32" placeholder="如：子时漏更 · 被吃掉的时辰" />
          </ElFormItem>

          <ElFormItem label="上传自定义竖版海报（建议 9:16）">
            <div class="upload-row">
              <ElUpload
                accept="image/*"
                :auto-upload="false"
                :show-file-list="false"
                :on-change="onUploadCover"
              >
                <ElButton type="primary" plain size="small">
                  <Icon icon="lucide:upload" class="btn-ic" />
                  选择本地图片
                </ElButton>
              </ElUpload>
              <ElButton v-if="coverUrl" size="small" text type="danger" @click="coverUrl = ''">
                清空封面
              </ElButton>
            </div>
          </ElFormItem>

          <ElFormItem v-if="shotFrames.length" label="或一键选用本集分镜首帧图">
            <div class="frame-picks">
              <button
                v-for="frame in shotFrames"
                :key="frame.id"
                type="button"
                :class="['frame-pick', { 'frame-pick--active': coverUrl === frame.url }]"
                @click="coverUrl = frame.url"
              >
                <img :src="frame.url" :alt="frame.code" />
                <span>{{ frame.code }}</span>
              </button>
            </div>
          </ElFormItem>
        </ElForm>
      </div>
    </div>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" :loading="saving" @click="onSave">保存剧集封面</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.cover-studio {
  display: grid;
  grid-template-columns: 15.5rem minmax(0, 1fr);
  gap: 1.25rem;
  align-items: start;
}

.phone-screen {
  position: relative;
  width: 100%;
  aspect-ratio: 9 / 16;
  border-radius: var(--radius-lg);
  overflow: hidden;
  border: 2px solid var(--color-border-strong);
  background: var(--color-bg-elevated);
  box-shadow: var(--shadow-md);
}

.phone-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.phone-empty {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.4rem;
  color: var(--color-text-secondary);
  font-size: 0.82rem;
}

.phone-empty svg {
  width: 2rem;
  height: 2rem;
}

.cover-headline {
  position: absolute;
  left: 0.85rem;
  right: 3.1rem;
  top: 44%;
  padding: 0.35rem 0.55rem;
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--color-bg-elevated) 68%, transparent);
  color: var(--color-on-brand);
  font-family: var(--font-serif);
  font-size: 0.94rem;
  font-weight: 800;
  line-height: 1.35;
}

.zone {
  position: absolute;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 0.62rem;
  font-weight: 700;
  color: var(--color-on-danger);
  background: color-mix(in srgb, var(--color-danger) 28%, transparent);
  border: 1px dashed color-mix(in srgb, var(--color-danger) 80%, transparent);
  pointer-events: none;
  text-align: center;
  padding: 0.2rem;
}

.zone--top {
  top: 0;
  left: 0;
  right: 0;
  height: 11%;
}

.zone--right {
  right: 0;
  bottom: 22%;
  width: 18%;
  height: 36%;
  flex-direction: column;
  gap: 0.35rem;
}

.zone--right-wechat {
  bottom: 19%;
  height: 32%;
}

.zone--bottom {
  left: 0;
  right: 0;
  bottom: 0;
  height: 22%;
}

.zone--bottom-wechat {
  height: 19%;
}

.upload-row {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.btn-ic {
  width: 0.88rem;
  height: 0.88rem;
  margin-right: 0.25rem;
}

.frame-picks {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.45rem;
  width: 100%;
}

.frame-pick {
  position: relative;
  padding: 0;
  border: 1.5px solid var(--color-border);
  border-radius: var(--radius-sm);
  overflow: hidden;
  aspect-ratio: 3 / 4;
  cursor: pointer;
  background: var(--color-bg-soft);
}

.frame-pick--active {
  border-color: var(--color-brand);
}

.frame-pick img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.frame-pick span {
  position: absolute;
  left: 0.2rem;
  bottom: 0.2rem;
  padding: 0.05rem 0.28rem;
  border-radius: 3px;
  background: color-mix(in srgb, var(--color-bg-elevated) 75%, transparent);
  color: var(--color-on-brand);
  font-size: 0.65rem;
  font-weight: 700;
}

@media (max-width: 640px) {
  .cover-studio {
    grid-template-columns: minmax(0, 1fr);
  }

  .phone-preview {
    max-width: 14rem;
    margin: 0 auto;
  }
}
</style>
