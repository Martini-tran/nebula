<script setup lang="ts">
/**
 * 新建 / 编辑「角色定妆图集组」弹窗。
 * 用于维护造型名称、适用集数、短剧画风与画幅、一致性提示词及定妆状态。
 */
import { reactive, watch } from 'vue'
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
  ElSwitch,
} from 'element-plus'
import type { LoreEntry } from '../../../types/lore'
import {
  ASPECT_RATIO_LABEL,
  GROUP_STATUS_LABEL,
  VISUAL_STYLE_LABEL,
  type CharacterImageGroup,
  type CharacterImageGroupSaveRequest,
  type DramaAspectRatio,
  type DramaVisualStyle,
  type GroupStatus,
} from '../../../types/casting'

const props = defineProps<{
  open: boolean
  saving?: boolean
  character: LoreEntry | null
  characterDetail?: LoreEntry | null
  editingGroup: CharacterImageGroup | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: CharacterImageGroupSaveRequest]
}>()

const styleOptions = Object.entries(VISUAL_STYLE_LABEL) as Array<[DramaVisualStyle, string]>
const ratioOptions = Object.entries(ASPECT_RATIO_LABEL) as Array<[DramaAspectRatio, string]>
const statusOptions = Object.entries(GROUP_STATUS_LABEL) as Array<[GroupStatus, string]>

const form = reactive<{
  name: string
  episodeScope: string
  style: DramaVisualStyle
  aspectRatio: DramaAspectRatio
  status: GroupStatus
  isDefault: boolean
  description: string
  visualPrompt: string
  negativePrompt: string
}>({
  name: '',
  episodeScope: '',
  style: 'cinematic_ancient',
  aspectRatio: '9:16',
  status: 'draft',
  isDefault: false,
  description: '',
  visualPrompt: '',
  negativePrompt: '',
})

watch(
  () => [props.open, props.editingGroup] as const,
  ([isOpen, group]) => {
    if (!isOpen) return
    if (group) {
      form.name = group.name
      form.episodeScope = group.episodeScope ?? ''
      form.style = group.style
      form.aspectRatio = group.aspectRatio
      form.status = group.status
      form.isDefault = Boolean(group.isDefault)
      form.description = group.description ?? ''
      form.visualPrompt = group.visualPrompt ?? ''
      form.negativePrompt = group.negativePrompt ?? ''
    } else {
      form.name = ''
      form.episodeScope = ''
      form.style = 'cinematic_ancient'
      form.aspectRatio = '9:16'
      form.status = 'draft'
      form.isDefault = false
      form.description = ''
      form.visualPrompt = ''
      form.negativePrompt = 'extra fingers, distorted face, inconsistent outfit, watermark, low quality'
    }
  },
  { immediate: true },
)

/** 从人物档案自动拼装外貌/人设一致性提示词草稿 */
const fillPromptFromCharacter = () => {
  const source = props.characterDetail ?? props.character
  if (!source) return
  const segments: string[] = []
  segments.push(`角色：${source.name}`)
  if (source.summary?.trim()) {
    segments.push(source.summary.trim())
  }
  const detailText = source.detail?.trim()
  if (detailText) {
    const clean = detailText
      .replace(/^#+\s*/gm, '')
      .replace(/\n{2,}/g, '；')
      .replace(/\n/g, ' ')
      .slice(0, 220)
    segments.push(clean)
  }
  segments.push(`画风：${VISUAL_STYLE_LABEL[form.style]}，画幅 ${form.aspectRatio}，短剧影视级光影，人物面部与服饰高度一致`)
  form.visualPrompt = segments.join('，')
  ElMessage.success('已从人物档案生成一致性提示词草稿')
}

const onSubmit = () => {
  if (!props.character) return
  if (!form.name.trim()) {
    ElMessage.warning('请填写图集组名称（如：默认定妆 / 雨夜便装）')
    return
  }
  emit('submit', {
    characterId: props.character.id,
    name: form.name.trim(),
    episodeScope: form.episodeScope.trim() || undefined,
    style: form.style,
    aspectRatio: form.aspectRatio,
    status: form.status,
    isDefault: form.isDefault,
    description: form.description.trim() || undefined,
    visualPrompt: form.visualPrompt.trim() || undefined,
    negativePrompt: form.negativePrompt.trim() || undefined,
  })
}
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="editingGroup ? `编辑图集组 · ${editingGroup.name}` : `新建图集组 · ${character?.name ?? ''}`"
    width="560px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <ElForm label-position="top" @submit.prevent="onSubmit">
      <div class="grid-2">
        <ElFormItem label="图集组名称" required>
          <ElInput v-model="form.name" maxlength="40" placeholder="如：常服定妆 / 雨夜战损 / 十年后" />
        </ElFormItem>
        <ElFormItem label="适用集数 / 场次">
          <ElInput v-model="form.episodeScope" maxlength="40" placeholder="如：第 1–12 集 / 夜探鼓楼" />
        </ElFormItem>
      </div>

      <div class="grid-3">
        <ElFormItem label="短剧画风">
          <ElSelect v-model="form.style" style="width: 100%">
            <ElOption v-for="[val, label] in styleOptions" :key="val" :label="label" :value="val" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="目标画幅">
          <ElSelect v-model="form.aspectRatio" style="width: 100%">
            <ElOption v-for="[val, label] in ratioOptions" :key="val" :label="label" :value="val" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="定妆状态">
          <ElSelect v-model="form.status" style="width: 100%">
            <ElOption v-for="[val, label] in statusOptions" :key="val" :label="label" :value="val" />
          </ElSelect>
        </ElFormItem>
      </div>

      <ElFormItem label="造型与服化道说明">
        <ElInput
          v-model="form.description"
          type="textarea"
          :rows="2"
          maxlength="240"
          placeholder="服装配色、标志配饰、妆容伤痕、主要打光氛围（可选）"
        />
      </ElFormItem>

      <ElFormItem>
        <template #label>
          <div class="prompt-label">
            <span>一致性生视频提示词（Visual Prompt）</span>
            <ElButton size="small" type="primary" link @click="fillPromptFromCharacter">
              <Icon icon="lucide:sparkles" class="btn-ic" />
              从人物档案提取
            </ElButton>
          </div>
        </template>
        <ElInput
          v-model="form.visualPrompt"
          type="textarea"
          :rows="3"
          maxlength="1000"
          placeholder="描述角色年龄、五官特征、服饰材质与光影风格，供生图/生视频模型复用"
        />
      </ElFormItem>

      <ElFormItem label="负向提示词（Negative Prompt）">
        <ElInput
          v-model="form.negativePrompt"
          type="textarea"
          :rows="2"
          maxlength="500"
          placeholder="不希望出现在视频帧中的元素（如画风漂移、多指、水印等）"
        />
      </ElFormItem>

      <div class="switch-row">
        <div>
          <strong>设为该角色的默认出片组</strong>
          <p>短剧分镜未指定造型时，默认引用本组参考图与提示词。</p>
        </div>
        <ElSwitch v-model="form.isDefault" />
      </div>
    </ElForm>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" :loading="saving" @click="onSubmit">
        {{ editingGroup ? '保存修改' : '创建图集组' }}
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 0.85rem;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0 0.75rem;
}

.prompt-label {
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 0.5rem;
}

.btn-ic {
  width: 0.85rem;
  height: 0.85rem;
  margin-right: 0.25rem;
}

.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding: 0.7rem 0.85rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
}

.switch-row strong {
  display: block;
  font-size: 0.85rem;
  color: var(--color-text-primary);
}

.switch-row p {
  margin-top: 0.15rem;
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

@media (max-width: 640px) {
  .grid-2,
  .grid-3 {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
