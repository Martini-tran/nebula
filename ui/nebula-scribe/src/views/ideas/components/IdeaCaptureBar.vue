<script setup lang="ts">
/**
 * 底部悬浮「零摩擦捕获条」：
 * 默认只需输入文字按 Enter 即可存为「种子」，不强求标题与分类；
 * 需要时可展开轻量气泡指定归属作品、灵感类型或标签。
 */
import { computed, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElInput,
  ElOption,
  ElPopover,
  ElSelect,
  ElTag,
  ElTooltip,
} from 'element-plus'
import type { EntityId, WorkListItem } from '../../../types/work'
import {
  IDEA_KIND_ICON,
  IDEA_KIND_LABEL,
  type IdeaCreateRequest,
  type IdeaKind,
} from '../../../types/idea'

const props = defineProps<{
  works: WorkListItem[]
  defaultWorkId?: EntityId | null
  submitting?: boolean
}>()

const emit = defineEmits<{
  submit: [payload: IdeaCreateRequest]
}>()

const content = ref('')
const title = ref('')
const selectedKind = ref<IdeaKind | ''>('')
const selectedWorkId = ref<string>('')
const tagText = ref('')
const optionsOpen = ref(false)

watch(
  () => props.defaultWorkId,
  (val) => {
    selectedWorkId.value = val != null && val !== '' ? String(val) : ''
  },
  { immediate: true },
)

const kindOptions = Object.entries(IDEA_KIND_LABEL) as Array<[IdeaKind, string]>

const selectedWorkTitle = computed(() => {
  if (!selectedWorkId.value) return ''
  return props.works.find((w) => String(w.id) === selectedWorkId.value)?.title ?? ''
})

const hasCustomMeta = computed(
  () => Boolean(selectedKind.value || selectedWorkId.value || title.value.trim() || tagText.value.trim()),
)

const canSubmit = computed(() => content.value.trim().length > 0 && !props.submitting)

const doSubmit = () => {
  const text = content.value.trim()
  if (!text || props.submitting) return
  const tags = tagText.value
    .split(/[,，、\s]+/)
    .map((t) => t.trim().replace(/^#/, ''))
    .filter(Boolean)

  emit('submit', {
    title: title.value.trim() || null,
    content: text,
    kind: selectedKind.value || undefined,
    workId: selectedWorkId.value ? selectedWorkId.value : null,
    workTitle: selectedWorkTitle.value || null,
    tags,
  })

  content.value = ''
  title.value = ''
  tagText.value = ''
  optionsOpen.value = false
}

const onKeydown = (event: Event | KeyboardEvent) => {
  if (!(event instanceof KeyboardEvent)) return
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    doSubmit()
  }
}
</script>

<template>
  <div class="capture-dock">
    <div class="capture-bar">
      <!-- 左侧可选配置浮层 -->
      <ElPopover
        v-model:visible="optionsOpen"
        placement="top-start"
        :width="300"
        trigger="click"
        :show-arrow="false"
      >
        <template #reference>
          <button
            type="button"
            :class="['capture-bar__meta-btn', { 'capture-bar__meta-btn--active': hasCustomMeta }]"
            title="可选设置归属作品、类型或标题"
          >
            <Icon :icon="selectedKind ? IDEA_KIND_ICON[selectedKind] : 'lucide:plus'" />
            <span>{{ selectedKind ? IDEA_KIND_LABEL[selectedKind] : '闪念' }}</span>
          </button>
        </template>

        <div class="capture-pop">
          <div class="capture-pop__title">可选补充（不填也可直接回车存）</div>

          <div class="capture-pop__field">
            <label>归属作品</label>
            <ElSelect
              v-model="selectedWorkId"
              placeholder="独立脑洞（不绑定作品）"
              clearable
              size="small"
              style="width: 100%"
            >
              <ElOption label="独立脑洞（开书前 / 跨作品）" value="" />
              <ElOption
                v-for="w in works"
                :key="String(w.id)"
                :label="w.title"
                :value="String(w.id)"
              />
            </ElSelect>
          </div>

          <div class="capture-pop__field">
            <label>灵感类型（留空自动识别）</label>
            <ElSelect
              v-model="selectedKind"
              placeholder="自动识别类型"
              clearable
              size="small"
              style="width: 100%"
            >
              <ElOption
                v-for="[value, label] in kindOptions"
                :key="value"
                :label="label"
                :value="value"
              />
            </ElSelect>
          </div>

          <div class="capture-pop__field">
            <label>简短标题（可选）</label>
            <ElInput v-model="title" size="small" placeholder="例如：雨夜初遇反转" clearable />
          </div>

          <div class="capture-pop__field">
            <label>标签（空格或逗号分隔）</label>
            <ElInput v-model="tagText" size="small" placeholder="双主角 悬疑 伏笔" clearable />
          </div>
        </div>
      </ElPopover>

      <!-- 当前归属小标签 -->
      <ElTag
        v-if="selectedWorkTitle"
        size="small"
        effect="plain"
        closable
        class="capture-bar__work-tag"
        @close="selectedWorkId = ''"
      >
        {{ selectedWorkTitle }}
      </ElTag>

      <!-- 主输入区 -->
      <ElInput
        v-model="content"
        type="textarea"
        :autosize="{ minRows: 1, maxRows: 4 }"
        resize="none"
        placeholder="想到什么就写下来，回车即存为种子（Shift + Enter 换行）…"
        class="capture-bar__input"
        @keydown="onKeydown"
      />

      <ElTooltip content="回车直接存入灵感池" placement="top">
        <ElButton
          type="primary"
          circle
          :disabled="!canSubmit"
          :loading="submitting"
          class="capture-bar__send"
          aria-label="存入灵感池"
          @click="doSubmit"
        >
          <Icon icon="lucide:arrow-up" />
        </ElButton>
      </ElTooltip>
    </div>
  </div>
</template>

<style scoped lang="scss">
.capture-dock {
  position: sticky;
  bottom: 0;
  left: 0;
  right: 0;
  padding: 0.75rem 1.25rem 1.1rem;
  background: linear-gradient(to top, var(--color-bg-canvas) 62%, transparent);
  pointer-events: none;
  z-index: 10;
}

.capture-bar {
  pointer-events: auto;
  display: flex;
  align-items: flex-end;
  gap: 0.5rem;
  max-width: 46rem;
  margin: 0 auto;
  padding: 0.45rem 0.5rem 0.45rem 0.55rem;
  border-radius: 1.5rem;
  border: 1px solid var(--color-border-strong);
  background: var(--color-bg-surface);
  box-shadow: var(--shadow-md);
  transition:
    border-color 0.2s var(--ease-soft),
    box-shadow 0.2s var(--ease-soft);
}

.capture-bar:focus-within {
  border-color: var(--color-brand);
  box-shadow:
    0 0 0 3px var(--color-brand-soft),
    var(--shadow-md);
}

.capture-bar__meta-btn {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  height: 2rem;
  padding: 0 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-size: 0.76rem;
  font-weight: 600;
  cursor: pointer;
  transition:
    background 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft),
    border-color 0.16s var(--ease-soft);
}

.capture-bar__meta-btn:hover,
.capture-bar__meta-btn--active {
  background: var(--color-brand-soft);
  border-color: var(--color-brand);
  color: var(--color-brand);
}

.capture-bar__meta-btn svg {
  width: 0.85rem;
  height: 0.85rem;
}

.capture-bar__work-tag {
  flex-shrink: 0;
  margin-bottom: 0.22rem;
  max-width: 8rem;
}

.capture-bar__input {
  flex: 1;
  min-width: 0;
}

.capture-bar__input :deep(.el-textarea__inner) {
  border: 0;
  box-shadow: none;
  background: transparent;
  padding: 0.35rem 0.25rem;
  font-size: 0.92rem;
  line-height: 1.55;
  color: var(--color-text-primary);
}

.capture-bar__input :deep(.el-textarea__inner:focus) {
  box-shadow: none;
}

.capture-bar__send {
  flex-shrink: 0;
  width: 2rem;
  height: 2rem;
}

.capture-bar__send svg {
  width: 1rem;
  height: 1rem;
}

.capture-pop {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.capture-pop__title {
  font-size: 0.75rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.capture-pop__field {
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
}

.capture-pop__field label {
  font-size: 0.74rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

@media (max-width: 640px) {
  .capture-dock {
    padding: 0.6rem 0.75rem 0.85rem;
  }
}
</style>
