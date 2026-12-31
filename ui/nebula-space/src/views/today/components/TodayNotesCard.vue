<script setup lang="ts">
/**
 * 随手记 Bento 模块：常驻快捷记录框（支持选底色、切长期/临时、回车即存）+ 2 列便签卡片墙。
 */
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { createNote } from '../../../api/notes'
import { errorText, toast } from '../../../composables/useToast'
import { hmOf, relativeDay, ymdOf } from '../../../utils/date'
import { firstLine } from '../../../utils/markdown'
import { lifeLabel } from '../../notes/noteLife'
import { noteTtl, notesLongByDefault, useSettingsStore } from '../../../stores/settings'
import type { Note, NoteColor } from '../../../types/notes'

const props = defineProps<{
  today: string
  notes: Note[]
}>()

const emit = defineEmits<{
  saved: []
}>()

const settings = useSettingsStore()

const COLORS: { key: NoteColor; label: string; swatch: string }[] = [
  { key: 'plain', label: '素白', swatch: 'var(--note-plain)' },
  { key: 'yellow', label: '暖黄', swatch: 'var(--note-yellow)' },
  { key: 'blue', label: '雾蓝', swatch: 'var(--note-blue)' },
  { key: 'green', label: '淡绿', swatch: 'var(--note-green)' },
  { key: 'pink', label: '浅粉', swatch: 'var(--note-pink)' },
  { key: 'purple', label: '淡紫', swatch: 'var(--note-purple)' },
]

const draft = ref('')
const color = ref<NoteColor>(settings.data.noteColor ?? 'plain')
const pinned = ref(notesLongByDefault())
const saving = ref(false)

const recentNotes = computed(() => props.notes.slice(0, 6))

const saveNote = async () => {
  const content = draft.value.trim()
  if (!content || saving.value) return
  saving.value = true
  try {
    await createNote({
      content,
      color: color.value,
      pinned: pinned.value,
    })
    draft.value = ''
    emit('saved')
  } catch (error) {
    toast.error(errorText(error, '保存失败'))
  } finally {
    saving.value = false
  }
}

const onNoteKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    saveNote()
  }
}

/** 提取正文预览（跳过 Markdown 标题井号，保留简洁可读内容） */
const previewOf = (content: string) => {
  const lines = content
    .split('\n')
    .map((l) => l.replace(/^#+\s*/, '').trim())
    .filter(Boolean)
  return {
    title: lines[0] || firstLine(content) || '（空笔记）',
    body: lines.slice(1).join(' '),
  }
}
</script>

<template>
  <section class="tile surface">
    <header class="tile__head">
      <h2><Icon icon="lucide:pencil-line" />随手记</h2>
      <router-link class="tile__more" to="/notes">
        <span>全部笔记</span>
        <Icon icon="lucide:arrow-up-right" />
      </router-link>
    </header>

    <div class="tile__body">
      <div class="compose" :class="`compose--${color}`">
        <textarea
          v-model="draft"
          rows="3"
          placeholder="记下灵感、备忘或摘录…回车即存，Shift+Enter 换行"
          aria-label="随手记"
          @keydown="onNoteKeydown"
        />

        <div class="compose__foot">
          <div class="swatches" role="radiogroup" aria-label="便签底色">
            <button
              v-for="c in COLORS"
              :key="c.key"
              type="button"
              role="radio"
              :aria-checked="color === c.key"
              :aria-label="c.label"
              :title="c.label"
              class="swatch"
              :class="{ 'is-on': color === c.key }"
              :style="{ background: c.swatch }"
              @click="color = c.key"
            />
          </div>

          <button
            type="button"
            class="ttl-btn"
            :class="{ 'is-pinned': pinned }"
            :title="pinned ? '长期保留（点击切换为临时笔记）' : `临时笔记 ${noteTtl()} 天后自动归档（点击切换为长期）`"
            @click="pinned = !pinned"
          >
            <Icon :icon="pinned ? 'lucide:pin' : 'lucide:hourglass'" />
            <span>{{ pinned ? '长期' : `${noteTtl()}天` }}</span>
          </button>

          <button class="btn btn--primary compose__submit" type="button" :disabled="!draft.trim() || saving" @click="saveNote">
            {{ saving ? '保存中…' : '记下' }}
          </button>
        </div>
      </div>

      <div v-if="!recentNotes.length" class="empty">
        还没有随手记，想到什么直接在上面敲下来。
      </div>

      <ul v-else class="grid">
        <li v-for="n in recentNotes" :key="n.id">
          <router-link
            :to="{ name: 'note-editor', params: { id: String(n.id) } }"
            class="note-card"
            :class="`note--${n.color}`"
          >
            <strong class="note-card__title">{{ previewOf(n.content).title }}</strong>
            <p v-if="previewOf(n.content).body" class="note-card__body">{{ previewOf(n.content).body }}</p>
            <div class="note-card__foot">
              <span class="note-card__time">{{ ymdOf(n.updateTime) === today ? hmOf(n.updateTime) : relativeDay(ymdOf(n.updateTime)) }}</span>
              <span class="note-card__life" :class="`life--${lifeLabel(n).tone}`">{{ lifeLabel(n).text }}</span>
            </div>
          </router-link>
        </li>
      </ul>
    </div>
  </section>
</template>

<style scoped>
.tile {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
}

.tile__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  padding: 0.85rem 1.1rem;
  border-bottom: 1px solid var(--color-border);
}

.tile__head h2 {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.94rem;
  font-weight: 800;
  letter-spacing: -0.015em;
}

.tile__head h2 svg {
  width: 1rem;
  height: 1rem;
  color: var(--color-brand);
}

.tile__more {
  display: inline-flex;
  align-items: center;
  gap: 0.15rem;
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.tile__more:hover {
  color: var(--color-brand);
}

.tile__more svg {
  width: 0.88rem;
  height: 0.88rem;
}

.tile__body {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
  padding: 0.95rem 1.1rem 1.1rem;
}

.compose {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding: 0.7rem 0.8rem 0.6rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-canvas);
  transition:
    border-color 0.15s ease,
    background-color 0.15s ease,
    box-shadow 0.15s ease;
}

.compose--yellow {
  background: var(--note-yellow);
}

.compose--green {
  background: var(--note-green);
}

.compose--blue {
  background: var(--note-blue);
}

.compose--pink {
  background: var(--note-pink);
}

.compose--purple {
  background: var(--note-purple);
}

.compose:focus-within {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 3px var(--color-brand-soft);
}

.compose textarea {
  width: 100%;
  border: 0;
  outline: none;
  resize: none;
  background: transparent;
  color: var(--color-text-primary);
  font-size: 0.88rem;
  line-height: 1.6;
}

.compose textarea::placeholder {
  color: var(--color-text-secondary);
  opacity: 0.85;
}

.compose__foot {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  padding-top: 0.4rem;
  border-top: 1px solid color-mix(in srgb, var(--color-border) 70%, transparent);
}

.swatches {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
}

.swatch {
  width: 1rem;
  height: 1rem;
  padding: 0;
  border: 1.5px solid var(--color-border-strong);
  border-radius: 50%;
  cursor: pointer;
  transition: transform 0.12s ease, border-color 0.12s ease;
}

.swatch:hover {
  transform: scale(1.12);
}

.swatch.is-on {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 2px var(--color-brand-soft);
}

.ttl-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  margin-left: auto;
  padding: 0.2rem 0.5rem;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: color-mix(in srgb, var(--color-bg-surface) 80%, transparent);
  color: var(--color-text-secondary);
  font-size: 0.72rem;
  font-weight: 600;
  cursor: pointer;
}

.ttl-btn svg {
  width: 0.76rem;
  height: 0.76rem;
}

.ttl-btn.is-pinned {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.compose__submit {
  padding: 0.26rem 0.72rem;
  font-size: 0.78rem;
}

.empty {
  padding: 1rem;
  border: 1px dashed var(--color-border-strong);
  border-radius: var(--radius-lg);
  font-size: 0.82rem;
  color: var(--color-text-secondary);
  text-align: center;
}

.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.55rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.note-card {
  display: flex;
  flex-direction: column;
  gap: 0.28rem;
  height: 100%;
  min-height: 5.75rem;
  padding: 0.65rem 0.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--note-plain);
  transition:
    border-color 0.15s ease,
    transform 0.14s ease;
}

.note-card:hover {
  border-color: var(--color-brand);
  transform: translateY(-1px);
}

.note--yellow {
  background: var(--note-yellow);
}

.note--green {
  background: var(--note-green);
}

.note--blue {
  background: var(--note-blue);
}

.note--pink {
  background: var(--note-pink);
}

.note--purple {
  background: var(--note-purple);
}

.note-card__title {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 0.84rem;
  font-weight: 700;
  line-height: 1.45;
  color: var(--color-text-primary);
}

.note-card__body {
  display: -webkit-box;
  -webkit-line-clamp: 1;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 0.76rem;
  line-height: 1.45;
  color: var(--color-text-secondary);
}

.note-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem;
  margin-top: auto;
  padding-top: 0.3rem;
  font-size: 0.7rem;
  color: var(--color-text-secondary);
}

.note-card__time {
  font-family: var(--font-mono);
  font-variant-numeric: tabular-nums;
}

.note-card__life {
  font-weight: 600;
}

.life--danger {
  color: var(--color-danger);
}

.life--pinned {
  color: var(--color-brand);
}

@media (max-width: 560px) {
  .grid {
    grid-template-columns: 1fr;
  }
}
</style>
