<script setup lang="ts">
/**
 * 按小说章节「批量规划剧集」弹窗：
 * 勾选尚未排入剧集的小说章节，一键按顺序生成对应的短剧分镜集与发行排期条目。
 */
import { computed, ref, watch } from 'vue'
import {
  ElButton,
  ElCheckbox,
  ElDialog,
  ElInputNumber,
  ElMessage,
  ElTag,
} from 'element-plus'
import type { ChapterListItem } from '../../../types/work'
import type { StoryboardEpisode } from '../../../types/storyboard'

const props = defineProps<{
  open: boolean
  saving?: boolean
  chapters: ChapterListItem[]
  existingEpisodes: StoryboardEpisode[]
  nextEpisodeNo: number
  freeEpisodeLimit: number
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: { chapters: ChapterListItem[]; targetDurationSec: number }]
}>()

const selectedIds = ref<string[]>([])
const targetDurationSec = ref(60)

const adaptedChapterIds = computed(() => {
  const set = new Set<string>()
  props.existingEpisodes.forEach((ep) => {
    ep.chapterIds.forEach((cid) => set.add(String(cid)))
  })
  return set
})

const unadaptedChapters = computed(() =>
  props.chapters.filter((ch) => !adaptedChapterIds.value.has(String(ch.id))),
)

watch(
  () => props.open,
  (isOpen) => {
    if (!isOpen) return
    selectedIds.value = unadaptedChapters.value.map((ch) => String(ch.id))
    targetDurationSec.value = 60
  },
)

const toggleId = (id: string, checked: boolean) => {
  if (checked) {
    if (!selectedIds.value.includes(id)) selectedIds.value = [...selectedIds.value, id]
  } else {
    selectedIds.value = selectedIds.value.filter((item) => item !== id)
  }
}

const onSubmit = () => {
  const picked = props.chapters.filter((ch) => selectedIds.value.includes(String(ch.id)))
  if (picked.length === 0) {
    ElMessage.warning('请至少勾选一章小说')
    return
  }
  emit('submit', { chapters: picked, targetDurationSec: targetDurationSec.value })
}
</script>

<template>
  <ElDialog
    :model-value="open"
    title="按章节批量生成剧集"
    width="540px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <p class="hint">
      从「第 {{ nextEpisodeNo }} 集」起顺序生成剧集（前 {{ freeEpisodeLimit }} 集自动标为免费引流，超出标为付费卡点），创建后可直接在分镜台划段拆镜。
    </p>

    <div class="row-bar">
      <span>默认每集目标时长（秒）</span>
      <ElInputNumber v-model="targetDurationSec" :min="20" :max="180" :step="5" size="small" />
    </div>

    <div v-if="chapters.length === 0" class="empty">当前作品还没有章节。</div>
    <ul v-else class="chap-list">
      <li v-for="ch in chapters" :key="ch.id" class="chap-item">
        <ElCheckbox
          :model-value="selectedIds.includes(String(ch.id))"
          @update:model-value="(val) => toggleId(String(ch.id), Boolean(val))"
        >
          <span class="chap-title">{{ ch.title }}</span>
        </ElCheckbox>
        <ElTag
          size="small"
          effect="plain"
          :type="adaptedChapterIds.has(String(ch.id)) ? 'info' : 'success'"
        >
          {{ adaptedChapterIds.has(String(ch.id)) ? '已建剧集' : '待排期' }}
        </ElTag>
      </li>
    </ul>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" :loading="saving" :disabled="selectedIds.length === 0" @click="onSubmit">
        批量生成 {{ selectedIds.length }} 集
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.hint {
  margin-bottom: 0.85rem;
  font-size: 0.8rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
}

.row-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.75rem;
  padding: 0.55rem 0.75rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  font-size: 0.82rem;
}

.empty {
  padding: 1.5rem;
  text-align: center;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.chap-list {
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
  max-height: 280px;
  overflow-y: auto;
  margin: 0;
  padding: 0;
  list-style: none;
}

.chap-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding: 0.45rem 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.chap-title {
  font-size: 0.84rem;
  color: var(--color-text-primary);
}
</style>
