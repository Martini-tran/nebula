<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDrawer,
  ElEmpty,
  ElInput,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElSelect,
  ElTag,
  ElUpload,
  type UploadFile,
} from 'element-plus'
import ModelViewerStage from './ModelViewerStage.vue'
import ModelSnapshotDialog from './ModelSnapshotDialog.vue'
import {
  addModelAssetFiles,
  addModelAssetUsage,
  deleteModelAssetFile,
  downloadModelAssetFile,
  removeModelAssetUsage,
  resolveAssetUrls,
  setModelPreviewFile,
  updateModelAsset,
} from '../../api/modelAsset'
import { dataUrlToBlob } from '../../utils/modelBlobStore'
import {
  DEFAULT_MODEL_SCHEMA,
  detectModelFileFormat,
  formatFileSize,
  getAssetFacetEntries,
  getCategoryLabel,
  MODEL_FORMAT_META,
  MODEL_USAGE_TYPE_LABEL,
  SUPPORTED_MODEL_ACCEPT,
  type ModelAsset,
  type ModelAssetFile,
  type ModelSchema,
  type ModelUsageType,
} from '../../types/modelAsset'
import type { WorkListItem } from '../../types/work'

const props = defineProps<{
  visible: boolean
  asset: ModelAsset | null
  schema?: ModelSchema
  works: WorkListItem[]
}>()

const activeSchema = computed(() => props.schema ?? DEFAULT_MODEL_SCHEMA)

const emit = defineEmits<{
  (e: 'update:visible', val: boolean): void
  (e: 'updated', asset: ModelAsset): void
  (e: 'edit', asset: ModelAsset): void
  (e: 'delete', assetId: string): void
}>()

const router = useRouter()

const resolvedCoverUrl = ref<string | undefined>(undefined)
const resolvedPreviewGlbUrl = ref<string | undefined>(undefined)
const uploadingFiles = ref(false)

const snapshotDialogVisible = ref(false)
const currentSnapshotDataUrl = ref('')

const showBindWorkForm = ref(false)
const bindingWork = ref(false)
const bindForm = reactive({
  workId: '',
  usageType: 'scene_asset' as ModelUsageType,
  targetName: '',
  remark: '',
})

const refreshResolvedUrls = async (asset: ModelAsset | null) => {
  if (!asset) {
    resolvedCoverUrl.value = undefined
    resolvedPreviewGlbUrl.value = undefined
    return
  }
  const res = await resolveAssetUrls(asset)
  resolvedCoverUrl.value = res.coverUrl
  resolvedPreviewGlbUrl.value = res.previewGlbUrl
}

watch(
  () => [props.visible, props.asset?.id, props.asset?.coverUrl, props.asset?.previewGlbUrl] as const,
  ([open]) => {
    if (open) {
      void refreshResolvedUrls(props.asset)
    }
  },
  { immediate: true },
)

const hasPreviewGlb = computed(() => Boolean(props.asset?.previewGlbUrl && resolvedPreviewGlbUrl.value))

const formatDate = (iso: string) => {
  try {
    return new Date(iso).toLocaleDateString('zh-CN', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    })
  } catch {
    return iso
  }
}

const handleSupplementFile = async (uploadFile: UploadFile) => {
  if (!props.asset || !uploadFile.raw) return
  const raw = uploadFile.raw
  const format = detectModelFileFormat(raw.name)
  uploadingFiles.value = true
  try {
    const updated = await addModelAssetFiles(props.asset.id, [
      {
        file: raw,
        format,
        remark: format === 'glb' ? '网页 3D 预览版' : undefined,
      },
    ])
    emit('updated', updated)
    await refreshResolvedUrls(updated)
    ElMessage.success(
      format === 'glb'
        ? `已上传 ${raw.name} 并自动开启 3D 预览`
        : `已补充上传 ${raw.name}（可供下载）`,
    )
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '上传文件失败')
  } finally {
    uploadingFiles.value = false
  }
}

const handleSetPreview = async (file: ModelAssetFile) => {
  if (!props.asset) return
  try {
    const updated = await setModelPreviewFile(props.asset.id, file.id)
    emit('updated', updated)
    await refreshResolvedUrls(updated)
    ElMessage.success(`已切换 3D 预览文件为 ${file.fileName}`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '切换预览失败')
  }
}

const handleDownloadFile = async (file: ModelAssetFile) => {
  const ok = await downloadModelAssetFile(file)
  if (!ok) {
    ElMessage.info('该演示条目为占位文件，请上传真实本地模型文件体验原样下载')
  }
}

const handleDeleteFile = async (file: ModelAssetFile) => {
  if (!props.asset) return
  try {
    const updated = await deleteModelAssetFile(props.asset.id, file.id)
    emit('updated', updated)
    await refreshResolvedUrls(updated)
    ElMessage.success('已删除该格式文件')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '删除文件失败')
  }
}

const handleCaptureCover = async (dataUrl: string) => {
  if (!props.asset) return
  try {
    const blob = dataUrlToBlob(dataUrl)
    const file = new File([blob], `${props.asset.name}-cover.png`, { type: 'image/png' })
    const updated = await updateModelAsset(props.asset.id, { coverFile: file })
    emit('updated', updated)
    await refreshResolvedUrls(updated)
    ElMessage.success('已将当前 3D 视角设为模型封面')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '更新封面失败')
  }
}

const handleCaptureSnapshot = (dataUrl: string) => {
  currentSnapshotDataUrl.value = dataUrl
  snapshotDialogVisible.value = true
}

const handleSentToCasting = async (payload: {
  workId: string
  workTitle: string
  groupName: string
  snapshotUrl: string
  remark?: string
}) => {
  if (!props.asset) return
  try {
    const updated = await addModelAssetUsage(props.asset.id, {
      workId: payload.workId,
      workTitle: payload.workTitle,
      usageType: 'casting_ref',
      targetName: payload.groupName,
      snapshotUrl: payload.snapshotUrl,
      remark: payload.remark,
    })
    emit('updated', updated)
  } catch {
    // 忽略引用记录失败，主流程已成功
  }
}

const submitBindWork = async () => {
  if (!props.asset) return
  if (!bindForm.workId) {
    ElMessage.warning('请选择要关联的作品')
    return
  }
  const work = props.works.find((w) => String(w.id) === bindForm.workId)
  if (!work) return
  bindingWork.value = true
  try {
    const updated = await addModelAssetUsage(props.asset.id, {
      workId: work.id,
      workTitle: work.title,
      usageType: bindForm.usageType,
      targetName: bindForm.targetName.trim() || undefined,
      remark: bindForm.remark.trim() || undefined,
    })
    emit('updated', updated)
    bindForm.workId = ''
    bindForm.targetName = ''
    bindForm.remark = ''
    showBindWorkForm.value = false
    ElMessage.success(`已关联到作品《${work.title}》`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '关联作品失败')
  } finally {
    bindingWork.value = false
  }
}

const handleRemoveUsage = async (usageId: string) => {
  if (!props.asset) return
  try {
    const updated = await removeModelAssetUsage(props.asset.id, usageId)
    emit('updated', updated)
    ElMessage.success('已移除该作品引用记录')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '移除失败')
  }
}

const jumpToWork = (workId: string | number) => {
  emit('update:visible', false)
  void router.push(`/works/${workId}`)
}
</script>

<template>
  <ElDrawer
    :model-value="visible"
    size="min(1160px, 94vw)"
    :title="asset?.name || '3D 模型资产详情'"
    destroy-on-close
    @update:model-value="emit('update:visible', $event)"
  >
    <div v-if="asset" class="detail-layout">
      <!-- 左侧：.glb 3D 预览舞台 或 无 .glb 备注说明展示 -->
      <div class="detail-layout__stage">
        <ModelViewerStage
          v-if="hasPreviewGlb && resolvedPreviewGlbUrl"
          :src="resolvedPreviewGlbUrl"
          :alt="asset.name"
          :poster="resolvedCoverUrl"
          @capture-cover="handleCaptureCover"
          @capture-snapshot="handleCaptureSnapshot"
        />

        <div v-else class="detail-fallback">
          <div v-if="resolvedCoverUrl" class="detail-fallback__cover">
            <img :src="resolvedCoverUrl" :alt="asset.name" />
          </div>

          <div class="detail-fallback__card">
            <div class="detail-fallback__badge">
              <Icon icon="lucide:file-text" />
              <span>未上传 .glb 预览文件 · 展示模型说明与备注</span>
            </div>
            <h3 class="detail-fallback__title">{{ asset.name }}</h3>
            <p class="detail-fallback__desc">
              {{ asset.description || '暂无说明文字，可点击右侧「编辑」补充模型使用说明。' }}
            </p>
            <div class="detail-fallback__cta">
              <ElUpload
                :auto-upload="false"
                :show-file-list="false"
                accept=".glb"
                :on-change="handleSupplementFile"
              >
                <ElButton type="primary" :loading="uploadingFiles">
                  <Icon icon="lucide:box" class="detail-icon" />
                  <span>补充上传 .glb 开启 3D 预览</span>
                </ElButton>
              </ElUpload>
              <span class="detail-fallback__tip">
                在 Blender 中点击「文件 → 导出 → glTF 2.0 (.glb)」即可导出标准预览文件
              </span>
            </div>
          </div>
        </div>
      </div>

      <!-- 右侧：基础信息、多格式下载列表、关联作品追踪 -->
      <div class="detail-layout__sidebar">
        <section class="detail-panel">
          <div class="detail-panel__head">
            <div class="detail-panel__meta-tags">
              <ElTag size="small" type="primary">
                {{ getCategoryLabel(asset.category, activeSchema.categories) }}
              </ElTag>
              <ElTag v-if="asset.previewGlbUrl" size="small" type="success">支持 3D 预览</ElTag>
              <ElTag v-else size="small" type="info">仅文档与下载</ElTag>
            </div>
            <div class="detail-panel__actions">
              <ElButton size="small" plain @click="emit('edit', asset)">
                <Icon icon="lucide:pencil" class="detail-icon" />
                <span>编辑</span>
              </ElButton>
              <ElPopconfirm
                title="确认删除该 3D 模型资产及其所有挂载文件？"
                confirm-button-text="确认删除"
                cancel-button-text="取消"
                @confirm="emit('delete', asset.id)"
              >
                <template #reference>
                  <ElButton size="small" type="danger" plain>
                    <Icon icon="lucide:trash-2" />
                  </ElButton>
                </template>
              </ElPopconfirm>
            </div>
          </div>

          <div v-if="asset.source" class="detail-panel__source">
            <Icon icon="lucide:compass" />
            <span>来源：{{ asset.source }}</span>
            <span class="detail-panel__dot">·</span>
            <span>更新于 {{ formatDate(asset.updatedAt) }}</span>
          </div>

          <div v-if="getAssetFacetEntries(asset, activeSchema.facets).length > 0" class="detail-panel__tags">
            <ElTag
              v-for="entry in getAssetFacetEntries(asset, activeSchema.facets)"
              :key="entry.key"
              size="small"
              type="primary"
              effect="plain"
            >
              {{ entry.facetLabel }}：{{ entry.valueLabel }}
            </ElTag>
          </div>

          <div v-if="asset.tags.length > 0" class="detail-panel__tags">
            <ElTag v-for="tag in asset.tags" :key="tag" size="small" type="info" effect="plain">
              {{ tag }}
            </ElTag>
          </div>

          <div v-if="hasPreviewGlb && asset.description" class="detail-panel__desc">
            {{ asset.description }}
          </div>
        </section>

        <!-- 多格式文件下载列表 -->
        <section class="detail-panel">
          <div class="detail-panel__head">
            <h4 class="detail-panel__title">
              <Icon icon="lucide:folder-down" />
              <span>模型文件与下载（{{ asset.files.length }}）</span>
            </h4>
            <ElUpload
              :auto-upload="false"
              :show-file-list="false"
              :accept="SUPPORTED_MODEL_ACCEPT"
              :on-change="handleSupplementFile"
            >
              <ElButton size="small" plain :loading="uploadingFiles">
                <Icon icon="lucide:plus" class="detail-icon" />
                <span>补充格式</span>
              </ElButton>
            </ElUpload>
          </div>

          <div v-if="asset.files.length > 0" class="file-list">
            <div v-for="file in asset.files" :key="file.id" class="file-row">
              <div class="file-row__main">
                <div class="file-row__top">
                  <ElTag size="small" :type="MODEL_FORMAT_META[file.format].tagType">
                    {{ MODEL_FORMAT_META[file.format].label }}
                  </ElTag>
                  <span class="file-row__name" :title="file.fileName">{{ file.fileName }}</span>
                  <ElTag v-if="file.isPreview" size="small" type="success" effect="dark">预览源</ElTag>
                </div>
                <div class="file-row__sub">
                  <span>{{ formatFileSize(file.fileSize) }}</span>
                  <span v-if="file.remark">· {{ file.remark }}</span>
                </div>
              </div>

              <div class="file-row__ops">
                <ElButton
                  v-if="file.format === 'glb' && !file.isPreview"
                  size="small"
                  text
                  type="primary"
                  @click="handleSetPreview(file)"
                >
                  设为预览
                </ElButton>
                <ElButton size="small" plain @click="handleDownloadFile(file)">
                  <Icon icon="lucide:download" />
                </ElButton>
                <ElPopconfirm
                  title="确认删除该格式文件？"
                  confirm-button-text="删除"
                  cancel-button-text="取消"
                  @confirm="handleDeleteFile(file)"
                >
                  <template #reference>
                    <ElButton size="small" text type="danger">
                      <Icon icon="lucide:trash-2" />
                    </ElButton>
                  </template>
                </ElPopconfirm>
              </div>
            </div>
          </div>

          <ElEmpty v-else description="暂未挂载模型文件" :image-size="56" />
        </section>

        <!-- 关联作品列表（哪些作品使用了该模型） -->
        <section class="detail-panel">
          <div class="detail-panel__head">
            <h4 class="detail-panel__title">
              <Icon icon="lucide:clapperboard" />
              <span>使用该模型的作品（{{ asset.usages.length }}）</span>
            </h4>
            <ElButton size="small" plain @click="showBindWorkForm = !showBindWorkForm">
              <Icon :icon="showBindWorkForm ? 'lucide:x' : 'lucide:link'" class="detail-icon" />
              <span>{{ showBindWorkForm ? '收起' : '关联作品' }}</span>
            </ElButton>
          </div>

          <div v-if="showBindWorkForm" class="bind-form">
            <ElSelect
              v-model="bindForm.workId"
              size="small"
              placeholder="选择使用该模型的作品"
              style="width: 100%"
              filterable
            >
              <ElOption
                v-for="w in works"
                :key="String(w.id)"
                :label="w.title"
                :value="String(w.id)"
              />
            </ElSelect>
            <div class="bind-form__row">
              <ElSelect v-model="bindForm.usageType" size="small" style="width: 120px">
                <ElOption label="场景建模" value="scene_asset" />
                <ElOption label="定妆参考" value="casting_ref" />
                <ElOption label="分镜构图" value="storyboard_ref" />
                <ElOption label="手动关联" value="manual" />
              </ElSelect>
              <ElInput
                v-model="bindForm.targetName"
                size="small"
                placeholder="如：第 1 集 / 主角定妆组（选填）"
              />
            </div>
            <ElInput
              v-model="bindForm.remark"
              size="small"
              placeholder="使用备注（选填）"
            />
            <div class="bind-form__actions">
              <ElButton size="small" @click="showBindWorkForm = false">取消</ElButton>
              <ElButton size="small" type="primary" :loading="bindingWork" @click="submitBindWork">
                确认关联
              </ElButton>
            </div>
          </div>

          <div v-if="asset.usages.length > 0" class="usage-list">
            <div v-for="usage in asset.usages" :key="usage.id" class="usage-item">
              <div class="usage-item__top">
                <ElButton link type="primary" @click="jumpToWork(usage.workId)">
                  <Icon icon="lucide:book-open" class="detail-icon" />
                  <span>{{ usage.workTitle }}</span>
                </ElButton>
                <div class="usage-item__right">
                  <ElTag size="small" type="info">{{ MODEL_USAGE_TYPE_LABEL[usage.usageType] }}</ElTag>
                  <ElPopconfirm
                    title="移除该作品使用记录？"
                    confirm-button-text="移除"
                    cancel-button-text="取消"
                    @confirm="handleRemoveUsage(usage.id)"
                  >
                    <template #reference>
                      <ElButton size="small" text type="danger">
                        <Icon icon="lucide:x" />
                      </ElButton>
                    </template>
                  </ElPopconfirm>
                </div>
              </div>
              <div v-if="usage.targetName || usage.remark" class="usage-item__meta">
                <span v-if="usage.targetName" class="usage-item__target">{{ usage.targetName }}</span>
                <span v-if="usage.remark">{{ usage.remark }}</span>
              </div>
              <div class="usage-item__time">{{ formatDate(usage.createdAt) }}</div>
            </div>
          </div>

          <ElEmpty v-else description="暂无作品引用，可点击右上角关联作品或在 3D 预览中截图发送至定妆" :image-size="52" />
        </section>
      </div>
    </div>

    <ModelSnapshotDialog
      v-model:visible="snapshotDialogVisible"
      :snapshot-data-url="currentSnapshotDataUrl"
      :asset-name="asset?.name || ''"
      :works="works"
      @sent-to-casting="handleSentToCasting"
    />
  </ElDrawer>
</template>

<style scoped lang="scss">
.detail-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(320px, 1fr);
  gap: 20px;
  height: 100%;
  min-height: 540px;

  &__stage {
    min-width: 0;
    display: flex;
    flex-direction: column;
  }

  &__sidebar {
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 16px;
    overflow-y: auto;
    padding-right: 4px;
  }
}

.detail-fallback {
  display: flex;
  flex-direction: column;
  gap: 16px;
  height: 100%;

  &__cover {
    width: 100%;
    max-height: 280px;
    border-radius: var(--radius-xl);
    border: 1px solid var(--color-border);
    overflow: hidden;
    background: var(--color-bg-soft);

    img {
      width: 100%;
      height: 100%;
      object-fit: cover;
      display: block;
    }
  }

  &__card {
    flex: 1;
    display: flex;
    flex-direction: column;
    gap: 14px;
    padding: 24px;
    border-radius: var(--radius-xl);
    border: 1px dashed var(--color-border-strong);
    background: var(--color-bg-soft);
  }

  &__badge {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    width: fit-content;
    padding: 4px 10px;
    border-radius: 999px;
    background: var(--color-brand-soft);
    color: var(--color-brand);
    font-size: 12px;
    font-weight: 500;
  }

  &__title {
    margin: 0;
    font-size: 18px;
    font-weight: 600;
    color: var(--color-text-primary);
  }

  &__desc {
    margin: 0;
    font-size: 14px;
    line-height: 1.75;
    color: var(--color-text-primary);
    white-space: pre-wrap;
    flex: 1;
  }

  &__cta {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
    padding-top: 12px;
    border-top: 1px solid var(--color-border);
  }

  &__tip {
    font-size: 12px;
    color: var(--color-text-secondary);
  }
}

.detail-panel {
  padding: 14px 16px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  display: flex;
  flex-direction: column;
  gap: 12px;

  &__head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
  }

  &__title {
    margin: 0;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 14px;
    font-weight: 600;
    color: var(--color-text-primary);
  }

  &__meta-tags,
  &__actions,
  &__tags {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 6px;
  }

  &__source {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 6px;
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__dot {
    opacity: 0.5;
  }

  &__desc {
    font-size: 13px;
    line-height: 1.65;
    color: var(--color-text-secondary);
    white-space: pre-wrap;
  }
}

.file-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.file-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px 10px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);

  &__main {
    min-width: 0;
    flex: 1;
  }

  &__top {
    display: flex;
    align-items: center;
    gap: 6px;
  }

  &__name {
    font-size: 13px;
    font-weight: 500;
    color: var(--color-text-primary);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__sub {
    margin-top: 3px;
    font-size: 11px;
    color: var(--color-text-secondary);
  }

  &__ops {
    display: flex;
    align-items: center;
    gap: 4px;
    flex-shrink: 0;
  }
}

.bind-form {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);

  &__row {
    display: flex;
    gap: 8px;
  }

  &__actions {
    display: flex;
    justify-content: flex-end;
    gap: 6px;
  }
}

.usage-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.usage-item {
  padding: 10px 12px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);

  &__top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
  }

  &__right {
    display: flex;
    align-items: center;
    gap: 4px;
  }

  &__meta {
    margin-top: 4px;
    font-size: 12px;
    color: var(--color-text-secondary);
    display: flex;
    flex-direction: column;
    gap: 2px;
  }

  &__target {
    color: var(--color-text-primary);
    font-weight: 500;
  }

  &__time {
    margin-top: 4px;
    font-size: 11px;
    color: var(--color-text-secondary);
    opacity: 0.8;
  }
}

.detail-icon {
  margin-right: 4px;
}

@media (max-width: 920px) {
  .detail-layout {
    grid-template-columns: 1fr;
  }
}
</style>
