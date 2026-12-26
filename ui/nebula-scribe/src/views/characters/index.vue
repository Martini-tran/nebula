<script setup lang="ts">
/**
 * 人物独立页面（/characters）：
 * - 「关系图谱」视图（AntV G6）：直观呈现全书人物关系网，点击节点查看档案并管理关系连线
 * - 「人物卡片」视图：网格总览全书角色，支持快速新建与跳转设定库深度编辑
 */
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElSegmented,
  ElSelect,
  ElTag,
} from 'element-plus'
import { fetchWorks } from '../../api/work'
import { fetchLoreEntries, fetchLoreEntry, createLoreEntry } from '../../api/lore'
import { createLoreRelation, deleteLoreRelation, fetchLoreRelations } from '../../api/relation'
import { fetchCharacterImageGroups, getCharacterPrimaryImageUrl } from '../../api/casting'
import StateBlock from '../../components/StateBlock.vue'
import RelationGraph, { type GraphEdgeItem, type GraphNodeItem } from '../../components/RelationGraph.vue'
import type { WorkListItem } from '../../types/work'
import type { LoreEntry } from '../../types/lore'
import type { CharacterImageGroup } from '../../types/casting'
import {
  RELATION_CATEGORY_LABEL,
  type LoreRelation,
  type RelationCategory,
} from '../../types/relation'

const route = useRoute()
const router = useRouter()

const LAST_WORK_KEY = 'nebula-scribe:characters-work'
const workId = computed(() => (typeof route.query.workId === 'string' ? route.query.workId : ''))

// ----------------------------------------------------------------- 作品选择

const works = ref<WorkListItem[]>([])
const worksLoading = ref(true)
const worksFailed = ref(false)

const currentWork = computed(() => works.value.find((w) => String(w.id) === workId.value) ?? null)

const ensureWork = () => {
  if (!works.value.length) return
  if (workId.value && works.value.some((w) => String(w.id) === workId.value)) {
    try {
      localStorage.setItem(LAST_WORK_KEY, workId.value)
    } catch {
      // ignore
    }
    return
  }
  let remembered = ''
  try {
    remembered = localStorage.getItem(LAST_WORK_KEY) ?? ''
  } catch {
    // ignore
  }
  const fallback = works.value.find((w) => String(w.id) === remembered) ?? works.value[0]!
  router.replace({ query: { workId: String(fallback.id) } })
}

const loadWorks = async () => {
  worksLoading.value = true
  worksFailed.value = false
  try {
    const page = await fetchWorks({ pageNum: 1, pageSize: 100, sort: 'recent' })
    works.value = page.records
    ensureWork()
  } catch {
    worksFailed.value = true
  } finally {
    worksLoading.value = false
  }
}

const onPickWork = (nextId: string) => {
  if (!nextId || nextId === workId.value) return
  router.replace({ query: { workId: nextId } })
}

// ----------------------------------------------------------------- 人物与关系数据

const viewMode = ref<'graph' | 'grid'>('graph')
const viewOptions = [
  { label: '关系图谱', value: 'graph' },
  { label: '人物卡片', value: 'grid' },
]

const characters = ref<LoreEntry[]>([])
const relations = ref<LoreRelation[]>([])
const castingGroups = ref<CharacterImageGroup[]>([])
const loading = ref(false)
const keyword = ref('')

const selectedId = ref<string | null>(null)
const selectedDetail = ref<LoreEntry | null>(null)
const detailLoading = ref(false)

const characterMap = computed(() => new Map(characters.value.map((c) => [String(c.id), c])))

/** 两端都是人物的关系边 */
const characterRelations = computed(() =>
  relations.value.filter(
    (r) => characterMap.value.has(String(r.sourceId)) && characterMap.value.has(String(r.targetId)),
  ),
)

const graphNodes = computed<GraphNodeItem[]>(() =>
  characters.value.map((c) => ({
    id: String(c.id),
    name: c.name,
    kind: 'character',
    subtitle: c.summary ?? undefined,
    pinned: c.pinned,
  })),
)

const graphEdges = computed<GraphEdgeItem[]>(() =>
  characterRelations.value.map((r) => ({
    id: String(r.id),
    source: String(r.sourceId),
    target: String(r.targetId),
    label: r.label,
    category: r.category,
  })),
)

const filteredCharacters = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  if (!q) return characters.value
  return characters.value.filter((c) => {
    const hay = [c.name, c.summary ?? '', ...(c.aliases ?? []), ...(c.tags ?? [])].join(' ').toLowerCase()
    return hay.includes(q)
  })
})

const selectedCharacter = computed(() =>
  selectedId.value ? characterMap.value.get(selectedId.value) ?? null : null,
)

const selectedRelations = computed(() => {
  if (!selectedId.value) return []
  return characterRelations.value.filter(
    (r) => String(r.sourceId) === selectedId.value || String(r.targetId) === selectedId.value,
  )
})

const loadBundle = async () => {
  const id = workId.value
  if (!id) return
  loading.value = true
  try {
    const [chars, rels, groups] = await Promise.all([
      fetchLoreEntries(id, 'character'),
      fetchLoreRelations(id),
      fetchCharacterImageGroups(id).catch(() => []),
    ])
    if (workId.value !== id) return
    characters.value = chars
    relations.value = rels
    castingGroups.value = groups
    selectedId.value = chars[0] ? String(chars[0].id) : null
  } finally {
    loading.value = false
  }
}

watch(
  selectedId,
  async (id) => {
    if (!id || !workId.value) {
      selectedDetail.value = null
      return
    }
    detailLoading.value = true
    try {
      selectedDetail.value = await fetchLoreEntry(workId.value, id)
    } catch {
      selectedDetail.value = characterMap.value.get(id) ?? null
    } finally {
      detailLoading.value = false
    }
  },
  { immediate: true },
)

watch(
  workId,
  () => {
    ensureWork()
    void loadBundle()
  },
  { immediate: true },
)

void loadWorks()

// ----------------------------------------------------------------- 新建人物

const charDialogOpen = ref(false)
const charSaving = ref(false)
const charForm = reactive({ name: '', aliases: '', summary: '', detail: '' })

const openCreateChar = () => {
  charForm.name = ''
  charForm.aliases = ''
  charForm.summary = ''
  charForm.detail = ''
  charDialogOpen.value = true
}

const submitCreateChar = async () => {
  if (!charForm.name.trim()) {
    ElMessage.warning('请填写人物姓名')
    return
  }
  charSaving.value = true
  try {
    const created = await createLoreEntry(workId.value, {
      kind: 'character',
      name: charForm.name.trim(),
      aliases: charForm.aliases
        .split(/[,，、]/)
        .map((s) => s.trim())
        .filter(Boolean),
      summary: charForm.summary.trim() || undefined,
      detail: charForm.detail.trim() || undefined,
    })
    characters.value.unshift(created)
    selectedId.value = String(created.id)
    charDialogOpen.value = false
    ElMessage.success(`已添加人物「${created.name}」`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '新建人物失败')
  } finally {
    charSaving.value = false
  }
}

// ----------------------------------------------------------------- 添加/删除人物关系

const relDialogOpen = ref(false)
const relSaving = ref(false)
const relForm = reactive<{
  sourceId: string
  targetId: string
  category: RelationCategory
  label: string
  note: string
}>({
  sourceId: '',
  targetId: '',
  category: 'ally',
  label: '',
  note: '',
})

const categoryOptions = Object.entries(RELATION_CATEGORY_LABEL) as Array<[RelationCategory, string]>

const CATEGORY_TAG_TYPE: Record<RelationCategory, 'success' | 'danger' | 'warning' | 'primary' | 'info'> = {
  ally: 'success',
  rival: 'danger',
  secret: 'warning',
  belong: 'primary',
  other: 'info',
}

const openCreateRel = (presetSourceId?: string) => {
  relForm.sourceId = presetSourceId ?? selectedId.value ?? (characters.value[0] ? String(characters.value[0].id) : '')
  const other = characters.value.find((c) => String(c.id) !== relForm.sourceId)
  relForm.targetId = other ? String(other.id) : ''
  relForm.category = 'ally'
  relForm.label = ''
  relForm.note = ''
  relDialogOpen.value = true
}

const submitCreateRel = async () => {
  if (!relForm.sourceId || !relForm.targetId || relForm.sourceId === relForm.targetId) {
    ElMessage.warning('请选择两位不同的人物')
    return
  }
  if (!relForm.label.trim()) {
    ElMessage.warning('请填写关系标签（如：旧识 / 师徒 / 敌对）')
    return
  }
  relSaving.value = true
  try {
    const created = await createLoreRelation(workId.value, {
      sourceId: relForm.sourceId,
      targetId: relForm.targetId,
      category: relForm.category,
      label: relForm.label.trim(),
      note: relForm.note.trim() || undefined,
    })
    relations.value.push(created)
    relDialogOpen.value = false
    ElMessage.success('已添加人物关系')
  } catch {
    ElMessage.error('添加关系失败')
  } finally {
    relSaving.value = false
  }
}

const removeRelation = async (rel: LoreRelation) => {
  try {
    await deleteLoreRelation(workId.value, rel.id)
    relations.value = relations.value.filter((r) => String(r.id) !== String(rel.id))
    ElMessage.success('已删除关系')
  } catch {
    ElMessage.error('删除失败')
  }
}

const relationCountOf = (charId: string) =>
  characterRelations.value.filter(
    (r) => String(r.sourceId) === charId || String(r.targetId) === charId,
  ).length

const primaryPhotoOf = (charId: string) => getCharacterPrimaryImageUrl(castingGroups.value, charId)

const castingStatsOf = (charId: string) => {
  const groups = castingGroups.value.filter((g) => String(g.characterId) === charId)
  const imageCount = groups.reduce((sum, g) => sum + g.images.length, 0)
  return { groupCount: groups.length, imageCount }
}

const openCastingOf = (charId: string) => {
  router.push({ name: 'casting', query: { workId: workId.value, characterId: charId } })
}
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1 class="page-title">人物</h1>
        <p class="page-subtitle">梳理全书角色档案与人物关系网，拖拽节点即可理清阵营与纠葛。</p>
      </div>
      <div v-if="works.length" class="head__actions">
        <ElSelect
          :model-value="workId"
          class="work-picker"
          filterable
          placeholder="选择作品"
          aria-label="当前作品"
          @update:model-value="(val) => onPickWork(String(val))"
        >
          <template #prefix>
            <Icon icon="lucide:book-open" class="picker-icon" />
          </template>
          <ElOption v-for="item in works" :key="item.id" :label="item.title" :value="String(item.id)" />
        </ElSelect>

        <ElButton :disabled="characters.length < 2" @click="openCreateRel()">
          <Icon icon="lucide:git-branch-plus" class="btn-icon" />
          添加关系
        </ElButton>
        <ElButton type="primary" :disabled="!currentWork" @click="openCreateChar">
          <Icon icon="lucide:user-plus" class="btn-icon" />
          新建人物
        </ElButton>
      </div>
    </header>

    <StateBlock v-if="worksLoading" state="loading" />
    <StateBlock v-else-if="worksFailed" state="error" description="加载作品列表失败。" action-label="重试" @action="loadWorks" />
    <StateBlock
      v-else-if="works.length === 0"
      state="empty"
      title="还没有作品"
      description="先创建一部作品，再添加人物与关系。"
      action-label="前往我的作品"
      @action="router.push('/works')"
    />

    <template v-else>
      <div class="toolbar">
        <ElSegmented v-model="viewMode" :options="viewOptions" />
        <ElInput
          v-if="viewMode === 'grid'"
          v-model="keyword"
          class="search-input"
          clearable
          placeholder="搜姓名、别名、标签…"
        >
          <template #prefix>
            <Icon icon="lucide:search" class="picker-icon" />
          </template>
        </ElInput>
        <span v-else class="toolbar__stat">
          共 {{ characters.length }} 位人物 · {{ characterRelations.length }} 条关系
        </span>
      </div>

      <StateBlock v-if="loading" state="loading" />
      <StateBlock
        v-else-if="characters.length === 0"
        state="empty"
        title="还没有人物"
        description="添加主角和关键配角，再把他们之间的关系连起来。"
        action-label="新建第一个人物"
        @action="openCreateChar"
      />

      <!-- 视图 1：AntV G6 人物关系图谱 + 右侧人物档案 -->
      <div v-else-if="viewMode === 'graph'" class="graph-layout">
        <RelationGraph
          :nodes="graphNodes"
          :edges="graphEdges"
          :selected-id="selectedId"
          height="560px"
          @select-node="(id) => (selectedId = id)"
        />

        <aside class="inspector surface">
          <template v-if="selectedCharacter">
            <div class="inspector__head">
              <img
                v-if="primaryPhotoOf(String(selectedCharacter.id))"
                :src="primaryPhotoOf(String(selectedCharacter.id))!"
                :alt="selectedCharacter.name"
                class="inspector__avatar-img"
              />
              <span v-else class="inspector__avatar">{{ selectedCharacter.name.slice(0, 1) }}</span>
              <div class="inspector__meta">
                <h2>{{ selectedCharacter.name }}</h2>
                <p v-if="(selectedCharacter.aliases ?? []).length" class="inspector__aliases">
                  别名：{{ selectedCharacter.aliases?.join('、') }}
                </p>
              </div>
              <ElButton
                size="small"
                text
                @click="router.push({ name: 'lore', query: { workId, entry: String(selectedCharacter.id) } })"
              >
                设定库
              </ElButton>
            </div>

            <div class="inspector__casting">
              <div class="inspector__casting-info">
                <Icon icon="lucide:clapperboard" />
                <span>
                  短剧定妆：{{ castingStatsOf(String(selectedCharacter.id)).groupCount }} 组 ·
                  {{ castingStatsOf(String(selectedCharacter.id)).imageCount }} 张参考图
                </span>
              </div>
              <ElButton size="small" type="primary" plain @click="openCastingOf(String(selectedCharacter.id))">
                管理图集
              </ElButton>
            </div>

            <p v-if="selectedCharacter.summary" class="inspector__summary">
              {{ selectedCharacter.summary }}
            </p>

            <div v-if="(selectedCharacter.tags ?? []).length" class="inspector__tags">
              <ElTag v-for="t in selectedCharacter.tags" :key="t" size="small" type="info" effect="plain">
                {{ t }}
              </ElTag>
            </div>

            <section class="inspector__sec">
              <div class="inspector__sec-head">
                <h3>关联人物（{{ selectedRelations.length }}）</h3>
                <button
                  class="inspector__add"
                  type="button"
                  @click="openCreateRel(String(selectedCharacter.id))"
                >
                  + 添加
                </button>
              </div>

              <p v-if="selectedRelations.length === 0" class="inspector__empty">暂无人物关系。</p>
              <ul v-else class="rel-list">
                <li v-for="rel in selectedRelations" :key="String(rel.id)" class="rel-item">
                  <div class="rel-item__top">
                    <span class="rel-item__pair">
                      {{ characterMap.get(String(rel.sourceId))?.name }}
                      <Icon icon="lucide:arrow-right" />
                      {{ characterMap.get(String(rel.targetId))?.name }}
                    </span>
                    <ElTag :type="CATEGORY_TAG_TYPE[rel.category]" size="small" effect="plain">
                      {{ rel.label }}
                    </ElTag>
                    <ElPopconfirm
                      title="删除这条关系？"
                      confirm-button-text="删除"
                      cancel-button-text="取消"
                      confirm-button-type="danger"
                      @confirm="removeRelation(rel)"
                    >
                      <template #reference>
                        <button class="icon-btn icon-btn--sm icon-btn--danger" type="button" title="删除关系">
                          <Icon icon="lucide:x" />
                        </button>
                      </template>
                    </ElPopconfirm>
                  </div>
                  <p v-if="rel.note" class="rel-item__note">{{ rel.note }}</p>
                </li>
              </ul>
            </section>

            <section class="inspector__sec">
              <h3>详细档案</h3>
              <p v-if="detailLoading" class="inspector__empty">加载中…</p>
              <p v-else-if="selectedDetail?.detail" class="inspector__detail">
                {{ selectedDetail.detail }}
              </p>
              <p v-else class="inspector__empty">暂无详细设定，可在设定库中补充外貌、动机与弧光。</p>
            </section>
          </template>
          <p v-else class="inspector__empty">点击图谱中的任意人物节点查看档案与关系。</p>
        </aside>
      </div>

      <!-- 视图 2：人物卡片网格 -->
      <div v-else class="char-grid">
        <article
          v-for="char in filteredCharacters"
          :key="char.id"
          class="char-card surface"
          @click="
            selectedId = String(char.id);
            viewMode = 'graph'
          "
        >
          <div class="char-card__top">
            <img
              v-if="primaryPhotoOf(String(char.id))"
              :src="primaryPhotoOf(String(char.id))!"
              :alt="char.name"
              class="inspector__avatar-img"
            />
            <span v-else class="inspector__avatar">{{ char.name.slice(0, 1) }}</span>
            <div class="char-card__info">
              <h3>{{ char.name }}</h3>
              <small v-if="(char.aliases ?? []).length">{{ char.aliases?.join(' · ') }}</small>
            </div>
            <ElTag v-if="char.pinned" size="small" type="primary" effect="plain">核心</ElTag>
          </div>
          <p class="char-card__summary">{{ char.summary || '暂无简介' }}</p>
          <footer class="char-card__foot">
            <span>
              <Icon icon="lucide:git-branch" />{{ relationCountOf(String(char.id)) }} 关系
              ·
              <Icon icon="lucide:images" />{{ castingStatsOf(String(char.id)).imageCount }} 图
            </span>
            <div class="char-card__links">
              <button
                class="char-card__link"
                type="button"
                @click.stop="openCastingOf(String(char.id))"
              >
                定妆图集
              </button>
              <button
                class="char-card__link"
                type="button"
                @click.stop="router.push({ name: 'lore', query: { workId, entry: String(char.id) } })"
              >
                编辑档案
              </button>
            </div>
          </footer>
        </article>
      </div>
    </template>

    <!-- 新建人物弹窗 -->
    <ElDialog v-model="charDialogOpen" title="新建人物" width="480px" destroy-on-close>
      <ElForm label-position="top" @submit.prevent="submitCreateChar">
        <ElFormItem label="姓名" required>
          <ElInput v-model="charForm.name" maxlength="60" placeholder="例如：沈砚" />
        </ElFormItem>
        <ElFormItem label="别名（逗号分隔，用于正文自动识别）">
          <ElInput v-model="charForm.aliases" placeholder="例如：断刀捕快，沈大人" />
        </ElFormItem>
        <ElFormItem label="一句话定位">
          <ElInput v-model="charForm.summary" maxlength="160" placeholder="身份、性格或核心特征" />
        </ElFormItem>
        <ElFormItem label="详细档案">
          <ElInput v-model="charForm.detail" type="textarea" :rows="3" placeholder="外貌、动机、秘密、弧光（可选）" />
        </ElFormItem>
      </ElForm>
      <template #footer>
        <ElButton @click="charDialogOpen = false">取消</ElButton>
        <ElButton type="primary" :loading="charSaving" @click="submitCreateChar">创建人物</ElButton>
      </template>
    </ElDialog>

    <!-- 添加人物关系弹窗 -->
    <ElDialog v-model="relDialogOpen" title="添加人物关系" width="480px" destroy-on-close>
      <ElForm label-position="top" @submit.prevent="submitCreateRel">
        <div class="dialog-grid">
          <ElFormItem label="人物 A" required>
            <ElSelect v-model="relForm.sourceId" filterable style="width: 100%">
              <ElOption v-for="c in characters" :key="c.id" :label="c.name" :value="String(c.id)" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="人物 B" required>
            <ElSelect v-model="relForm.targetId" filterable style="width: 100%">
              <ElOption v-for="c in characters" :key="c.id" :label="c.name" :value="String(c.id)" />
            </ElSelect>
          </ElFormItem>
        </div>
        <div class="dialog-grid">
          <ElFormItem label="关系类型">
            <ElSelect v-model="relForm.category" style="width: 100%">
              <ElOption v-for="[val, label] in categoryOptions" :key="val" :label="label" :value="val" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="关系标签" required>
            <ElInput v-model="relForm.label" maxlength="30" placeholder="如：旧识 / 暗中调查" />
          </ElFormItem>
        </div>
        <ElFormItem label="补充说明">
          <ElInput v-model="relForm.note" type="textarea" :rows="2" maxlength="300" placeholder="这段关系的来龙去脉或伏笔（可选）" />
        </ElFormItem>
      </ElForm>
      <template #footer>
        <ElButton @click="relDialogOpen = false">取消</ElButton>
        <ElButton type="primary" :loading="relSaving" @click="submitCreateRel">保存关系</ElButton>
      </template>
    </ElDialog>
  </div>
</template>

<style scoped lang="scss">
.head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1.4rem;
}

.head__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.55rem;
}

.work-picker {
  width: 13rem;
}

.picker-icon {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-text-secondary);
}

.btn-icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.3rem;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 1.25rem;
}

.toolbar__stat {
  font-size: 0.84rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.search-input {
  width: 15rem;
}

.graph-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 22rem;
  gap: 1.15rem;
  align-items: start;
}

.inspector {
  display: flex;
  flex-direction: column;
  gap: 1rem;
  padding: 1.15rem 1.2rem;
  max-height: 560px;
  overflow-y: auto;
}

.inspector__head {
  display: flex;
  align-items: center;
  gap: 0.65rem;
}

.inspector__avatar {
  display: inline-grid;
  place-items: center;
  width: 2.35rem;
  height: 2.35rem;
  border-radius: 999px;
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-size: 0.98rem;
  font-weight: 700;
  flex-shrink: 0;
}

.inspector__avatar-img {
  width: 2.35rem;
  height: 2.35rem;
  border-radius: 999px;
  object-fit: cover;
  border: 1px solid var(--color-border);
  flex-shrink: 0;
}

.inspector__casting {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  padding: 0.55rem 0.7rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.inspector__casting-info {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.inspector__casting-info svg {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-brand);
  flex-shrink: 0;
}

.inspector__meta {
  flex: 1;
  min-width: 0;
}

.inspector__meta h2 {
  font-family: var(--font-serif);
  font-size: 1.15rem;
  font-weight: 700;
}

.inspector__aliases {
  margin-top: 0.12rem;
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.inspector__summary {
  font-size: 0.88rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

.inspector__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.inspector__sec {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding-top: 0.85rem;
  border-top: 1px solid var(--color-border);
}

.inspector__sec-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.inspector__sec h3 {
  font-size: 0.84rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.inspector__add {
  border: 0;
  background: none;
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-brand);
  cursor: pointer;
}

.inspector__empty {
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.inspector__detail {
  font-size: 0.84rem;
  line-height: 1.7;
  white-space: pre-wrap;
  color: var(--color-text-primary);
}

.rel-list {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.rel-item {
  padding: 0.55rem 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.rel-item__top {
  display: flex;
  align-items: center;
  gap: 0.4rem;
}

.rel-item__pair {
  flex: 1;
  min-width: 0;
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  font-size: 0.8rem;
  font-weight: 600;
}

.rel-item__pair svg {
  width: 0.78rem;
  height: 0.78rem;
  color: var(--color-text-secondary);
}

.rel-item__note {
  margin-top: 0.3rem;
  font-size: 0.76rem;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

/* ── 卡片网格 ── */
.char-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(17.5rem, 1fr));
  gap: 1rem;
}

.char-card {
  display: flex;
  flex-direction: column;
  gap: 0.7rem;
  padding: 1.15rem 1.25rem;
  cursor: pointer;
  transition:
    transform 0.2s var(--ease-soft),
    border-color 0.2s var(--ease-soft),
    box-shadow 0.2s var(--ease-soft);
}

.char-card:hover {
  transform: translateY(-2px);
  border-color: var(--color-brand);
  box-shadow: var(--shadow-md);
}

.char-card__top {
  display: flex;
  align-items: center;
  gap: 0.65rem;
}

.char-card__info {
  flex: 1;
  min-width: 0;
}

.char-card__info h3 {
  font-family: var(--font-serif);
  font-size: 1.05rem;
  font-weight: 700;
}

.char-card__info small {
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.char-card__summary {
  flex: 1;
  font-size: 0.86rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.char-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 0.65rem;
  border-top: 1px solid var(--color-border);
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.char-card__foot > span {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
}

.char-card__foot svg {
  width: 0.85rem;
  height: 0.85rem;
}

.char-card__links {
  display: inline-flex;
  align-items: center;
  gap: 0.75rem;
}

.char-card__link {
  border: 0;
  background: none;
  padding: 0;
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-brand);
  cursor: pointer;
}

.dialog-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 0.85rem;
}

@media (max-width: 1024px) {
  .graph-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .inspector {
    max-height: none;
  }
}
</style>
