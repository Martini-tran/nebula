<script setup lang="ts">
/**
 * 编辑单张参考图元信息弹窗：镜头视角、标题、生视频备注与主参考图标记。
 */
import { reactive, watch } from 'vue'
import {
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElOption,
  ElSelect,
  ElSwitch,
} from 'element-plus'
import {
  SHOT_ROLE_HINT,
  SHOT_ROLE_LABEL,
  type CharacterImageItem,
  type CharacterImageUpdateRequest,
  type ShotRole,
} from '../../../types/casting'

const props = defineProps<{
  open: boolean
  saving?: boolean
  image: CharacterImageItem | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: CharacterImageUpdateRequest]
}>()

const roleOptions = Object.entries(SHOT_ROLE_LABEL) as Array<[ShotRole, string]>

const form = reactive<{
  role: ShotRole
  label: string
  note: string
  isPrimary: boolean
}>({
  role: 'front',
  label: '',
  note: '',
  isPrimary: false,
})

watch(
  () => [props.open, props.image] as const,
  ([isOpen, img]) => {
    if (!isOpen || !img) return
    form.role = img.role
    form.label = img.label ?? ''
    form.note = img.note ?? ''
    form.isPrimary = Boolean(img.isPrimary)
  },
  { immediate: true },
)

const onSubmit = () => {
  emit('submit', {
    role: form.role,
    label: form.label.trim(),
    note: form.note.trim(),
    isPrimary: form.isPrimary,
  })
}
</script>

<template>
  <ElDialog
    :model-value="open"
    title="编辑参考图信息"
    width="520px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <div v-if="image" class="edit-layout">
      <img :src="image.url" :alt="image.label ?? '参考图'" class="edit-preview" />
      <ElForm label-position="top" class="edit-form" @submit.prevent="onSubmit">
        <ElFormItem label="镜头 / 参考视角">
          <ElSelect v-model="form.role" style="width: 100%">
            <ElOption v-for="[val, label] in roleOptions" :key="val" :label="label" :value="val" />
          </ElSelect>
          <p class="field-hint">{{ SHOT_ROLE_HINT[form.role] }}</p>
        </ElFormItem>

        <ElFormItem label="图片标题">
          <ElInput v-model="form.label" maxlength="40" placeholder="如：正面面部锁定 / 三视图" />
        </ElFormItem>

        <ElFormItem label="生视频用途备注">
          <ElInput
            v-model="form.note"
            type="textarea"
            :rows="3"
            maxlength="240"
            placeholder="例如：作为首帧或主体一致参考图，用于特写对白镜头"
          />
        </ElFormItem>

        <div class="primary-row">
          <span>设为本组主参考图（Anchor）</span>
          <ElSwitch v-model="form.isPrimary" />
        </div>
      </ElForm>
    </div>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" :loading="saving" @click="onSubmit">保存</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.edit-layout {
  display: grid;
  grid-template-columns: 9.5rem minmax(0, 1fr);
  gap: 1rem;
  align-items: start;
}

.edit-preview {
  width: 100%;
  aspect-ratio: 3 / 4;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  object-fit: cover;
  background: var(--color-bg-soft);
}

.field-hint {
  margin-top: 0.3rem;
  font-size: 0.74rem;
  line-height: 1.45;
  color: var(--color-text-secondary);
}

.primary-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.55rem 0.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  font-size: 0.82rem;
}

@media (max-width: 560px) {
  .edit-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .edit-preview {
    max-width: 11rem;
    margin: 0 auto;
  }
}
</style>
