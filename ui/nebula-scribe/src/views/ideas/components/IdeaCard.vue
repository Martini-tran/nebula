<script setup lang="ts">
/**
 * 灵感卡片：
 * 左边框 + 四点进度表达「种子 → 线索 → 场景 → 可写」四级成熟度；
 * 正文采用衬线体保留手记阅读感，底部提供推进、AI 追问、一键转正与碰撞选中。
 */
import { computed } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElCheckbox,
  ElDropdown,
  ElDropdownItem,
  ElDropdownMenu,
  ElPopconfirm,
  ElTag,
  ElTooltip,
} from 'element-plus'
import {
  IDEA_KIND_ICON,
  IDEA_KIND_LABEL,
  IDEA_MATURITY_LABEL,
  IDEA_MATURITY_LEVEL,
  IDEA_PROMOTE_LABEL,
  type IdeaItem,
  type IdeaPromoteTarget,
} from '../../../types/idea'

const props = defineProps<{
  idea: IdeaItem
  selected: boolean
  mergeChecked: boolean
  nudging?: boolean
}>()

const emit = defineEmits<{
  select: [id: string]
  toggleMerge: [id: string]
  advance: [id: string]
  nudge: [idea: IdeaItem]
  promote: [idea: IdeaItem, target: IdeaPromoteTarget]
  togglePin: [idea: IdeaItem]
  toggleArchive: [idea: IdeaItem]
  delete: [id: string]
}>()

const level = computed(() => IDEA_MATURITY_LEVEL[props.idea.maturity])

const ageDays = computed(() => {
  const ts = new Date(props.idea.createTime).getTime()
  if (Number.isNaN(ts)) return 0
  return Math.max(0, Math.floor((Date.now() - ts) / 86_400_000))
})

const ageLabel = computed(() => {
  if (ageDays.value === 0) return '今天'
  if (ageDays.value === 1) return '昨天'
  return `养了 ${ageDays.value} 天`
})

const isStaleSeed = computed(
  () => props.idea.status === 'active' && props.idea.maturity === 'seed' && ageDays.value >= 14,
)

const latestPrompt = computed(() => {
  for (let i = props.idea.notes.length - 1; i >= 0; i -= 1) {
    if (props.idea.notes[i]!.role === 'ai_prompt') {
      return props.idea.notes[i]!
    }
  }
  return null
})

const latestUserNote = computed(() => {
  for (let i = props.idea.notes.length - 1; i >= 0; i -= 1) {
    if (props.idea.notes[i]!.role === 'user') {
      return props.idea.notes[i]!
    }
  }
  return null
})

const hasUnansweredPrompt = computed(() => {
  const last = props.idea.notes.at(-1)
  return Boolean(last && last.role === 'ai_prompt')
})

const onPromoteCommand = (cmd: string | number | Record<string, unknown>) => {
  if (typeof cmd === 'string') {
    emit('promote', props.idea, cmd as IdeaPromoteTarget)
  }
}
</script>

<template>
  <article
    :class="[
      'idea-card',
      `idea-card--${idea.maturity}`,
      {
        'idea-card--selected': selected,
        'idea-card--used': idea.status === 'used',
        'idea-card--archived': idea.status === 'archived',
      },
    ]"
    @click="emit('select', idea.id)"
  >
    <!-- 顶部元信息行 -->
    <header class="idea-card__head">
      <div class="idea-card__badges">
        <ElTooltip content="勾选参与「碰撞串联」" placement="top">
          <span class="idea-card__check" @click.stop>
            <ElCheckbox
              :model-value="mergeChecked"
              size="small"
              aria-label="勾选参与碰撞串联"
              @update:model-value="emit('toggleMerge', idea.id)"
            />
          </span>
        </ElTooltip>

        <span :class="['kind-pill', `kind-pill--${idea.kind}`]">
          <Icon :icon="IDEA_KIND_ICON[idea.kind]" />
          {{ IDEA_KIND_LABEL[idea.kind] }}
        </span>

        <span class="matur" :title="`当前成熟度：${IDEA_MATURITY_LABEL[idea.maturity]}`">
          <i
            v-for="n in 4"
            :key="n"
            :class="[
              'matur__dot',
              {
                'matur__dot--on': n <= level && idea.maturity !== 'ready',
                'matur__dot--ready': n <= level && idea.maturity === 'ready',
              },
            ]"
          />
          <span class="matur__label">{{ IDEA_MATURITY_LABEL[idea.maturity] }}</span>
        </span>

        <ElTag v-if="idea.workTitle" size="small" effect="plain" type="info">
          {{ idea.workTitle }}
        </ElTag>
        <ElTag v-else size="small" effect="plain" type="info" class="idea-card__scope-tag">
          独立脑洞
        </ElTag>

        <ElTag v-if="idea.status === 'used'" size="small" type="success" effect="light">
          已采用
        </ElTag>
        <ElTag v-else-if="idea.status === 'archived'" size="small" type="info" effect="light">
          已归档
        </ElTag>
      </div>

      <div class="idea-card__right" @click.stop>
        <span :class="['idea-card__age', { 'idea-card__age--stale': isStaleSeed }]">
          <Icon v-if="isStaleSeed" icon="lucide:clock-alert" />
          {{ ageLabel }}
        </span>
        <ElTooltip :content="idea.pinned ? '取消置顶' : '置顶想法'" placement="top">
          <button
            type="button"
            :class="['mini-icon-btn', { 'mini-icon-btn--pinned': idea.pinned }]"
            :aria-label="idea.pinned ? '取消置顶' : '置顶想法'"
            @click="emit('togglePin', idea)"
          >
            <Icon icon="lucide:pin" />
          </button>
        </ElTooltip>
      </div>
    </header>

    <!-- 标题与正文 -->
    <h3 v-if="idea.title" class="idea-card__title">{{ idea.title }}</h3>
    <p class="idea-card__body">{{ idea.content }}</p>

    <!-- 待回答的 AI 追问提示 -->
    <div v-if="hasUnansweredPrompt && latestPrompt" class="idea-card__nudge">
      <div class="idea-card__nudge-head">
        <Icon icon="lucide:message-circle-question" />
        <span>AI 追问 · 点击卡片回复可推进成熟度</span>
      </div>
      <p class="idea-card__nudge-text">{{ latestPrompt.content }}</p>
    </div>

    <!-- 最近一条孵化笔记摘要 -->
    <div v-else-if="latestUserNote" class="idea-card__note-preview">
      <Icon icon="lucide:corner-down-right" />
      <span>{{ latestUserNote.content }}</span>
    </div>

    <!-- 转正沉淀记录提示 -->
    <div v-if="idea.promotions.length" class="idea-card__promo">
      <Icon icon="lucide:check-circle-2" />
      <span>
        已沉淀：{{
          idea.promotions
            .slice(0, 2)
            .map((p) => `${IDEA_PROMOTE_LABEL[p.targetType]}「${p.targetLabel}」`)
            .join(' · ')
        }}
      </span>
    </div>

    <!-- 底部标签与快捷操作 -->
    <footer class="idea-card__foot" @click.stop>
      <div class="idea-card__tags">
        <span v-for="tag in idea.tags.slice(0, 4)" :key="tag" class="hash-tag">#{{ tag }}</span>
        <span v-if="idea.notes.length" class="note-count">
          <Icon icon="lucide:messages-square" />
          {{ idea.notes.length }} 条孵化记录
        </span>
      </div>

      <div class="idea-card__actions">
        <ElButton
          v-if="idea.status === 'active' && idea.maturity !== 'ready'"
          size="small"
          plain
          @click="emit('advance', idea.id)"
        >
          <Icon icon="lucide:arrow-up-right" class="btn-ic" />
          推进一级
        </ElButton>

        <ElButton
          v-if="idea.status === 'active'"
          size="small"
          plain
          :loading="nudging"
          @click="emit('nudge', idea)"
        >
          <Icon icon="lucide:sparkles" class="btn-ic" />
          AI 追问
        </ElButton>

        <ElDropdown trigger="click" @command="onPromoteCommand">
          <ElButton
            size="small"
            :type="idea.maturity === 'ready' ? 'primary' : 'default'"
            :plain="idea.maturity !== 'ready'"
          >
            转正到
            <Icon icon="lucide:chevron-down" class="btn-ic btn-ic--end" />
          </ElButton>
          <template #dropdown>
            <ElDropdownMenu>
              <ElDropdownItem command="work">
                <Icon icon="lucide:book-plus" class="drop-ic" />
                创建新作品
              </ElDropdownItem>
              <ElDropdownItem command="lore">
                <Icon icon="lucide:book-marked" class="drop-ic" />
                存入设定库
              </ElDropdownItem>
              <ElDropdownItem command="foreshadowing">
                <Icon icon="lucide:bookmark-plus" class="drop-ic" />
                记为 L2 伏笔
              </ElDropdownItem>
              <ElDropdownItem command="chapter">
                <Icon icon="lucide:file-plus-2" class="drop-ic" />
                建为大纲章
              </ElDropdownItem>
            </ElDropdownMenu>
          </template>
        </ElDropdown>

        <ElTooltip :content="idea.status === 'archived' ? '恢复养护' : '归档'" placement="top">
          <button
            type="button"
            class="mini-icon-btn"
            :aria-label="idea.status === 'archived' ? '恢复养护' : '归档'"
            @click="emit('toggleArchive', idea)"
          >
            <Icon :icon="idea.status === 'archived' ? 'lucide:archive-restore' : 'lucide:archive'" />
          </button>
        </ElTooltip>

        <ElPopconfirm
          title="确定删除这条想法吗？"
          confirm-button-text="删除"
          cancel-button-text="取消"
          @confirm="emit('delete', idea.id)"
        >
          <template #reference>
            <button type="button" class="mini-icon-btn mini-icon-btn--danger" aria-label="删除">
              <Icon icon="lucide:trash-2" />
            </button>
          </template>
        </ElPopconfirm>
      </div>
    </footer>
  </article>
</template>

<style scoped lang="scss">
.idea-card {
  position: relative;
  padding: 0.95rem 1.05rem;
  border: 1px solid var(--color-border);
  border-left: 3px solid var(--color-border-strong);
  border-radius: var(--radius-xl);
  background: var(--color-bg-surface);
  cursor: pointer;
  transition:
    border-color 0.18s var(--ease-soft),
    box-shadow 0.18s var(--ease-soft),
    transform 0.16s var(--ease-soft);
}

.idea-card:hover {
  border-color: var(--color-border-strong);
  box-shadow: var(--shadow-sm);
}

.idea-card--seed {
  border-left-color: var(--color-border-strong);
}

.idea-card--clue {
  border-left-color: var(--color-text-secondary);
}

.idea-card--scene {
  border-left-color: var(--color-brand);
}

.idea-card--ready {
  border-left-color: var(--color-accent);
}

.idea-card--selected {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 2px var(--color-brand-soft);
}

.idea-card--archived {
  opacity: 0.72;
}

.idea-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.55rem;
  flex-wrap: wrap;
}

.idea-card__badges {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  flex-wrap: wrap;
}

.idea-card__check {
  display: inline-flex;
  align-items: center;
}

.kind-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.14rem 0.5rem;
  border-radius: 999px;
  font-size: 0.72rem;
  font-weight: 600;
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
}

.kind-pill svg {
  width: 0.74rem;
  height: 0.74rem;
}

.kind-pill--premise,
.kind-pill--plot {
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.kind-pill--character,
.kind-pill--world {
  background: var(--color-accent-soft);
  color: var(--color-accent-text);
}

.matur {
  display: inline-flex;
  align-items: center;
  gap: 0.22rem;
}

.matur__dot {
  width: 0.42rem;
  height: 0.42rem;
  border-radius: 50%;
  background: var(--color-border-strong);
}

.matur__dot--on {
  background: var(--color-brand);
}

.matur__dot--ready {
  background: var(--color-accent);
}

.matur__label {
  margin-left: 0.15rem;
  font-size: 0.72rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.idea-card__scope-tag {
  opacity: 0.85;
}

.idea-card__right {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
}

.idea-card__age {
  display: inline-flex;
  align-items: center;
  gap: 0.2rem;
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.idea-card__age svg {
  width: 0.78rem;
  height: 0.78rem;
}

.idea-card__age--stale {
  color: var(--color-warning);
  font-weight: 600;
}

.idea-card__title {
  margin: 0 0 0.32rem;
  font-size: 0.98rem;
  font-weight: 700;
  line-height: 1.45;
  color: var(--color-text-primary);
}

.idea-card__body {
  margin: 0;
  font-family: var(--font-serif);
  font-size: 0.96rem;
  line-height: 1.85;
  color: var(--color-text-primary);
  white-space: pre-wrap;
  word-break: break-word;
}

.idea-card__nudge {
  margin-top: 0.65rem;
  padding: 0.58rem 0.72rem;
  border-radius: var(--radius-md);
  border-left: 2px solid var(--color-accent);
  background: var(--color-bg-canvas);
}

.idea-card__nudge-head {
  display: flex;
  align-items: center;
  gap: 0.3rem;
  margin-bottom: 0.22rem;
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--color-accent-text);
}

.idea-card__nudge-head svg {
  width: 0.82rem;
  height: 0.82rem;
}

.idea-card__nudge-text {
  margin: 0;
  font-size: 0.82rem;
  line-height: 1.65;
  color: var(--color-text-primary);
}

.idea-card__note-preview {
  display: flex;
  align-items: flex-start;
  gap: 0.35rem;
  margin-top: 0.6rem;
  padding: 0.45rem 0.65rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  font-size: 0.8rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.idea-card__note-preview svg {
  width: 0.82rem;
  height: 0.82rem;
  margin-top: 0.22rem;
  flex-shrink: 0;
  color: var(--color-brand);
}

.idea-card__promo {
  display: flex;
  align-items: center;
  gap: 0.35rem;
  margin-top: 0.6rem;
  padding: 0.42rem 0.65rem;
  border-radius: var(--radius-md);
  background: var(--color-accent-soft);
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-accent-text);
}

.idea-card__promo svg {
  width: 0.86rem;
  height: 0.86rem;
  flex-shrink: 0;
}

.idea-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  margin-top: 0.75rem;
  padding-top: 0.65rem;
  border-top: 1px dashed var(--color-border);
  flex-wrap: wrap;
}

.idea-card__tags {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  flex-wrap: wrap;
}

.hash-tag {
  font-size: 0.73rem;
  color: var(--color-text-secondary);
}

.note-count {
  display: inline-flex;
  align-items: center;
  gap: 0.22rem;
  font-size: 0.73rem;
  color: var(--color-text-secondary);
}

.note-count svg {
  width: 0.76rem;
  height: 0.76rem;
}

.idea-card__actions {
  display: flex;
  align-items: center;
  gap: 0.35rem;
  flex-wrap: wrap;
}

.btn-ic {
  width: 0.82rem;
  height: 0.82rem;
  margin-right: 0.22rem;
}

.btn-ic--end {
  margin-right: 0;
  margin-left: 0.22rem;
}

.drop-ic {
  width: 0.86rem;
  height: 0.86rem;
  margin-right: 0.4rem;
}

.mini-icon-btn {
  display: inline-grid;
  place-items: center;
  width: 1.7rem;
  height: 1.7rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  cursor: pointer;
  transition:
    background 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft);
}

.mini-icon-btn:hover {
  background: var(--color-bg-soft);
  color: var(--color-text-primary);
}

.mini-icon-btn--pinned {
  color: var(--color-brand);
}

.mini-icon-btn--danger:hover {
  color: var(--color-danger);
}

.mini-icon-btn svg {
  width: 0.86rem;
  height: 0.86rem;
}
</style>
