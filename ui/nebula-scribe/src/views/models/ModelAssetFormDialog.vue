<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElSelect,
  ElTag,
  ElUpload,
  type UploadFile,
} from 'element-plus'
import {
  DEFAULT_MODEL_SCHEMA,
  detectModelFileFormat,
  formatFileSize,
  getFacetDefinitionsForCategory,
  MODEL_FORMAT_META,
  SUPPORTED_MODEL_ACCEPT,
  type ModelAsset,
  type ModelAssetCategory,
  type ModelAssetFileDraft,
  type ModelAssetSavePayload,
  type ModelSchema,
} from '../../types/modelAsset'

const props = defineProps<{
  visible: boolean
  editingAsset?: ModelAsset | null
  schema?: ModelSchema
  submitting?: boolean
}>()

const emit = defineEmits<{
  (e: 'update:visible', val: boolean): void
  (e: 'submit', payload: ModelAssetSavePayload): void
}>()

const isEdit = computed(() => Boolean(props.editingAsset))
const activeSchema = computed(() => props.schema ?? DEFAULT_MODEL_SCHEMA)
const categoryOptions = computed(() =>
  activeSchema.value.categories.filter((c) => c.enabled !== false),
)

const form = reactive({
  name: '',
  category: 'character' as ModelAssetCategory,
  facets: {} as Record<string, string>,
  tags: [] as string[],
  description: '',
  source: '',
})

const currentFacetDefs = computed(() =>
  getFacetDefinitionsForCategory(form.category, activeSchema.value.facets),
)

const tagInput = ref('')
const coverFile = ref<File | null>(null)
const coverPreviewUrl = ref<string>('')
const fileDrafts = ref<ModelAssetFileDraft[]>([])

const resetForm = () => {
  if (props.editingAsset) {
    form.name = props.editingAsset.name
    form.category = props.editingAsset.category
    form.facets = { ...(props.editingAsset.facets ?? {}) }
    form.tags = [...props.editingAsset.tags]
    form.description = props.editingAsset.description
    form.source = props.editingAsset.source ?? ''
    coverPreviewUrl.value = props.editingAsset.coverUrl ?? ''
  } else {
    form.name = ''
    form.category = categoryOptions.value[0]?.value ?? 'character'
    form.facets = {}
    form.tags = []
    form.description = ''
    form.source = 'Blender 导出'
    coverPreviewUrl.value = ''
  }
  tagInput.value = ''
  coverFile.value = null
  fileDrafts.value = []
}

watch(
  () => form.category,
  (nextCategory) => {
    const validKeys = new Set(
      getFacetDefinitionsForCategory(nextCategory, activeSchema.value.facets).map((d) => d.key),
    )
    for (const key of Object.keys(form.facets)) {
      if (!validKeys.has(key)) {
        delete form.facets[key]
      }
    }
  },
)

watch(
  () => props.visible,
  (open) => {
    if (open) resetForm()
  },
)

const addTag = () => {
  const val = tagInput.value.trim()
  if (!val) return
  if (!form.tags.includes(val)) {
    form.tags.push(val)
  }
  tagInput.value = ''
}

const removeTag = (tag: string) => {
  form.tags = form.tags.filter((t) => t !== tag)
}

const handleCoverChange = (uploadFile: UploadFile) => {
  const raw = uploadFile.raw
  if (!raw) return
  coverFile.value = raw
  coverPreviewUrl.value = URL.createObjectURL(raw)
}

const handleModelFileChange = (uploadFile: UploadFile) => {
  const raw = uploadFile.raw
  if (!raw) return
  const exists = fileDrafts.value.some((d) => d.file.name === raw.name && d.file.size === raw.size)
  if (exists) return
  const format = detectModelFileFormat(raw.name)
  fileDrafts.value.push({
    file: raw,
    format,
    remark: format === 'glb' ? '网页 3D 预览版' : '',
  })
  if (!form.name.trim()) {
    form.name = raw.name.replace(/\.[^.]+$/, '')
  }
}

const removeDraftFile = (index: number) => {
  fileDrafts.value.splice(index, 1)
}

const hasGlbInDraft = computed(() => fileDrafts.value.some((d) => d.format === 'glb'))

const handleSubmit = () => {
  if (!form.name.trim()) {
    ElMessage.warning('请填写模型名称')
    return
  }
  if (!form.description.trim() && !isEdit.value && !hasGlbInDraft.value) {
    ElMessage.warning('未上传 .glb 预览文件时，请填写说明与备注以便展示')
    return
  }
  const cleanFacets: Record<string, string> = {}
  for (const def of currentFacetDefs.value) {
    const val = form.facets[def.key]
    if (val) cleanFacets[def.key] = val
  }
  emit('submit', {
    name: form.name.trim(),
    category: form.category,
    facets: Object.keys(cleanFacets).length > 0 ? cleanFacets : undefined,
    tags: [...form.tags],
    description: form.description.trim(),
    source: form.source.trim() || undefined,
    coverFile: coverFile.value,
    files: isEdit.value ? undefined : [...fileDrafts.value],
  })
}
</script>

<template>
  <ElDialog
    :model-value="visible"
    :title="isEdit ? '编辑 3D 模型资产' : '上传 3D 模型资产'"
    width="660px"
    destroy-on-close
    @update:model-value="emit('update:visible', $event)"
  >
    <ElForm label-position="top" class="model-form">
      <div class="model-form__grid">
        <ElFormItem label="模型名称" required>
          <ElInput v-model="form.name" placeholder="如：赛博机甲主角 / 雨夜旧巷场景" clearable />
        </ElFormItem>
        <ElFormItem label="资产分类" required>
          <ElSelect v-model="form.category" style="width: 100%">
            <ElOption
              v-for="item in categoryOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </ElSelect>
        </ElFormItem>
      </div>

      <!-- 分类联动多维属性（用于列表多条件筛选） -->
      <div v-if="currentFacetDefs.length > 0" class="model-form__facets">
        <div class="model-form__facets-title">分类筛选属性（可选，用于多条件精准检索）</div>
        <div class="model-form__facets-grid">
          <ElFormItem
            v-for="def in currentFacetDefs"
            :key="def.key"
            :label="def.label"
            class="model-form__facet-item"
          >
            <ElSelect
              v-model="form.facets[def.key]"
              clearable
              :placeholder="`选择${def.label}`"
              style="width: 100%"
            >
              <ElOption
                v-for="opt in def.options"
                :key="opt.value"
                :label="opt.label"
                :value="opt.value"
              />
            </ElSelect>
          </ElFormItem>
        </div>
      </div>

      <div class="model-form__grid">
        <ElFormItem label="来源说明（可选）">
          <ElInput v-model="form.source" placeholder="如：Blender 4.2 自建 / Mixamo / Sketchfab" clearable />
        </ElFormItem>
        <ElFormItem label="封面图（可选，上传 .glb 后也可一键截封面）">
          <div class="model-form__cover-row">
            <ElUpload
              :auto-upload="false"
              :show-file-list="false"
              accept="image/*"
              :on-change="handleCoverChange"
            >
              <ElButton size="small" plain>
                <Icon icon="lucide:image-plus" class="model-form__icon" />
                <span>{{ coverPreviewUrl ? '更换封面' : '选择封面图' }}</span>
              </ElButton>
            </ElUpload>
            <img v-if="coverPreviewUrl && !coverPreviewUrl.startsWith('idb://')" :src="coverPreviewUrl" class="model-form__cover-thumb" alt="封面预览" />
          </div>
        </ElFormItem>
      </div>

      <ElFormItem label="标签">
        <div class="model-form__tags">
          <ElTag
            v-for="tag in form.tags"
            :key="tag"
            closable
            type="info"
            @close="removeTag(tag)"
          >
            {{ tag }}
          </ElTag>
          <ElInput
            v-model="tagInput"
            size="small"
            style="width: 180px"
            placeholder="输入标签后回车添加"
            @keyup.enter.prevent="addTag"
            @blur="addTag"
          />
        </div>
      </ElFormItem>

      <ElFormItem label="说明与备注">
        <ElInput
          v-model="form.description"
          type="textarea"
          :rows="4"
          placeholder="记录模型用途、骨骼动画情况、Blender 版本或使用注意事项。若未上传 .glb 文件，详情页将直接展示此说明文字。"
        />
      </ElFormItem>

      <ElFormItem v-if="!isEdit" label="挂载模型文件（支持多格式同时上传）">
        <ElUpload
          drag
          multiple
          :auto-upload="false"
          :show-file-list="false"
          :accept="SUPPORTED_MODEL_ACCEPT"
          :on-change="handleModelFileChange"
          class="model-form__upload"
        >
          <Icon icon="lucide:upload-cloud" class="model-form__upload-icon" />
          <div class="model-form__upload-text">
            将 <strong>.glb / .fbx / .blend / .obj / .stl / .zip</strong> 拖到此处，或点击选择文件
          </div>
          <div class="model-form__upload-sub">
            包含 .glb 文件时将自动开启网页 3D 预览；未上传 .glb 则以备注说明展示，所有文件均提供原样下载
          </div>
        </ElUpload>

        <div v-if="fileDrafts.length > 0" class="model-form__drafts">
          <div v-for="(draft, idx) in fileDrafts" :key="`${draft.file.name}-${idx}`" class="model-form__draft-item">
            <ElTag size="small" :type="MODEL_FORMAT_META[draft.format].tagType">
              {{ MODEL_FORMAT_META[draft.format].label }}
            </ElTag>
            <div class="model-form__draft-meta">
              <div class="model-form__draft-name">{{ draft.file.name }}</div>
              <div class="model-form__draft-size">{{ formatFileSize(draft.file.size) }}</div>
            </div>
            <ElInput
              v-model="draft.remark"
              size="small"
              placeholder="文件备注（选填）"
              style="width: 170px"
            />
            <ElButton size="small" text type="danger" @click="removeDraftFile(idx)">
              <Icon icon="lucide:trash-2" />
            </ElButton>
          </div>
        </div>
      </ElFormItem>
    </ElForm>

    <template #footer>
      <ElButton @click="emit('update:visible', false)">取消</ElButton>
      <ElButton type="primary" :loading="submitting" @click="handleSubmit">
        {{ isEdit ? '保存修改' : '确认入库' }}
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.model-form {
  &__grid {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 14px;
  }

  &__facets {
    margin-bottom: 14px;
    padding: 12px 14px 4px;
    border-radius: var(--radius-lg);
    border: 1px solid var(--color-border);
    background: var(--color-bg-soft);
  }

  &__facets-title {
    margin-bottom: 10px;
    font-size: 12px;
    font-weight: 600;
    color: var(--color-text-secondary);
  }

  &__facets-grid {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 10px;
  }

  &__facet-item {
    margin-bottom: 10px;
  }

  &__cover-row {
    display: flex;
    align-items: center;
    gap: 12px;
  }

  &__cover-thumb {
    width: 48px;
    height: 32px;
    object-fit: cover;
    border-radius: var(--radius-sm);
    border: 1px solid var(--color-border);
  }

  &__tags {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }

  &__upload {
    width: 100%;
  }

  &__upload-icon {
    font-size: 28px;
    color: var(--color-brand);
    margin-bottom: 6px;
  }

  &__upload-text {
    font-size: 13px;
    color: var(--color-text-primary);
  }

  &__upload-sub {
    margin-top: 4px;
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__drafts {
    margin-top: 12px;
    display: flex;
    flex-direction: column;
    gap: 8px;
    width: 100%;
  }

  &__draft-item {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 8px 10px;
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    background: var(--color-bg-soft);
  }

  &__draft-meta {
    flex: 1;
    min-width: 0;
  }

  &__draft-name {
    font-size: 13px;
    color: var(--color-text-primary);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__draft-size {
    font-size: 11px;
    color: var(--color-text-secondary);
  }

  &__icon {
    margin-right: 4px;
  }
}

@media (max-width: 640px) {
  .model-form__grid {
    grid-template-columns: 1fr;
  }
}
</style>
