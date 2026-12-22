<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import { createLoreEntry, fetchLoreEntries, fetchLoreEntry } from '../../../api/lore'
import { ApiError } from '../../../utils/request'
import type { EntityId } from '../../../types/work'
import { LORE_KIND_ICON, LORE_KIND_LABEL, type LoreEntry, type LoreKind } from '../../../types/lore'

const props = defineProps<{
  workId: EntityId
  /** 当前章节正文，用于自动识别「本章提及」的设定 */
  content: string
}>()

const emit = defineEmits<{
  close: []
  /** 将设定名称插入到正文当前光标处 */
  insert: [text: string]
}>()

const KIND_TABS: Array<{ value: 'all' | LoreKind; label: string }> = [
  { value: 'all', label: '全部' },
  { value: 'character', label: '人物' },
  { value: 'location', label: '地点' },
  { value: 'faction', label: '势力' },
  { value: 'item', label: '道具' },
  { value: 'rule', label: '规则' },
]

const entries = ref<LoreEntry[]>([])
const loading = ref(false)
const error = ref('')
const activeKind = ref<'all' | LoreKind>('all')
const keyword = ref('')
const onlyMentioned = ref(false)

/** 已展开条目的 id 集合与详情缓存 */
const expandedId = ref<string | null>(null)
const detailMap = reactive<Record<string, LoreEntry>>({})
const detailLoadingId = ref<string | null>(null)

/** 快速新建表单 */
const creatingOpen = ref(false)
const creating = ref(false)
const createError = ref('')
const newForm = reactive<{
  kind: LoreKind
  name: string
  summary: string
  detail: string
}>({
  kind: 'character',
  name: '',
  summary: '',
  detail: '',
})

const loadEntries = async () => {
  loading.value = true
  error.value = ''
  try {
    entries.value = await fetchLoreEntries(props.workId)
  } catch (err) {
    error.value = err instanceof Error ? err.message : '设定库加载失败'
  } finally {
    loading.value = false
  }
}

watch(
  () => props.workId,
  () => {
    expandedId.value = null
    void loadEntries()
  },
  { immediate: true },
)

/** 检查某条设定（名称或别名）是否在当前正文中出现 */
const isMentioned = (entry: LoreEntry, text: string): boolean => {
  if (!text) return false
  if (entry.name && text.includes(entry.name)) return true
  return (entry.aliases ?? []).some((alias) => alias.length >= 2 && text.includes(alias))
}

const mentionedIds = computed(() => {
  const text = props.content
  const set = new Set<string>()
  if (!text) return set
  for (const entry of entries.value) {
    if (isMentioned(entry, text)) {
      set.add(String(entry.id))
    }
  }
  return set
})

const filteredEntries = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return entries.value
    .filter((entry) => {
      if (activeKind.value !== 'all' && entry.kind !== activeKind.value) return false
      if (onlyMentioned.value && !mentionedIds.value.has(String(entry.id))) return false
      if (!q) return true
      const hay = [
        entry.name,
        entry.summary ?? '',
        ...(entry.aliases ?? []),
        ...(entry.tags ?? []),
      ]
        .join(' ')
        .toLowerCase()
      return hay.includes(q)
    })
    .sort((a, b) => {
      // 本章提及的排在前面，其次 pinned，再按原序
      const ma = Number(mentionedIds.value.has(String(a.id)))
      const mb = Number(mentionedIds.value.has(String(b.id)))
      if (ma !== mb) return mb - ma
      return Number(Boolean(b.pinned)) - Number(Boolean(a.pinned))
    })
})

const toggleExpand = async (entry: LoreEntry) => {
  const key = String(entry.id)
  if (expandedId.value === key) {
    expandedId.value = null
    return
  }
  expandedId.value = key
  if (detailMap[key]) return
  detailLoadingId.value = key
  try {
    detailMap[key] = await fetchLoreEntry(props.workId, entry.id)
  } catch {
    detailMap[key] = entry
  } finally {
    if (detailLoadingId.value === key) detailLoadingId.value = null
  }
}

const resetNewForm = () => {
  newForm.name = ''
  newForm.summary = ''
  newForm.detail = ''
  createError.value = ''
}

const submitCreate = async () => {
  const name = newForm.name.trim()
  if (!name) {
    createError.value = '请填写设定名称'
    return
  }
  creating.value = true
  createError.value = ''
  try {
    const created = await createLoreEntry(props.workId, {
      kind: newForm.kind,
      name,
      summary: newForm.summary.trim() || undefined,
      detail: newForm.detail.trim() || undefined,
    })
    entries.value.unshift(created)
    detailMap[String(created.id)] = created
    expandedId.value = String(created.id)
    creatingOpen.value = false
    resetNewForm()
  } catch (err) {
    if (err instanceof ApiError) {
      createError.value = err.message
    } else {
      createError.value = err instanceof Error ? err.message : '新建失败'
    }
  } finally {
    creating.value = false
  }
}
</script>

<template>
  <aside class="lore-panel" aria-label="设定库速查">
    <header class="lore-panel__head">
      <div class="lore-panel__title">
        <Icon icon="lucide:book-marked" />
        <span>设定库</span>
        <span class="lore-panel__count">{{ entries.length }}</span>
      </div>
      <div class="lore-panel__actions">
        <button
          class="icon-btn icon-btn--sm"
          type="button"
          :title="creatingOpen ? '取消新建' : '快速新建设定'"
          :aria-pressed="creatingOpen"
          @click="creatingOpen = !creatingOpen"
        >
          <Icon :icon="creatingOpen ? 'lucide:x' : 'lucide:plus'" />
        </button>
        <button class="icon-btn icon-btn--sm" type="button" title="刷新设定库" @click="loadEntries">
          <Icon icon="lucide:refresh-cw" :class="{ spin: loading }" />
        </button>
        <button class="icon-btn icon-btn--sm" type="button" title="收起侧栏" @click="emit('close')">
          <Icon icon="lucide:panel-right-close" />
        </button>
      </div>
    </header>

    <form v-if="creatingOpen" class="quick-form" @submit.prevent="submitCreate">
      <div class="quick-form__row">
        <select v-model="newForm.kind" class="ui-select ui-select--sm quick-form__select" aria-label="设定类型">
          <option v-for="(label, kind) in LORE_KIND_LABEL" :key="kind" :value="kind">{{ label }}</option>
        </select>
        <input
          v-model="newForm.name"
          class="quick-form__input"
          type="text"
          maxlength="60"
          placeholder="名称（如：沈砚）"
          autocomplete="off"
        />
      </div>
      <input
        v-model="newForm.summary"
        class="quick-form__input"
        type="text"
        maxlength="160"
        placeholder="一句话概述（可选）"
        autocomplete="off"
      />
      <textarea
        v-model="newForm.detail"
        class="quick-form__textarea"
        rows="3"
        placeholder="详细设定（可选）"
      />
      <p v-if="createError" class="quick-form__error">{{ createError }}</p>
      <div class="quick-form__foot">
        <button class="btn btn--ghost btn--xs" type="button" @click="creatingOpen = false">取消</button>
        <button class="btn btn--primary btn--xs" type="submit" :disabled="creating">
          {{ creating ? '保存中…' : '保存设定' }}
        </button>
      </div>
    </form>

    <div class="lore-panel__tools">
      <label class="ui-search">
        <Icon icon="lucide:search" />
        <input
          v-model="keyword"
          type="search"
          placeholder="搜名字、别名、标签…"
          aria-label="搜索设定"
        />
      </label>

      <div class="lore-tabs" role="tablist" aria-label="设定分类">
        <button
          v-for="tab in KIND_TABS"
          :key="tab.value"
          type="button"
          role="tab"
          :aria-selected="activeKind === tab.value"
          :class="['lore-tab', { 'lore-tab--active': activeKind === tab.value }]"
          @click="activeKind = tab.value"
        >
          {{ tab.label }}
        </button>
      </div>

      <label class="lore-mentioned-toggle">
        <input v-model="onlyMentioned" type="checkbox" />
        <span>只看本章提及</span>
        <em v-if="mentionedIds.size > 0" class="lore-mentioned-badge">{{ mentionedIds.size }}</em>
      </label>
    </div>

    <div class="lore-panel__body">
      <p v-if="loading && entries.length === 0" class="lore-empty">正在加载设定库…</p>
      <div v-else-if="error" class="lore-empty">
        <p>{{ error }}</p>
        <button class="btn btn--ghost btn--xs" type="button" @click="loadEntries">重试</button>
      </div>
      <p v-else-if="filteredEntries.length === 0" class="lore-empty">
        {{ entries.length === 0 ? '本书还没有设定条目，点右上角 + 随手记一条。' : '没有匹配的设定条目。' }}
      </p>

      <ul v-else class="lore-list">
        <li
          v-for="entry in filteredEntries"
          :key="entry.id"
          :class="[
            'lore-card',
            {
              'lore-card--open': expandedId === String(entry.id),
              'lore-card--mentioned': mentionedIds.has(String(entry.id)),
            },
          ]"
        >
          <div class="lore-card__head" @click="toggleExpand(entry)">
            <span class="lore-card__icon" :title="LORE_KIND_LABEL[entry.kind]">
              <Icon :icon="LORE_KIND_ICON[entry.kind]" />
            </span>
            <div class="lore-card__meta">
              <div class="lore-card__name-row">
                <strong class="lore-card__name">{{ entry.name }}</strong>
                <span v-if="mentionedIds.has(String(entry.id))" class="lore-tag lore-tag--hit">本章</span>
                <span v-else-if="entry.pinned" class="lore-tag">置顶</span>
              </div>
              <p v-if="entry.summary" class="lore-card__summary">{{ entry.summary }}</p>
            </div>
            <button
              class="lore-card__insert"
              type="button"
              :title="`将「${entry.name}」插入正文光标处`"
              @click.stop="emit('insert', entry.name)"
            >
              <Icon icon="lucide:corner-down-left" />
            </button>
          </div>

          <div v-if="expandedId === String(entry.id)" class="lore-card__detail">
            <div v-if="(entry.aliases ?? []).length > 0" class="lore-card__kv">
              <span>别名：</span>{{ entry.aliases?.join('、') }}
            </div>
            <div v-if="(entry.tags ?? []).length > 0" class="lore-card__tags">
              <span v-for="tag in entry.tags" :key="tag" class="lore-chip">#{{ tag }}</span>
            </div>
            <p v-if="detailLoadingId === String(entry.id)" class="lore-card__loading">加载详情中…</p>
            <p v-else-if="detailMap[String(entry.id)]?.detail" class="lore-card__text">
              {{ detailMap[String(entry.id)]?.detail }}
            </p>
            <p v-else class="lore-card__text lore-card__text--empty">暂无详细设定</p>
          </div>
        </li>
      </ul>
    </div>
  </aside>
</template>

<style scoped lang="scss">
.lore-panel {
  display: flex;
  flex-direction: column;
  width: 19rem;
  height: 100%;
  background: var(--color-bg-soft);
  border-left: 1px solid var(--color-border);
}

.lore-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.7rem 0.85rem;
  border-bottom: 1px solid var(--color-border);
}

.lore-panel__title {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.9rem;
  font-weight: 700;
}

.lore-panel__title svg {
  width: 1rem;
  height: 1rem;
  color: var(--color-brand);
}

.lore-panel__count {
  padding: 0.05rem 0.4rem;
  border-radius: 999px;
  background: var(--color-bg-surface);
  font-size: 0.74rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.lore-panel__actions {
  display: flex;
  align-items: center;
  gap: 0.2rem;
}

.quick-form {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  padding: 0.75rem 0.85rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
}

.quick-form__row {
  display: flex;
  gap: 0.4rem;
}

.quick-form__input,
.quick-form__textarea {
  width: 100%;
  padding: 0.38rem 0.55rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  color: var(--color-text-primary);
  font-size: 0.82rem;
}

.quick-form__select {
  width: 5.2rem;
  flex-shrink: 0;
}

.quick-form__textarea {
  resize: vertical;
  line-height: 1.5;
}

.quick-form__input:focus,
.quick-form__textarea:focus {
  outline: none;
  border-color: var(--color-brand);
}

.quick-form__error {
  margin: 0;
  font-size: 0.76rem;
  color: var(--color-danger);
}

.quick-form__foot {
  display: flex;
  justify-content: flex-end;
  gap: 0.4rem;
}

.lore-panel__tools {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding: 0.65rem 0.85rem;
  border-bottom: 1px solid var(--color-border);
}

.lore-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 0.25rem;
}

.lore-tab {
  padding: 0.2rem 0.5rem;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 0.76rem;
  cursor: pointer;
}

.lore-tab:hover {
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
}

.lore-tab--active {
  border-color: color-mix(in srgb, var(--color-brand) 35%, var(--color-border));
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-weight: 600;
}

.lore-mentioned-toggle {
  display: inline-flex;
  align-items: center;
  gap: 0.38rem;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
  cursor: pointer;
  user-select: none;
}

.lore-mentioned-toggle input {
  accent-color: var(--color-brand);
}

.lore-mentioned-badge {
  padding: 0.02rem 0.38rem;
  border-radius: 999px;
  background: var(--color-accent-soft);
  color: var(--color-accent-text);
  font-style: normal;
  font-size: 0.72rem;
  font-weight: 700;
}

.lore-panel__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0.65rem 0.75rem 1.5rem;
}

.lore-empty {
  padding: 1.5rem 0.5rem;
  text-align: center;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
  line-height: 1.6;
}

.lore-list {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.lore-card {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  transition: border-color 0.16s ease;
}

.lore-card--mentioned {
  border-color: color-mix(in srgb, var(--color-accent) 45%, var(--color-border));
}

.lore-card--open {
  border-color: color-mix(in srgb, var(--color-brand) 50%, var(--color-border));
}

.lore-card__head {
  display: flex;
  align-items: flex-start;
  gap: 0.5rem;
  padding: 0.55rem 0.6rem;
  cursor: pointer;
}

.lore-card__icon {
  display: inline-grid;
  place-items: center;
  width: 1.55rem;
  height: 1.55rem;
  margin-top: 0.05rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  flex-shrink: 0;
}

.lore-card__icon svg {
  width: 0.9rem;
  height: 0.9rem;
}

.lore-card__meta {
  flex: 1;
  min-width: 0;
}

.lore-card__name-row {
  display: flex;
  align-items: center;
  gap: 0.35rem;
}

.lore-card__name {
  font-size: 0.86rem;
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lore-tag {
  padding: 0.02rem 0.35rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-size: 0.68rem;
  flex-shrink: 0;
}

.lore-tag--hit {
  background: var(--color-accent-soft);
  color: var(--color-accent-text);
  font-weight: 600;
}

.lore-card__summary {
  margin: 0.2rem 0 0;
  font-size: 0.78rem;
  line-height: 1.45;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.lore-card__insert {
  display: inline-grid;
  place-items: center;
  width: 1.5rem;
  height: 1.5rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  opacity: 0;
  cursor: pointer;
  flex-shrink: 0;
  transition: opacity 0.14s ease, background 0.14s ease;
}

.lore-card:hover .lore-card__insert,
.lore-card--open .lore-card__insert,
.lore-card__insert:focus-visible {
  opacity: 1;
}

.lore-card__insert:hover {
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.lore-card__insert svg {
  width: 0.85rem;
  height: 0.85rem;
}

.lore-card__detail {
  padding: 0 0.65rem 0.65rem;
  border-top: 1px dashed var(--color-border);
  font-size: 0.8rem;
  line-height: 1.6;
}

.lore-card__kv {
  margin-top: 0.45rem;
  color: var(--color-text-secondary);
  font-size: 0.76rem;
}

.lore-card__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.25rem;
  margin-top: 0.35rem;
}

.lore-chip {
  padding: 0.05rem 0.4rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-size: 0.72rem;
}

.lore-card__loading {
  margin: 0.45rem 0 0;
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.lore-card__text {
  margin: 0.45rem 0 0;
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--color-text-primary);
}

.lore-card__text--empty {
  color: var(--color-text-secondary);
  font-style: italic;
}
</style>
