<script setup lang="ts">
/**
 * 左侧「小说原文对照与划段拆镜」面板：
 * - 按段落展示本集关联的小说章节正文
 * - 标记每个段落对应的分镜镜号（双向高亮定位）
 * - 支持勾选 1~N 段一键转为新镜头，或「全章一键拆镜」
 */
import { computed, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElCheckbox,
  ElMessage,
  ElOption,
  ElSelect,
  ElTag,
} from 'element-plus'
import { formatShotCode } from '../../../api/storyboard'
import type { ChapterDetail, ChapterListItem, EntityId } from '../../../types/work'
import type { StoryboardShot } from '../../../types/storyboard'

const props = defineProps<{
  chapters: ChapterListItem[]
  activeChapterId: EntityId | null
  chapterDetail: ChapterDetail | null
  chapterLoading: boolean
  shots: StoryboardShot[]
  selectedShotId: string
}>()

const emit = defineEmits<{
  'update:activeChapterId': [chapterId: EntityId]
  selectShot: [shotId: string]
  createShotFromParagraphs: [payload: { chapterId: EntityId; paragraphIndexes: number[]; text: string }]
  autoSplitChapter: [payload: { chapterId: EntityId; paragraphs: string[] }]
  openEditor: [chapterId: EntityId]
}>()

const checkedParagraphs = ref<number[]>([])

const paragraphs = computed(() => {
  const raw = props.chapterDetail?.content ?? ''
  return raw
    .split(/\r?\n+/)
    .map((line) => line.trim())
    .filter(Boolean)
})

watch(
  () => props.activeChapterId,
  () => {
    checkedParagraphs.value = []
  },
)

/** 每个段落（1-indexed）已被映射到的镜头列表 */
const shotsByParagraph = computed(() => {
  const map = new Map<number, Array<{ id: string; code: string }>>()
  const currentChap = props.activeChapterId ? String(props.activeChapterId) : ''
  props.shots.forEach((shot, idx) => {
    if (shot.sourceChapterId && String(shot.sourceChapterId) !== currentChap) return
    const code = formatShotCode(idx)
    shot.sourceParagraphs.forEach((pNo) => {
      const list = map.get(pNo) ?? []
      list.push({ id: shot.id, code })
      map.set(pNo, list)
    })
  })
  return map
})

const selectedShotParagraphSet = computed(() => {
  const shot = props.shots.find((s) => s.id === props.selectedShotId)
  if (!shot) return new Set<number>()
  if (shot.sourceChapterId && props.activeChapterId && String(shot.sourceChapterId) !== String(props.activeChapterId)) {
    return new Set<number>()
  }
  return new Set(shot.sourceParagraphs)
})

const mappedCount = computed(() => {
  let count = 0
  paragraphs.value.forEach((_, idx) => {
    if ((shotsByParagraph.value.get(idx + 1)?.length ?? 0) > 0) count += 1
  })
  return count
})

const toggleCheck = (pNo: number, checked: boolean) => {
  if (checked) {
    if (!checkedParagraphs.value.includes(pNo)) {
      checkedParagraphs.value = [...checkedParagraphs.value, pNo].sort((a, b) => a - b)
    }
  } else {
    checkedParagraphs.value = checkedParagraphs.value.filter((n) => n !== pNo)
  }
}

const onConvertChecked = () => {
  if (!props.activeChapterId) return
  if (checkedParagraphs.value.length === 0) {
    ElMessage.warning('请先勾选至少一段小说正文')
    return
  }
  const sorted = checkedParagraphs.value.slice().sort((a, b) => a - b)
  const text = sorted
    .map((pNo) => paragraphs.value[pNo - 1] ?? '')
    .filter(Boolean)
    .join('\n')
  emit('createShotFromParagraphs', {
    chapterId: props.activeChapterId,
    paragraphIndexes: sorted,
    text,
  })
  checkedParagraphs.value = []
}

const onAutoSplit = () => {
  if (!props.activeChapterId || paragraphs.value.length === 0) {
    ElMessage.warning('当前章节暂无可拆分的正文段落')
    return
  }
  emit('autoSplitChapter', {
    chapterId: props.activeChapterId,
    paragraphs: paragraphs.value,
  })
}
</script>

<template>
  <aside class="novel-panel surface" aria-label="小说原文对照与拆镜">
    <header class="novel-panel__head">
      <div class="novel-panel__title-row">
        <span class="novel-panel__title">
          <Icon icon="lucide:book-open-text" />
          小说原文对照
        </span>
        <span class="novel-panel__stat">已拆 {{ mappedCount }}/{{ paragraphs.length }} 段</span>
      </div>

      <div class="novel-panel__picker-row">
        <ElSelect
          :model-value="activeChapterId ? String(activeChapterId) : ''"
          size="small"
          filterable
          placeholder="选择对照章节"
          style="flex: 1"
          @update:model-value="(val) => emit('update:activeChapterId', val)"
        >
          <ElOption
            v-for="ch in chapters"
            :key="ch.id"
            :label="ch.title"
            :value="String(ch.id)"
          />
        </ElSelect>

        <ElButton
          v-if="activeChapterId"
          size="small"
          text
          title="在写作台打开本章"
          @click="emit('openEditor', activeChapterId)"
        >
          <Icon icon="lucide:external-link" />
        </ElButton>
      </div>

      <div class="novel-panel__actions">
        <ElButton
          size="small"
          type="primary"
          :disabled="checkedParagraphs.length === 0"
          @click="onConvertChecked"
        >
          <Icon icon="lucide:scissors" class="btn-ic" />
          转为镜头{{ checkedParagraphs.length ? `（${checkedParagraphs.length}段）` : '' }}
        </ElButton>
        <ElButton size="small" plain :disabled="paragraphs.length === 0" @click="onAutoSplit">
          <Icon icon="lucide:sparkles" class="btn-ic" />
          全章拆镜
        </ElButton>
      </div>
    </header>

    <div v-if="chapterLoading" class="novel-panel__empty">正在加载章节正文…</div>
    <div v-else-if="paragraphs.length === 0" class="novel-panel__empty">
      当前章节暂无正文内容，请先到写作台撰写或切换其它章节。
    </div>

    <ul v-else class="para-list">
      <li
        v-for="(text, idx) in paragraphs"
        :key="idx"
        :class="[
          'para-item',
          {
            'para-item--mapped': (shotsByParagraph.get(idx + 1)?.length ?? 0) > 0,
            'para-item--active': selectedShotParagraphSet.has(idx + 1),
          },
        ]"
      >
        <div class="para-item__top">
          <ElCheckbox
            :model-value="checkedParagraphs.includes(idx + 1)"
            @update:model-value="(val) => toggleCheck(idx + 1, Boolean(val))"
          >
            <span class="para-item__no">第 {{ idx + 1 }} 段</span>
          </ElCheckbox>

          <div v-if="shotsByParagraph.get(idx + 1)?.length" class="para-item__tags">
            <ElTag
              v-for="refShot in shotsByParagraph.get(idx + 1)"
              :key="refShot.id"
              size="small"
              :type="refShot.id === selectedShotId ? 'primary' : 'info'"
              effect="plain"
              class="shot-ref-tag"
              @click="emit('selectShot', refShot.id)"
            >
              {{ refShot.code }}
            </ElTag>
          </div>
          <span v-else class="para-item__unmapped">未拆</span>
        </div>

        <p class="para-item__text">{{ text }}</p>
      </li>
    </ul>
  </aside>
</template>

<style scoped lang="scss">
.novel-panel {
  display: flex;
  flex-direction: column;
  padding: 0.9rem;
  position: sticky;
  top: 1rem;
  z-index: 1;
  max-height: calc(100dvh - 7.5rem);
  overflow: hidden;
  min-width: 0;
}

.novel-panel__head {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
  padding-bottom: 0.7rem;
  border-bottom: 1px solid var(--color-border);
}

.novel-panel__title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.novel-panel__title {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.86rem;
  font-weight: 700;
}

.novel-panel__title svg {
  width: 0.95rem;
  height: 0.95rem;
  color: var(--color-brand);
}

.novel-panel__stat {
  font-size: 0.74rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.novel-panel__picker-row {
  display: flex;
  align-items: center;
  gap: 0.3rem;
}

.novel-panel__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
}

.btn-ic {
  width: 0.85rem;
  height: 0.85rem;
  margin-right: 0.25rem;
}

.novel-panel__empty {
  padding: 2rem 0.6rem;
  text-align: center;
  font-size: 0.8rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.para-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
  margin: 0.7rem 0 0;
  padding: 0;
  list-style: none;
}

.para-item {
  padding: 0.6rem 0.65rem;
  border: 1px solid var(--color-border);
  border-left: 3px solid var(--color-border-strong);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  transition:
    border-color 0.16s var(--ease-soft),
    background-color 0.16s var(--ease-soft);
}

.para-item--mapped {
  border-left-color: var(--color-accent);
}

.para-item--active {
  border-color: var(--color-brand);
  border-left-color: var(--color-brand);
  background: var(--color-brand-soft);
}

.para-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
  margin-bottom: 0.3rem;
}

.para-item__no {
  font-size: 0.74rem;
  font-weight: 700;
  color: var(--color-text-secondary);
}

.para-item__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.25rem;
}

.shot-ref-tag {
  cursor: pointer;
}

.para-item__unmapped {
  font-size: 0.7rem;
  color: var(--color-text-secondary);
  opacity: 0.75;
}

.para-item__text {
  font-size: 0.8rem;
  line-height: 1.65;
  color: var(--color-text-primary);
}

@media (max-width: 1180px) {
  .novel-panel {
    position: static;
    top: auto;
    max-height: 22rem;
  }
}
</style>
