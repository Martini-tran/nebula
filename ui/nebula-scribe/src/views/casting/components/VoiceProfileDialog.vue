<script setup lang="ts">
/**
 * 角色音色卡（Voice Casting）弹窗：
 * 维护角色的声线定位、基准语速（字/秒，供分镜台自动检测台词是否超时）与外部 TTS 音色 ID。
 */
import { reactive, watch } from 'vue'
import {
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
} from 'element-plus'
import type { CharacterVoiceProfile } from '../../../types/casting'

const props = defineProps<{
  open: boolean
  saving?: boolean
  characterName: string
  voice: CharacterVoiceProfile | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: Omit<CharacterVoiceProfile, 'workId' | 'characterId' | 'updateTime'>]
}>()

const form = reactive({
  voiceTone: '',
  speakingRate: 4.5,
  emotionStyle: '',
  ttsVoiceId: '',
  sampleNote: '',
})

watch(
  () => [props.open, props.voice] as const,
  ([isOpen, voice]) => {
    if (!isOpen) return
    form.voiceTone = voice?.voiceTone ?? ''
    form.speakingRate = voice?.speakingRate ?? 4.5
    form.emotionStyle = voice?.emotionStyle ?? ''
    form.ttsVoiceId = voice?.ttsVoiceId ?? ''
    form.sampleNote = voice?.sampleNote ?? ''
  },
  { immediate: true },
)

const onSubmit = () => {
  if (!form.voiceTone.trim()) {
    ElMessage.warning('请填写声线定位描述')
    return
  }
  emit('submit', {
    voiceTone: form.voiceTone.trim(),
    speakingRate: form.speakingRate,
    emotionStyle: form.emotionStyle.trim(),
    ttsVoiceId: form.ttsVoiceId.trim(),
    sampleNote: form.sampleNote.trim(),
  })
}
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="`角色音色卡 · ${characterName}`"
    width="480px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <ElForm label-position="top" @submit.prevent="onSubmit">
      <ElFormItem label="声线人设定位" required>
        <ElInput
          v-model="form.voiceTone"
          maxlength="100"
          placeholder="如：低沉克制青年男声，略带倦意与沙哑感"
        />
      </ElFormItem>

      <div class="grid-2">
        <ElFormItem label="基准语速（字/秒）">
          <ElInputNumber
            v-model="form.speakingRate"
            :min="2.5"
            :max="7"
            :step="0.1"
            :precision="1"
            style="width: 100%"
          />
        </ElFormItem>
        <ElFormItem label="TTS / 克隆音色 ID">
          <ElInput v-model="form.ttsVoiceId" maxlength="64" placeholder="如：zh_male_shenyan_v1" />
        </ElFormItem>
      </div>

      <ElFormItem label="情绪演艺基调">
        <ElInput
          v-model="form.emotionStyle"
          maxlength="120"
          placeholder="如：极度冷静、少起伏，关键句骤然压低"
        />
      </ElFormItem>

      <ElFormItem label="配音与音效搭配备注">
        <ElInput
          v-model="form.sampleNote"
          type="textarea"
          :rows="2"
          maxlength="200"
          placeholder="如：停顿偏重，适合压低背景雨声留出呼吸感"
        />
      </ElFormItem>
    </ElForm>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" :loading="saving" @click="onSubmit">保存音色卡</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 0.85rem;
}
</style>
