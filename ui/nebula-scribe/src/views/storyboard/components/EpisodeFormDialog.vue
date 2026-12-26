<script setup lang="ts">
/**
 * 新建 / 编辑「分镜剧集（Episode）」弹窗：
 * 维护集数、标题、改编来源小说章节、关联时间线剧情节点与短剧三段骨架（钩子 / 爆点 / 卡点）。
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
  ElOption,
  ElSelect,
} from 'element-plus'
import type { ChapterListItem } from '../../../types/work'
import type { TimelineEvent } from '../../../types/timeline'
import { ASPECT_RATIO_LABEL, type DramaAspectRatio } from '../../../types/casting'
import type { EpisodeSaveRequest, StoryboardEpisode } from '../../../types/storyboard'

const props = defineProps<{
  open: boolean
  saving?: boolean
  editingEpisode: StoryboardEpisode | null
  nextEpisodeNo: number
  chapters: ChapterListItem[]
  timelineEvents: TimelineEvent[]
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: EpisodeSaveRequest]
}>()

const ratioOptions = Object.entries(ASPECT_RATIO_LABEL) as Array<[DramaAspectRatio, string]>

const form = reactive<{
  episodeNo: number
  title: string
  chapterIds: string[]
  timelineEventIds: string[]
  aspectRatio: DramaAspectRatio
  targetDurationSec: number
  hook: string
  climax: string
  cliffhanger: string
}>({
  episodeNo: 1,
  title: '',
  chapterIds: [],
  timelineEventIds: [],
  aspectRatio: '9:16',
  targetDurationSec: 60,
  hook: '',
  climax: '',
  cliffhanger: '',
})

watch(
  () => [props.open, props.editingEpisode] as const,
  ([isOpen, ep]) => {
    if (!isOpen) return
    if (ep) {
      form.episodeNo = ep.episodeNo
      form.title = ep.title
      form.chapterIds = ep.chapterIds.map((id) => String(id))
      form.timelineEventIds = ep.timelineEventIds.map((id) => String(id))
      form.aspectRatio = ep.aspectRatio
      form.targetDurationSec = ep.targetDurationSec
      form.hook = ep.hook ?? ''
      form.climax = ep.climax ?? ''
      form.cliffhanger = ep.cliffhanger ?? ''
    } else {
      form.episodeNo = props.nextEpisodeNo
      form.title = `第 ${props.nextEpisodeNo} 集 · `
      form.chapterIds = props.chapters[0] ? [String(props.chapters[0].id)] : []
      form.timelineEventIds = []
      form.aspectRatio = '9:16'
      form.targetDurationSec = 60
      form.hook = ''
      form.climax = ''
      form.cliffhanger = ''
    }
  },
  { immediate: true },
)

const onSubmit = () => {
  if (!form.title.trim()) {
    ElMessage.warning('请填写本集标题')
    return
  }
  emit('submit', {
    episodeNo: form.episodeNo,
    title: form.title.trim(),
    chapterIds: [...form.chapterIds],
    timelineEventIds: [...form.timelineEventIds],
    aspectRatio: form.aspectRatio,
    targetDurationSec: form.targetDurationSec,
    hook: form.hook.trim() || undefined,
    climax: form.climax.trim() || undefined,
    cliffhanger: form.cliffhanger.trim() || undefined,
  })
}
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="editingEpisode ? `编辑分镜集 · ${editingEpisode.title}` : '新建短剧分镜集'"
    width="580px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <ElForm label-position="top" @submit.prevent="onSubmit">
      <div class="grid-3">
        <ElFormItem label="集数序号">
          <ElInputNumber v-model="form.episodeNo" :min="1" :max="999" style="width: 100%" />
        </ElFormItem>
        <ElFormItem label="本集标题" required style="grid-column: span 2">
          <ElInput v-model="form.title" maxlength="60" placeholder="如：第 1 集 · 子时漏更" />
        </ElFormItem>
      </div>

      <div class="grid-2">
        <ElFormItem label="目标画幅">
          <ElSelect v-model="form.aspectRatio" style="width: 100%">
            <ElOption v-for="[val, label] in ratioOptions" :key="val" :label="label" :value="val" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="目标集长（秒）">
          <ElInputNumber v-model="form.targetDurationSec" :min="15" :max="300" :step="5" style="width: 100%" />
        </ElFormItem>
      </div>

      <ElFormItem label="改编来源小说章节（可多选）">
        <ElSelect v-model="form.chapterIds" multiple filterable placeholder="选择对应的原著章节" style="width: 100%">
          <ElOption v-for="ch in chapters" :key="ch.id" :label="ch.title" :value="String(ch.id)" />
        </ElSelect>
      </ElFormItem>

      <ElFormItem label="本集推进的时间线剧情节点（可多选）">
        <ElSelect
          v-model="form.timelineEventIds"
          multiple
          filterable
          placeholder="选择本集覆盖的剧情事件"
          style="width: 100%"
        >
          <ElOption
            v-for="ev in timelineEvents"
            :key="ev.id"
            :label="`${ev.timeLabel} · ${ev.title}`"
            :value="String(ev.id)"
          />
        </ElSelect>
      </ElFormItem>

      <ElFormItem label="开篇黄金 3 秒钩子（Hook）">
        <ElInput v-model="form.hook" maxlength="160" placeholder="前 3 秒用什么画面或台词留住观众" />
      </ElFormItem>

      <div class="grid-2">
        <ElFormItem label="本集核心冲突 / 爆点">
          <ElInput v-model="form.climax" maxlength="160" placeholder="中段情绪抬升或反转" />
        </ElFormItem>
        <ElFormItem label="集尾悬念卡点（Cliffhanger）">
          <ElInput v-model="form.cliffhanger" maxlength="160" placeholder="引导点击下一集的最后悬念" />
        </ElFormItem>
      </div>
    </ElForm>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" :loading="saving" @click="onSubmit">
        {{ editingEpisode ? '保存修改' : '创建分镜集' }}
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

@media (max-width: 560px) {
  .grid-2,
  .grid-3 {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
