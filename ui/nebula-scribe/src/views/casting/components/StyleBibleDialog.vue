<script setup lang="ts">
/**
 * 全剧画风圣经（Style Bible）弹窗：
 * 统一一部作品的视觉画风、目标画幅、色板光影与全局 Prompt，供分镜台每个镜头自动继承。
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
} from 'element-plus'
import {
  ASPECT_RATIO_LABEL,
  VISUAL_STYLE_LABEL,
  type DramaAspectRatio,
  type DramaVisualStyle,
  type WorkStyleBible,
} from '../../../types/casting'

const props = defineProps<{
  open: boolean
  saving?: boolean
  bible: WorkStyleBible | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: Omit<WorkStyleBible, 'workId' | 'updateTime'>]
}>()

const styleOptions = Object.entries(VISUAL_STYLE_LABEL) as Array<[DramaVisualStyle, string]>
const ratioOptions = Object.entries(ASPECT_RATIO_LABEL) as Array<[DramaAspectRatio, string]>

const form = reactive<{
  style: DramaVisualStyle
  aspectRatio: DramaAspectRatio
  paletteNote: string
  cameraLanguage: string
  stylePrompt: string
  negativePrompt: string
}>({
  style: 'cinematic_ancient',
  aspectRatio: '9:16',
  paletteNote: '',
  cameraLanguage: '',
  stylePrompt: '',
  negativePrompt: '',
})

watch(
  () => [props.open, props.bible] as const,
  ([isOpen, bible]) => {
    if (!isOpen || !bible) return
    form.style = bible.style
    form.aspectRatio = bible.aspectRatio
    form.paletteNote = bible.paletteNote ?? ''
    form.cameraLanguage = bible.cameraLanguage ?? ''
    form.stylePrompt = bible.stylePrompt ?? ''
    form.negativePrompt = bible.negativePrompt ?? ''
  },
  { immediate: true },
)

const onSubmit = () => {
  emit('submit', {
    style: form.style,
    aspectRatio: form.aspectRatio,
    paletteNote: form.paletteNote.trim(),
    cameraLanguage: form.cameraLanguage.trim(),
    stylePrompt: form.stylePrompt.trim(),
    negativePrompt: form.negativePrompt.trim(),
  })
}
</script>

<template>
  <ElDialog
    :model-value="open"
    title="全剧画风圣经（Style Bible）"
    width="560px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <p class="intro">
      定义整部短剧的统一色彩、镜头语言与全局提示词。分镜台拼装单镜生视频 Prompt 时会自动继承，避免跨镜头画风漂移。
    </p>

    <ElForm label-position="top" @submit.prevent="onSubmit">
      <div class="grid-2">
        <ElFormItem label="默认视觉画风">
          <ElSelect v-model="form.style" style="width: 100%">
            <ElOption v-for="[val, label] in styleOptions" :key="val" :label="label" :value="val" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="默认目标画幅">
          <ElSelect v-model="form.aspectRatio" style="width: 100%">
            <ElOption v-for="[val, label] in ratioOptions" :key="val" :label="label" :value="val" />
          </ElSelect>
        </ElFormItem>
      </div>

      <ElFormItem label="色彩与光影基调">
        <ElInput
          v-model="form.paletteNote"
          maxlength="160"
          placeholder="如：青灰湿冷雨夜主调 + 暖琥珀灯笼轮廓光，克制低饱和"
        />
      </ElFormItem>

      <ElFormItem label="统一镜头质感">
        <ElInput
          v-model="form.cameraLanguage"
          maxlength="160"
          placeholder="如：35mm 电影胶片颗粒、浅景深、稳重推拉运镜"
        />
      </ElFormItem>

      <ElFormItem label="全局生视频画风词缀（自动拼接至分镜 Prompt）">
        <ElInput
          v-model="form.stylePrompt"
          type="textarea"
          :rows="3"
          maxlength="600"
          placeholder="cinematic Chinese historical suspense short drama, 35mm film grain..."
        />
      </ElFormItem>

      <ElFormItem label="全局负向排除词（Negative Prompt）">
        <ElInput
          v-model="form.negativePrompt"
          type="textarea"
          :rows="2"
          maxlength="400"
          placeholder="anime, oversaturated, watermark, subtitle text, distorted face..."
        />
      </ElFormItem>
    </ElForm>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" :loading="saving" @click="onSubmit">保存画风圣经</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.intro {
  margin-bottom: 1rem;
  padding: 0.65rem 0.8rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  font-size: 0.8rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 0.85rem;
}

@media (max-width: 560px) {
  .grid-2 {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
