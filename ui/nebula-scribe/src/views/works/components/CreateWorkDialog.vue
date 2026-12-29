<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElCheckbox,
  ElCheckboxGroup,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElSegmented,
} from 'element-plus'
import { createWork } from '../../../api/work'
import {
  DEFAULT_WORK_MODULES,
  WORK_MODULE_LABEL,
  WORK_TYPE_DESC,
  WORK_TYPE_SHORT_LABEL,
  type WorkListItem,
  type WorkModule,
  type WorkType,
} from '../../../types/work'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; created: [work: WorkListItem] }>()

const title = ref('')
const workType = ref<WorkType>('novel')
const enabledModules = ref<WorkModule[]>([...DEFAULT_WORK_MODULES.novel])
const showCustomModules = ref(false)
const genre = ref('')
const logline = ref('')
const targetWordCount = ref<number | undefined>(undefined)

const submitting = ref(false)
const errorMessage = ref('')
const submitted = ref(false)

const workTypeOptions = (Object.keys(WORK_TYPE_SHORT_LABEL) as WorkType[]).map((value) => ({
  value,
  label: WORK_TYPE_SHORT_LABEL[value],
}))

const allModuleOptions = (Object.keys(WORK_MODULE_LABEL) as WorkModule[]).map((value) => ({
  value,
  label: WORK_MODULE_LABEL[value],
}))

const visible = computed({
  get: () => props.open,
  set: (val: boolean) => {
    if (!val) emit('close')
  },
})

const titleError = computed(() => (submitted.value && !title.value.trim() ? '请填写标题' : ''))

watch(
  () => props.open,
  (open) => {
    if (open) {
      title.value = ''
      workType.value = 'novel'
      enabledModules.value = [...DEFAULT_WORK_MODULES.novel]
      showCustomModules.value = false
      genre.value = ''
      logline.value = ''
      targetWordCount.value = undefined
      errorMessage.value = ''
      submitted.value = false
    }
  },
)

watch(workType, (nextType) => {
  enabledModules.value = [...DEFAULT_WORK_MODULES[nextType]]
})

const submit = async () => {
  submitted.value = true
  if (!title.value.trim()) {
    return
  }

  submitting.value = true
  errorMessage.value = ''
  try {
    const created = await createWork({
      title: title.value.trim(),
      workType: workType.value,
      enabledModules: enabledModules.value.length ? [...enabledModules.value] : undefined,
      genre: genre.value.trim() || undefined,
      logline: logline.value.trim() || undefined,
      summary: logline.value.trim() || undefined,
      targetWordCount: targetWordCount.value && targetWordCount.value > 0 ? targetWordCount.value : undefined,
    })
    emit('created', created)
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '创建失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <ElDialog
    v-model="visible"
    title="新建作品"
    width="560px"
    :close-on-click-modal="false"
    destroy-on-close
  >
    <ElForm label-position="top" @submit.prevent="submit">
      <ElFormItem label="作品形态">
        <div class="type-picker">
          <ElSegmented v-model="workType" :options="workTypeOptions" block />
          <p class="type-picker__desc">{{ WORK_TYPE_DESC[workType] }}</p>
        </div>
      </ElFormItem>

      <ElFormItem label="标题" required :error="titleError">
        <ElInput
          v-model="title"
          maxlength="100"
          placeholder="还没想好也可以先写「无名稿」"
          autocomplete="off"
        />
      </ElFormItem>

      <div class="grid-2">
        <ElFormItem label="题材">
          <ElInput v-model="genre" maxlength="32" placeholder="如：古代悬疑 / 都市逆袭" autocomplete="off" />
        </ElFormItem>
        <ElFormItem label="目标字数">
          <ElInputNumber
            v-model="targetWordCount"
            :min="0"
            :step="10000"
            controls-position="right"
            placeholder="留空暂不设定"
            style="width: 100%"
          />
        </ElFormItem>
      </div>

      <ElFormItem label="一句话立意">
        <ElInput
          v-model="logline"
          type="textarea"
          :rows="3"
          maxlength="300"
          placeholder="用一句话说清这部作品讲什么，越具体越好"
        />
        <p class="field-hint">这句话会作为 AI 拆大纲与 RAG 上下文的核心依据。</p>
      </ElFormItem>

      <div class="modules-box">
        <div class="modules-box__head">
          <span class="modules-box__title">工作台能力模块（已选 {{ enabledModules.length }} 项）</span>
          <ElButton link type="primary" size="small" @click="showCustomModules = !showCustomModules">
            <Icon :icon="showCustomModules ? 'lucide:chevron-up' : 'lucide:sliders-horizontal'" class="btn-icon" />
            {{ showCustomModules ? '收起自定义' : '自定义模块' }}
          </ElButton>
        </div>
        <ElCheckboxGroup v-if="showCustomModules" v-model="enabledModules" class="modules-grid">
          <ElCheckbox v-for="mod in allModuleOptions" :key="mod.value" :value="mod.value">
            {{ mod.label }}
          </ElCheckbox>
        </ElCheckboxGroup>
      </div>

      <p v-if="errorMessage" class="form-error" role="alert">{{ errorMessage }}</p>
    </ElForm>

    <template #footer>
      <ElButton @click="emit('close')">取消</ElButton>
      <ElButton type="primary" :loading="submitting" @click="submit">
        {{ submitting ? '创建中…' : '创建' }}
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.type-picker {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.type-picker__desc {
  margin: 0;
  font-size: 0.8rem;
  line-height: 1.45;
  color: var(--color-text-secondary);
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.85rem;
}

.field-hint {
  margin: 0.35rem 0 0;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.modules-box {
  padding: 0.7rem 0.85rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.modules-box__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.modules-box__title {
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.modules-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.25rem 0.75rem;
  margin-top: 0.65rem;
  padding-top: 0.6rem;
  border-top: 1px solid var(--color-border);
}

.btn-icon {
  width: 0.85rem;
  height: 0.85rem;
  margin-right: 0.2rem;
}

.form-error {
  margin: 0.75rem 0 0;
  font-size: 0.84rem;
  color: var(--color-danger);
}
</style>
