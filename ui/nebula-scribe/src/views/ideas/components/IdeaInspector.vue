<script setup lang="ts">
/**
 * 右侧孵化与碰撞面板：
 * - Tab 1「详情与孵化」：编辑成熟度/类型/归属/标签/正文，追加思考笔记，触发 AI 追问并一键转正
 * - Tab 2「碰撞串联」：把 2 条以上零散想法合并成一条更成熟的场景或设定
 */
import { computed, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElCheckbox,
  ElInput,
  ElOption,
  ElSegmented,
  ElSelect,
  ElTag,
} from 'element-plus'
import type { EntityId, WorkListItem } from '../../../types/work'
import {
  IDEA_KIND_LABEL,
  IDEA_MATURITY_DESC,
  IDEA_MATURITY_LABEL,
  IDEA_MATURITY_ORDER,
  IDEA_PROMOTE_LABEL,
  type IdeaItem,
  type IdeaKind,
  type IdeaMaturity,
  type IdeaMergeRequest,
  type IdeaPromoteTarget,
  type IdeaUpdateRequest,
} from '../../../types/idea'
import { formatRelative } from '../../../utils/format'

const props = defineProps<{
  idea: IdeaItem | null
  works: WorkListItem[]
  mergeItems: IdeaItem[]
  activeTab: 'detail' | 'merge'
  nudging?: boolean
  saving?: boolean
}>()

const emit = defineEmits<{
  'update:activeTab': [tab: 'detail' | 'merge']
  save: [id: string, patch: IdeaUpdateRequest]
  addNote: [id: string, content: string, autoAdvance: boolean]
  removeNote: [ideaId: string, noteId: string]
  nudge: [idea: IdeaItem]
  promote: [idea: IdeaItem, target: IdeaPromoteTarget]
  removeMergeItem: [id: string]
  clearMerge: []
  merge: [payload: IdeaMergeRequest]
}>()

const tabOptions = computed(() => [
  { label: '详情与孵化', value: 'detail' },
  {
    label: props.mergeItems.length ? `碰撞串联 (${props.mergeItems.length})` : '碰撞串联',
    value: 'merge',
  },
])

const maturityOptions = IDEA_MATURITY_ORDER.map((m) => ({
  label: IDEA_MATURITY_LABEL[m],
  value: m,
}))

const kindOptions = Object.entries(IDEA_KIND_LABEL) as Array<[IdeaKind, string]>

// ----------------------------------------------------------------- 详情表单

const form = reactive({
  title: '',
  content: '',
  kind: 'plot' as IdeaKind,
  maturity: 'seed' as IdeaMaturity,
  workId: '',
  tags: [] as string[],
})

const snapshot = ref('')
const tagInput = ref('')
const noteInput = ref('')
const advanceOnNote = ref(true)

const syncFromIdea = (idea: IdeaItem | null) => {
  if (!idea) {
    snapshot.value = ''
    return
  }
  form.title = idea.title ?? ''
  form.content = idea.content
  form.kind = idea.kind
  form.maturity = idea.maturity
  form.workId = idea.workId != null ? String(idea.workId) : ''
  form.tags = [...idea.tags]
  snapshot.value = JSON.stringify(form)
}

watch(
  () => props.idea,
  (val) => {
    syncFromIdea(val)
  },
  { immediate: true, deep: true },
)

const dirty = computed(() => Boolean(props.idea) && JSON.stringify(form) !== snapshot.value)

const onSave = () => {
  if (!props.idea || !form.content.trim()) return
  const workTitle = form.workId
    ? props.works.find((w) => String(w.id) === form.workId)?.title ?? null
    : null
  emit('save', props.idea.id, {
    title: form.title.trim() || null,
    content: form.content.trim(),
    kind: form.kind,
    maturity: form.maturity,
    workId: form.workId ? form.workId : null,
    workTitle,
    tags: [...form.tags],
  })
}

const addTag = () => {
  const val = tagInput.value.trim().replace(/^#/, '')
  if (val && !form.tags.includes(val)) {
    form.tags.push(val)
  }
  tagInput.value = ''
}

const removeTag = (tag: string) => {
  form.tags = form.tags.filter((t) => t !== tag)
}

const onSubmitNote = () => {
  if (!props.idea || !noteInput.value.trim()) return
  emit('addNote', props.idea.id, noteInput.value.trim(), advanceOnNote.value)
  noteInput.value = ''
}

// ----------------------------------------------------------------- 碰撞合并表单

const mergeForm = reactive({
  title: '',
  content: '',
  kind: 'plot' as IdeaKind,
  maturity: 'scene' as IdeaMaturity,
  workId: '',
  archiveSources: true,
})

const autoFillMerge = () => {
  if (props.mergeItems.length < 2) return
  mergeForm.title = props.mergeItems
    .map((item) => item.title || item.content.slice(0, 10))
    .slice(0, 2)
    .join(' × ')
  mergeForm.content = props.mergeItems.map((item, idx) => `${idx + 1}. ${item.content}`).join('\n\n')
  const firstWork = props.mergeItems.find((i) => i.workId != null)
  mergeForm.workId = firstWork?.workId != null ? String(firstWork.workId) : ''
}

watch(
  () => props.mergeItems.length,
  (len) => {
    if (len >= 2 && !mergeForm.content.trim()) {
      autoFillMerge()
    }
  },
)

const onSubmitMerge = () => {
  if (props.mergeItems.length < 2 || !mergeForm.content.trim()) return
  const workTitle = mergeForm.workId
    ? props.works.find((w) => String(w.id) === mergeForm.workId)?.title ?? null
    : null
  emit('merge', {
    sourceIds: props.mergeItems.map((i) => i.id),
    title: mergeForm.title.trim() || null,
    content: mergeForm.content.trim(),
    kind: mergeForm.kind,
    maturity: mergeForm.maturity,
    workId: mergeForm.workId ? (mergeForm.workId as EntityId) : null,
    workTitle,
    archiveSources: mergeForm.archiveSources,
  })
  mergeForm.title = ''
  mergeForm.content = ''
}
</script>

<template>
  <div class="inspector">
    <div class="inspector__head">
      <ElSegmented
        :model-value="activeTab"
        :options="tabOptions"
        size="small"
        block
        @update:model-value="(val) => emit('update:activeTab', val as 'detail' | 'merge')"
      />
    </div>

    <!-- Tab 1：详情与孵化 -->
    <div v-if="activeTab === 'detail'" class="inspector__body">
      <template v-if="idea">
        <!-- 成熟度推进 -->
        <section class="insp-section">
          <div class="insp-section__label">
            <span>成熟度</span>
            <small>{{ IDEA_MATURITY_DESC[form.maturity] }}</small>
          </div>
          <ElSegmented
            v-model="form.maturity"
            :options="maturityOptions"
            size="small"
            block
          />
        </section>

        <!-- 类型与归属 -->
        <section class="insp-grid">
          <div class="insp-field">
            <label>类型</label>
            <ElSelect v-model="form.kind" size="small" style="width: 100%">
              <ElOption
                v-for="[val, label] in kindOptions"
                :key="val"
                :label="label"
                :value="val"
              />
            </ElSelect>
          </div>
          <div class="insp-field">
            <label>归属作品</label>
            <ElSelect
              v-model="form.workId"
              size="small"
              clearable
              placeholder="独立脑洞"
              style="width: 100%"
            >
              <ElOption label="独立脑洞（不绑定）" value="" />
              <ElOption
                v-for="w in works"
                :key="String(w.id)"
                :label="w.title"
                :value="String(w.id)"
              />
            </ElSelect>
          </div>
        </section>

        <!-- 标题与正文 -->
        <section class="insp-section">
          <div class="insp-field">
            <label>标题（可选）</label>
            <ElInput v-model="form.title" size="small" placeholder="给这条想法起个好记的名字…" />
          </div>
          <div class="insp-field">
            <label>想法正文</label>
            <ElInput
              v-model="form.content"
              type="textarea"
              :autosize="{ minRows: 4, maxRows: 10 }"
              placeholder="写下你的脑洞、场景或人物火花…"
              class="serif-input"
            />
          </div>
        </section>

        <!-- 标签 -->
        <section class="insp-section">
          <div class="insp-section__label"><span>标签</span></div>
          <div class="tag-editor">
            <ElTag
              v-for="tag in form.tags"
              :key="tag"
              size="small"
              closable
              effect="plain"
              @close="removeTag(tag)"
            >
              #{{ tag }}
            </ElTag>
            <ElInput
              v-model="tagInput"
              size="small"
              placeholder="+ 回车加标签"
              class="tag-editor__input"
              @keyup.enter="addTag"
            />
          </div>
        </section>

        <!-- 保存按钮条 -->
        <div v-if="dirty" class="save-bar">
          <span>有未保存的改动</span>
          <div class="save-bar__acts">
            <ElButton size="small" text @click="syncFromIdea(idea)">还原</ElButton>
            <ElButton size="small" type="primary" :loading="saving" @click="onSave">
              保存修改
            </ElButton>
          </div>
        </div>

        <!-- 养想法：孵化追记与 AI 追问 -->
        <section class="insp-section">
          <div class="insp-section__label">
            <span>孵化记录（养想法）</span>
            <ElButton
              size="small"
              text
              type="primary"
              :loading="nudging"
              @click="emit('nudge', idea)"
            >
              <Icon icon="lucide:sparkles" class="btn-ic" />
              AI 追问一句
            </ElButton>
          </div>

          <div v-if="idea.notes.length" class="note-list">
            <div
              v-for="note in idea.notes"
              :key="note.id"
              :class="['note-item', `note-item--${note.role}`]"
            >
              <div class="note-item__head">
                <span class="note-item__role">
                  <Icon
                    :icon="note.role === 'ai_prompt' ? 'lucide:sparkles' : 'lucide:pen-line'"
                  />
                  {{ note.role === 'ai_prompt' ? 'AI 追问' : '你的补充' }}
                </span>
                <span class="note-item__time">{{ formatRelative(note.createTime) }}</span>
                <button
                  type="button"
                  class="note-item__del"
                  title="删除记录"
                  @click="emit('removeNote', idea.id, note.id)"
                >
                  <Icon icon="lucide:x" />
                </button>
              </div>
              <p class="note-item__text">{{ note.content }}</p>
            </div>
          </div>

          <div v-else class="note-empty">
            点上方「AI 追问一句」，或在下方补充几句思考，把这条想法一步步养大。
          </div>

          <div class="note-composer">
            <ElInput
              v-model="noteInput"
              type="textarea"
              :rows="2"
              placeholder="回答上面的追问，或补一句新想法…"
              @keydown.ctrl.enter="onSubmitNote"
            />
            <div class="note-composer__foot">
              <ElCheckbox v-model="advanceOnNote" size="small">
                记录时顺便推进一级成熟度
              </ElCheckbox>
              <ElButton
                size="small"
                type="primary"
                :disabled="!noteInput.trim()"
                @click="onSubmitNote"
              >
                追加记录
              </ElButton>
            </div>
          </div>
        </section>

        <!-- 一键转正 -->
        <section class="insp-section">
          <div class="insp-section__label">
            <span>一键转正</span>
            <small>把成熟想法落进创作流水线</small>
          </div>
          <div class="promote-grid">
            <ElButton size="small" plain @click="emit('promote', idea, 'work')">
              <Icon icon="lucide:book-plus" class="btn-ic" />
              {{ IDEA_PROMOTE_LABEL.work }}
            </ElButton>
            <ElButton size="small" plain @click="emit('promote', idea, 'lore')">
              <Icon icon="lucide:book-marked" class="btn-ic" />
              {{ IDEA_PROMOTE_LABEL.lore }}
            </ElButton>
            <ElButton size="small" plain @click="emit('promote', idea, 'foreshadowing')">
              <Icon icon="lucide:bookmark-plus" class="btn-ic" />
              {{ IDEA_PROMOTE_LABEL.foreshadowing }}
            </ElButton>
            <ElButton size="small" plain @click="emit('promote', idea, 'chapter')">
              <Icon icon="lucide:file-plus-2" class="btn-ic" />
              {{ IDEA_PROMOTE_LABEL.chapter }}
            </ElButton>
          </div>
        </section>
      </template>

      <div v-else class="insp-empty">
        <Icon icon="lucide:lightbulb" />
        <p>点击左侧任意一条想法卡片，在这里精修正文、追问孵化或一键转正。</p>
      </div>
    </div>

    <!-- Tab 2：碰撞串联 -->
    <div v-else class="inspector__body">
      <div class="merge-intro">
        两个各自平平的碎片撞在一起，往往就能长出真正能写的好戏。在列表中勾选
        <strong>2 条以上</strong> 想法，在这里融合成一条更高成熟度的新想法。
      </div>

      <div v-if="mergeItems.length" class="merge-selected">
        <div class="insp-section__label">
          <span>已选素材（{{ mergeItems.length }}）</span>
          <ElButton size="small" text @click="emit('clearMerge')">清空</ElButton>
        </div>

        <div v-for="item in mergeItems" :key="item.id" class="merge-chip">
          <div class="merge-chip__text">
            <strong>{{ item.title || IDEA_KIND_LABEL[item.kind] }}</strong>
            <p>{{ item.content }}</p>
          </div>
          <button
            type="button"
            class="note-item__del"
            title="移出"
            @click="emit('removeMergeItem', item.id)"
          >
            <Icon icon="lucide:x" />
          </button>
        </div>
      </div>

      <div v-else class="insp-empty insp-empty--compact">
        <Icon icon="lucide:combine" />
        <p>还没勾选素材。点卡片左上角的复选框，把两条想碰撞的点子加进来。</p>
      </div>

      <template v-if="mergeItems.length >= 2">
        <section class="insp-section">
          <div class="insp-section__label">
            <span>融合结果</span>
            <ElButton size="small" text type="primary" @click="autoFillMerge">
              自动拼接草稿
            </ElButton>
          </div>

          <div class="insp-field">
            <label>新想法标题</label>
            <ElInput v-model="mergeForm.title" size="small" placeholder="融合后的核心标题…" />
          </div>

          <div class="insp-field">
            <label>融合后的画面 / 冲突</label>
            <ElInput
              v-model="mergeForm.content"
              type="textarea"
              :rows="5"
              placeholder="写下这两条想法碰撞后的新化学反应…"
              class="serif-input"
            />
          </div>

          <div class="insp-grid">
            <div class="insp-field">
              <label>类型</label>
              <ElSelect v-model="mergeForm.kind" size="small" style="width: 100%">
                <ElOption
                  v-for="[val, label] in kindOptions"
                  :key="val"
                  :label="label"
                  :value="val"
                />
              </ElSelect>
            </div>
            <div class="insp-field">
              <label>目标成熟度</label>
              <ElSelect v-model="mergeForm.maturity" size="small" style="width: 100%">
                <ElOption
                  v-for="m in IDEA_MATURITY_ORDER"
                  :key="m"
                  :label="IDEA_MATURITY_LABEL[m]"
                  :value="m"
                />
              </ElSelect>
            </div>
          </div>

          <div class="insp-field">
            <ElCheckbox v-model="mergeForm.archiveSources" size="small">
              合并后自动归档原来的碎片想法
            </ElCheckbox>
          </div>

          <ElButton
            type="primary"
            style="width: 100%"
            :disabled="!mergeForm.content.trim()"
            @click="onSubmitMerge"
          >
            <Icon icon="lucide:sparkles" class="btn-ic" />
            合并生成新想法
          </ElButton>
        </section>
      </template>
    </div>
  </div>
</template>

<style scoped lang="scss">
.inspector {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--color-bg-surface);
}

.inspector__head {
  padding: 0.75rem 0.9rem;
  border-bottom: 1px solid var(--color-border);
  flex-shrink: 0;
}

.inspector__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0.95rem 1rem 1.4rem;
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.insp-section {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.insp-section__label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
  font-size: 0.76rem;
  font-weight: 700;
  color: var(--color-text-secondary);
}

.insp-section__label small {
  font-weight: 400;
  font-size: 0.72rem;
}

.insp-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.6rem;
}

.insp-field {
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
}

.insp-field label {
  font-size: 0.74rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.serif-input :deep(.el-textarea__inner) {
  font-family: var(--font-serif);
  font-size: 0.92rem;
  line-height: 1.75;
}

.tag-editor {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.tag-editor__input {
  width: 7.5rem;
}

.save-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding: 0.5rem 0.7rem;
  border-radius: var(--radius-md);
  background: var(--color-brand-soft);
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-brand);
}

.save-bar__acts {
  display: flex;
  align-items: center;
  gap: 0.25rem;
}

.note-list {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.note-item {
  padding: 0.58rem 0.7rem;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-canvas);
}

.note-item--ai_prompt {
  border-left: 2px solid var(--color-accent);
  background: var(--color-accent-soft);
}

.note-item__head {
  display: flex;
  align-items: center;
  gap: 0.35rem;
  margin-bottom: 0.25rem;
  font-size: 0.72rem;
}

.note-item__role {
  display: inline-flex;
  align-items: center;
  gap: 0.22rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.note-item--ai_prompt .note-item__role {
  color: var(--color-accent-text);
}

.note-item__role svg {
  width: 0.76rem;
  height: 0.76rem;
}

.note-item__time {
  margin-left: auto;
  color: var(--color-text-secondary);
}

.note-item__del {
  display: inline-grid;
  place-items: center;
  width: 1.3rem;
  height: 1.3rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  cursor: pointer;
}

.note-item__del:hover {
  background: var(--color-bg-soft);
  color: var(--color-danger);
}

.note-item__del svg {
  width: 0.75rem;
  height: 0.75rem;
}

.note-item__text {
  margin: 0;
  font-size: 0.82rem;
  line-height: 1.65;
  color: var(--color-text-primary);
  white-space: pre-wrap;
}

.note-empty {
  padding: 0.65rem 0.75rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  font-size: 0.78rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

.note-composer {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.note-composer__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
  flex-wrap: wrap;
}

.promote-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.45rem;
}

.promote-grid :deep(.el-button + .el-button) {
  margin-left: 0;
}

.btn-ic {
  width: 0.84rem;
  height: 0.84rem;
  margin-right: 0.28rem;
}

.insp-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.55rem;
  padding: 3rem 1rem;
  text-align: center;
  color: var(--color-text-secondary);
}

.insp-empty--compact {
  padding: 1.5rem 0.75rem;
}

.insp-empty svg {
  width: 1.8rem;
  height: 1.8rem;
  opacity: 0.5;
}

.insp-empty p {
  margin: 0;
  font-size: 0.82rem;
  line-height: 1.65;
}

.merge-intro {
  padding: 0.65rem 0.75rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
  font-size: 0.78rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

.merge-selected {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.merge-chip {
  display: flex;
  align-items: flex-start;
  gap: 0.45rem;
  padding: 0.55rem 0.65rem;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-canvas);
}

.merge-chip__text {
  flex: 1;
  min-width: 0;
}

.merge-chip__text strong {
  display: block;
  font-size: 0.8rem;
  color: var(--color-text-primary);
  margin-bottom: 0.15rem;
}

.merge-chip__text p {
  margin: 0;
  font-size: 0.76rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
</style>
