<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElCheckTag,
  ElEmpty,
  ElInput,
  ElMessage,
  ElOption,
  ElSegmented,
  ElSelect,
  ElSwitch,
  ElTag,
  vLoading,
} from 'element-plus'
import ModelAssetFormDialog from './ModelAssetFormDialog.vue'
import ModelAssetDetailDrawer from './ModelAssetDetailDrawer.vue'
import ModelSchemaManagerDrawer from './ModelSchemaManagerDrawer.vue'
import {
  createModelAsset,
  deleteModelAsset,
  fetchModelAssets,
  fetchModelSchema,
  resolveAssetUrls,
  updateModelAsset,
} from '../../api/modelAsset'
import { fetchWorks } from '../../api/work'
import {
  DEFAULT_MODEL_SCHEMA,
  getAssetFacetEntries,
  getCategoryIcon,
  getCategoryLabel,
  getFacetDefinitionsForCategory,
  getFacetOptionLabel,
  MODEL_FORMAT_META,
  type ModelAsset,
  type ModelAssetCategory,
  type ModelAssetSavePayload,
  type ModelFileFormat,
  type ModelSchema,
} from '../../types/modelAsset'
import type { WorkListItem } from '../../types/work'

const loading = ref(false)
const assets = ref<ModelAsset[]>([])
const works = ref<WorkListItem[]>([])
const schema = ref<ModelSchema>(DEFAULT_MODEL_SCHEMA)
const coverUrlMap = reactive<Record<string, string>>({})

const activeCategory = ref<ModelAssetCategory | 'all'>('all')
const selectedFacets = reactive<Record<string, string[]>>({})
const selectedFormats = ref<ModelFileFormat[]>([])
const keyword = ref('')
const filterWorkId = ref('')
const onlyPreviewable = ref(false)
const facetPanelExpanded = ref(true)
const schemaDrawerVisible = ref(false)

const FILTERABLE_FORMATS: ModelFileFormat[] = ['glb', 'fbx', 'blend', 'obj', 'stl', 'zip']

const formVisible = ref(false)
const editingAsset = ref<ModelAsset | null>(null)
const formSubmitting = ref(false)

const detailVisible = ref(false)
const activeAsset = ref<ModelAsset | null>(null)

const categorySegmentOptions = computed(() => [
  { label: '全部', value: 'all' },
  ...schema.value.categories
    .filter((c) => c.enabled !== false)
    .map((item) => ({ label: item.label, value: item.value })),
])

/** 当前分类下展示的多条件筛选维度 */
const visibleFacetDefs = computed(() =>
  getFacetDefinitionsForCategory(activeCategory.value, schema.value.facets),
)

/** 是否存在任何已激活的多维筛选条件 */
const activeFilterChips = computed(() => {
  const chips: {
    id: string
    groupLabel: string
    valueLabel: string
    remove: () => void
  }[] = []

  for (const def of visibleFacetDefs.value) {
    const vals = selectedFacets[def.key] ?? []
    for (const v of vals) {
      chips.push({
        id: `facet:${def.key}:${v}`,
        groupLabel: def.label,
        valueLabel: getFacetOptionLabel(def.key, v, schema.value.facets),
        remove: () => toggleFacetOption(def.key, v),
      })
    }
  }

  for (const fmt of selectedFormats.value) {
    chips.push({
      id: `format:${fmt}`,
      groupLabel: '格式',
      valueLabel: MODEL_FORMAT_META[fmt].label,
      remove: () => toggleFormat(fmt),
    })
  }

  if (filterWorkId.value) {
    const work = works.value.find((w) => String(w.id) === filterWorkId.value)
    chips.push({
      id: 'work',
      groupLabel: '作品',
      valueLabel: work?.title ?? filterWorkId.value,
      remove: () => {
        filterWorkId.value = ''
      },
    })
  }

  if (onlyPreviewable.value) {
    chips.push({
      id: 'previewable',
      groupLabel: '预览',
      valueLabel: '仅看 3D 可预览',
      remove: () => {
        onlyPreviewable.value = false
      },
    })
  }

  if (keyword.value.trim()) {
    chips.push({
      id: 'keyword',
      groupLabel: '关键词',
      valueLabel: keyword.value.trim(),
      remove: () => {
        keyword.value = ''
      },
    })
  }

  return chips
})

const isFacetChecked = (facetKey: string, value: string) =>
  (selectedFacets[facetKey] ?? []).includes(value)

const toggleFacetOption = (facetKey: string, value: string) => {
  const current = selectedFacets[facetKey] ?? []
  if (current.includes(value)) {
    selectedFacets[facetKey] = current.filter((v) => v !== value)
  } else {
    selectedFacets[facetKey] = [...current, value]
  }
  void loadAssets()
}

const clearFacetGroup = (facetKey: string) => {
  selectedFacets[facetKey] = []
  void loadAssets()
}

const toggleFormat = (fmt: ModelFileFormat) => {
  if (selectedFormats.value.includes(fmt)) {
    selectedFormats.value = selectedFormats.value.filter((f) => f !== fmt)
  } else {
    selectedFormats.value = [...selectedFormats.value, fmt]
  }
  void loadAssets()
}

const clearFormats = () => {
  selectedFormats.value = []
  void loadAssets()
}

const resetAllFilters = () => {
  for (const key of Object.keys(selectedFacets)) {
    selectedFacets[key] = []
  }
  selectedFormats.value = []
  filterWorkId.value = ''
  onlyPreviewable.value = false
  keyword.value = ''
  void loadAssets()
}

const totalPreviewableCount = computed(() => assets.value.filter((a) => Boolean(a.previewGlbUrl)).length)
const totalUsageCount = computed(() =>
  assets.value.reduce((sum, a) => sum + a.usages.length, 0),
)

const hydrateCovers = async (list: ModelAsset[]) => {
  await Promise.all(
    list.map(async (item) => {
      if (!item.coverUrl) {
        delete coverUrlMap[item.id]
        return
      }
      const { coverUrl } = await resolveAssetUrls(item)
      if (coverUrl) {
        coverUrlMap[item.id] = coverUrl
      }
    }),
  )
}

const loadAssets = async () => {
  loading.value = true
  try {
    const activeFacets: Record<string, string[]> = {}
    for (const def of visibleFacetDefs.value) {
      const vals = selectedFacets[def.key]
      if (vals && vals.length > 0) {
        activeFacets[def.key] = [...vals]
      }
    }
    const list = await fetchModelAssets({
      category: activeCategory.value,
      facets: Object.keys(activeFacets).length > 0 ? activeFacets : undefined,
      formats: selectedFormats.value.length > 0 ? [...selectedFormats.value] : undefined,
      keyword: keyword.value,
      workId: filterWorkId.value || undefined,
      onlyPreviewable: onlyPreviewable.value,
    })
    assets.value = list
    await hydrateCovers(list)
    if (activeAsset.value) {
      const refreshed = list.find((a) => a.id === activeAsset.value!.id)
      if (refreshed) activeAsset.value = refreshed
    }
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '加载 3D 模型库失败')
  } finally {
    loading.value = false
  }
}

const loadWorks = async () => {
  try {
    const res = await fetchWorks({ pageNum: 1, pageSize: 100 })
    works.value = res.records ?? []
  } catch {
    works.value = []
  }
}

const loadSchema = async () => {
  try {
    const remote = await fetchModelSchema(false)
    if (remote.categories.length > 0 || remote.facets.length > 0) {
      schema.value = remote
    }
  } catch {
    // 后端未初始化或网络失败时保留预置默认 Schema
  }
}

const handleSchemaUpdated = (updated: ModelSchema) => {
  schema.value = {
    categories: updated.categories.filter((c) => c.enabled !== false),
    facets: updated.facets.filter((f) => f.enabled !== false),
  }
  if (
    activeCategory.value !== 'all' &&
    !schema.value.categories.some((c) => c.value === activeCategory.value)
  ) {
    activeCategory.value = 'all'
  }
  void loadAssets()
}

onMounted(() => {
  void loadSchema()
  void loadAssets()
  void loadWorks()
})

watch(activeCategory, (nextCategory) => {
  // 切换一级分类时清理不属于新分类的专属条件，保留通用维度
  const validKeys = new Set(
    getFacetDefinitionsForCategory(nextCategory, schema.value.facets).map((d) => d.key),
  )
  for (const key of Object.keys(selectedFacets)) {
    if (!validKeys.has(key)) {
      selectedFacets[key] = []
    }
  }
  void loadAssets()
})

watch([filterWorkId, onlyPreviewable], () => {
  void loadAssets()
})

let searchTimer: ReturnType<typeof setTimeout> | null = null
watch(keyword, () => {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    void loadAssets()
  }, 220)
})

const openCreateDialog = () => {
  editingAsset.value = null
  formVisible.value = true
}

const openEditDialog = (asset: ModelAsset) => {
  editingAsset.value = asset
  formVisible.value = true
}

const openDetail = (asset: ModelAsset) => {
  activeAsset.value = asset
  detailVisible.value = true
}

const handleFormSubmit = async (payload: ModelAssetSavePayload) => {
  formSubmitting.value = true
  try {
    if (editingAsset.value) {
      const updated = await updateModelAsset(editingAsset.value.id, payload)
      if (activeAsset.value?.id === updated.id) {
        activeAsset.value = updated
      }
      ElMessage.success('已更新模型资产信息')
    } else {
      const created = await createModelAsset(payload)
      ElMessage.success('已上传并入库 3D 模型资产')
      activeAsset.value = created
      detailVisible.value = true
    }
    formVisible.value = false
    await loadAssets()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存模型资产失败')
  } finally {
    formSubmitting.value = false
  }
}

const handleAssetUpdated = async (updated: ModelAsset) => {
  activeAsset.value = updated
  await loadAssets()
}

const handleAssetDelete = async (assetId: string) => {
  try {
    await deleteModelAsset(assetId)
    detailVisible.value = false
    activeAsset.value = null
    ElMessage.success('已删除模型资产')
    await loadAssets()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '删除失败')
  }
}

const distinctFormats = (asset: ModelAsset) => {
  const seen = new Set<string>()
  return asset.files
    .map((f) => f.format)
    .filter((fmt) => {
      if (seen.has(fmt)) return false
      seen.add(fmt)
      return true
    })
}

const distinctWorkCount = (asset: ModelAsset) => {
  return new Set(asset.usages.map((u) => String(u.workId))).size
}
</script>

<template>
  <div class="models-page">
    <header class="models-header">
      <div class="models-header__left">
        <div class="models-header__title-row">
          <h1 class="models-header__title">3D 模型库</h1>
          <ElTag size="small" type="info" effect="plain">全局资产库</ElTag>
        </div>
        <p class="models-header__sub">
          统一管理角色、场景与道具的 3D 资产：支持多格式上传下载，含 <code>.glb</code> 自动开启网页 3D 预览与视角截图参考，并追踪关联作品。
        </p>
      </div>

      <div class="models-header__right">
        <div class="models-stats">
          <div class="models-stats__item">
            <span class="models-stats__val">{{ assets.length }}</span>
            <span class="models-stats__lbl">当前展示</span>
          </div>
          <div class="models-stats__item">
            <span class="models-stats__val">{{ totalPreviewableCount }}</span>
            <span class="models-stats__lbl">支持 3D 预览</span>
          </div>
          <div class="models-stats__item">
            <span class="models-stats__val">{{ totalUsageCount }}</span>
            <span class="models-stats__lbl">作品引用次</span>
          </div>
        </div>
        <ElButton plain @click="schemaDrawerVisible = true">
          <Icon icon="lucide:settings-2" class="btn-icon" />
          <span>分类与维度</span>
        </ElButton>
        <ElButton type="primary" @click="openCreateDialog">
          <Icon icon="lucide:upload" class="btn-icon" />
          <span>上传模型</span>
        </ElButton>
      </div>
    </header>

    <section class="models-toolbar">
      <div class="models-toolbar__top">
        <ElSegmented v-model="activeCategory" :options="categorySegmentOptions" />

        <div class="models-toolbar__filters">
          <ElInput
            v-model="keyword"
            clearable
            placeholder="搜索模型名称、标签或备注…"
            style="width: 240px"
          >
            <template #prefix>
              <Icon icon="lucide:search" />
            </template>
          </ElInput>

          <ElSelect
            v-model="filterWorkId"
            clearable
            filterable
            placeholder="按关联作品筛选"
            style="width: 190px"
          >
            <ElOption
              v-for="w in works"
              :key="String(w.id)"
              :label="w.title"
              :value="String(w.id)"
            />
          </ElSelect>

          <label class="models-toolbar__switch">
            <span>仅看 3D 可预览</span>
            <ElSwitch v-model="onlyPreviewable" size="small" />
          </label>

          <ElButton
            size="small"
            plain
            @click="facetPanelExpanded = !facetPanelExpanded"
          >
            <Icon :icon="facetPanelExpanded ? 'lucide:chevron-up' : 'lucide:sliders-horizontal'" class="btn-icon" />
            <span>{{ facetPanelExpanded ? '收起筛选' : '展开多条件' }}</span>
          </ElButton>
        </div>
      </div>

      <!-- 分类联动多条件筛选面板 -->
      <div v-if="facetPanelExpanded" class="models-facets">
        <div
          v-for="def in visibleFacetDefs"
          :key="def.key"
          class="models-facets__row"
        >
          <span class="models-facets__label">{{ def.label }}</span>
          <div class="models-facets__options">
            <ElCheckTag
              :checked="(selectedFacets[def.key]?.length ?? 0) === 0"
              @change="clearFacetGroup(def.key)"
            >
              不限
            </ElCheckTag>
            <ElCheckTag
              v-for="opt in def.options"
              :key="opt.value"
              :checked="isFacetChecked(def.key, opt.value)"
              @change="toggleFacetOption(def.key, opt.value)"
            >
              {{ opt.label }}
            </ElCheckTag>
          </div>
        </div>

        <div class="models-facets__row">
          <span class="models-facets__label">文件格式</span>
          <div class="models-facets__options">
            <ElCheckTag
              :checked="selectedFormats.length === 0"
              @change="clearFormats"
            >
              不限
            </ElCheckTag>
            <ElCheckTag
              v-for="fmt in FILTERABLE_FORMATS"
              :key="fmt"
              :checked="selectedFormats.includes(fmt)"
              @change="toggleFormat(fmt)"
            >
              {{ MODEL_FORMAT_META[fmt].label }}
            </ElCheckTag>
          </div>
        </div>
      </div>

      <!-- 已选条件汇总条 -->
      <div v-if="activeFilterChips.length > 0" class="models-active-bar">
        <span class="models-active-bar__label">
          <Icon icon="lucide:filter" />
          <span>已选条件（{{ activeFilterChips.length }}）</span>
        </span>
        <div class="models-active-bar__chips">
          <ElTag
            v-for="chip in activeFilterChips"
            :key="chip.id"
            size="small"
            closable
            type="primary"
            effect="plain"
            @close="chip.remove()"
          >
            {{ chip.groupLabel }}：{{ chip.valueLabel }}
          </ElTag>
        </div>
        <ElButton size="small" link type="primary" @click="resetAllFilters">
          重置全部
        </ElButton>
      </div>
    </section>

    <section v-loading="loading" class="models-grid-wrap">
      <div v-if="assets.length > 0" class="models-grid">
        <article
          v-for="asset in assets"
          :key="asset.id"
          class="model-card"
          @click="openDetail(asset)"
        >
          <div class="model-card__visual">
            <img
              v-if="coverUrlMap[asset.id]"
              :src="coverUrlMap[asset.id]"
              :alt="asset.name"
              class="model-card__cover"
            />
            <div v-else class="model-card__placeholder">
              <Icon
                :icon="asset.previewGlbUrl ? 'lucide:box' : getCategoryIcon(asset.category, schema.categories)"
                class="model-card__placeholder-icon"
              />
              <span class="model-card__placeholder-text">
                {{ asset.previewGlbUrl ? '点击打开 3D 交互预览' : '未上传 .glb · 点击查看备注与下载' }}
              </span>
            </div>

            <div class="model-card__badges-top">
              <ElTag v-if="asset.previewGlbUrl" size="small" type="success" effect="dark">
                3D 预览
              </ElTag>
              <ElTag v-else size="small" type="warning" effect="dark">
                {{
                  distinctFormats(asset)[0]
                    ? MODEL_FORMAT_META[distinctFormats(asset)[0]!].label
                    : '说明文档'
                }}
              </ElTag>
              <ElTag size="small" type="info">
                {{ getCategoryLabel(asset.category, schema.categories) }}
              </ElTag>
            </div>

            <div v-if="distinctWorkCount(asset) > 0" class="model-card__usage-badge">
              <Icon icon="lucide:clapperboard" />
              <span>{{ distinctWorkCount(asset) }} 部作品使用</span>
            </div>
          </div>

          <div class="model-card__body">
            <h3 class="model-card__title" :title="asset.name">{{ asset.name }}</h3>
            <div v-if="getAssetFacetEntries(asset, schema.facets).length > 0" class="model-card__facets">
              <ElTag
                v-for="entry in getAssetFacetEntries(asset, schema.facets).slice(0, 4)"
                :key="entry.key"
                size="small"
                type="info"
                effect="plain"
              >
                {{ entry.valueLabel }}
              </ElTag>
            </div>
            <p class="model-card__desc">
              {{ asset.description || '暂无备注说明' }}
            </p>

            <div class="model-card__footer">
              <div class="model-card__formats">
                <ElTag
                  v-for="fmt in distinctFormats(asset).slice(0, 4)"
                  :key="fmt"
                  size="small"
                  :type="MODEL_FORMAT_META[fmt].tagType"
                  effect="plain"
                >
                  {{ MODEL_FORMAT_META[fmt].label }}
                </ElTag>
              </div>
              <span class="model-card__file-count">{{ asset.files.length }} 个文件</span>
            </div>
          </div>
        </article>
      </div>

      <ElEmpty
        v-else-if="!loading"
        description="暂无符合条件的 3D 模型资产，点击右上角「上传模型」开始沉淀资产库"
      >
        <ElButton type="primary" @click="openCreateDialog">上传第一个模型</ElButton>
      </ElEmpty>
    </section>

    <ModelAssetFormDialog
      v-model:visible="formVisible"
      :editing-asset="editingAsset"
      :schema="schema"
      :submitting="formSubmitting"
      @submit="handleFormSubmit"
    />

    <ModelAssetDetailDrawer
      v-model:visible="detailVisible"
      :asset="activeAsset"
      :schema="schema"
      :works="works"
      @updated="handleAssetUpdated"
      @edit="openEditDialog"
      @delete="handleAssetDelete"
    />

    <ModelSchemaManagerDrawer
      v-model:visible="schemaDrawerVisible"
      @updated="handleSchemaUpdated"
    />
  </div>
</template>

<style scoped lang="scss">
.models-page {
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: var(--space-page-y) var(--space-page-x);
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.models-header {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px;

  &__title-row {
    display: flex;
    align-items: center;
    gap: 10px;
  }

  &__title {
    margin: 0;
    font-size: 24px;
    font-weight: 700;
    color: var(--color-text-primary);
  }

  &__sub {
    margin: 6px 0 0;
    font-size: 13px;
    color: var(--color-text-secondary);
    line-height: 1.6;

    code {
      font-family: var(--font-mono);
      font-size: 12px;
      padding: 1px 5px;
      border-radius: var(--radius-sm);
      background: var(--color-bg-soft);
      color: var(--color-text-primary);
    }
  }

  &__right {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 16px;
  }
}

.models-stats {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 8px 14px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);

  &__item {
    display: flex;
    flex-direction: column;
    align-items: center;
    min-width: 56px;
  }

  &__val {
    font-size: 16px;
    font-weight: 700;
    color: var(--color-text-primary);
    line-height: 1.2;
  }

  &__lbl {
    font-size: 11px;
    color: var(--color-text-secondary);
  }
}

.models-toolbar {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 14px 16px;
  border-radius: var(--radius-xl);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);

  &__top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 12px;
  }

  &__filters {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 10px;
  }

  &__switch {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    color: var(--color-text-secondary);
  }
}

.models-facets {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-top: 12px;
  border-top: 1px dashed var(--color-border);

  &__row {
    display: flex;
    align-items: flex-start;
    gap: 12px;
  }

  &__label {
    flex-shrink: 0;
    width: 64px;
    padding-top: 4px;
    font-size: 12px;
    font-weight: 500;
    color: var(--color-text-secondary);
  }

  &__options {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
    flex: 1;
    min-width: 0;
  }
}

.models-active-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 10px;
  border-top: 1px solid var(--color-border);

  &__label {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__chips {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
    flex: 1;
    min-width: 0;
  }
}

.models-grid-wrap {
  min-height: 280px;
}

.models-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 18px;
}

.model-card {
  display: flex;
  flex-direction: column;
  border-radius: var(--radius-xl);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  overflow: hidden;
  cursor: pointer;
  transition:
    transform var(--duration-leave) var(--ease-soft),
    border-color var(--duration-leave) var(--ease-soft),
    box-shadow var(--duration-leave) var(--ease-soft);

  &:hover {
    transform: translateY(-2px);
    border-color: var(--color-border-strong);
    box-shadow: var(--shadow-md);
  }

  &__visual {
    position: relative;
    aspect-ratio: 16 / 10;
    background: var(--color-bg-soft);
    overflow: hidden;
  }

  &__cover {
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
  }

  &__placeholder {
    width: 100%;
    height: 100%;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 8px;
    padding: 16px;
    color: var(--color-text-secondary);
    text-align: center;
  }

  &__placeholder-icon {
    font-size: 32px;
    color: var(--color-brand);
    opacity: 0.75;
  }

  &__placeholder-text {
    font-size: 12px;
  }

  &__badges-top {
    position: absolute;
    top: 10px;
    left: 10px;
    display: flex;
    align-items: center;
    gap: 6px;
  }

  &__usage-badge {
    position: absolute;
    right: 10px;
    bottom: 10px;
    display: inline-flex;
    align-items: center;
    gap: 4px;
    padding: 3px 8px;
    border-radius: 999px;
    background: color-mix(in srgb, var(--color-bg-elevated) 82%, transparent);
    color: var(--color-on-brand);
    font-size: 11px;
    font-weight: 500;
  }

  &__body {
    padding: 14px;
    display: flex;
    flex-direction: column;
    gap: 8px;
    flex: 1;
  }

  &__title {
    margin: 0;
    font-size: 15px;
    font-weight: 600;
    color: var(--color-text-primary);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__facets {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 4px;
  }

  &__desc {
    margin: 0;
    font-size: 12px;
    line-height: 1.55;
    color: var(--color-text-secondary);
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
    min-height: 37px;
  }

  &__footer {
    margin-top: auto;
    padding-top: 8px;
    border-top: 1px solid var(--color-border);
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
  }

  &__formats {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 4px;
  }

  &__file-count {
    font-size: 11px;
    color: var(--color-text-secondary);
    flex-shrink: 0;
  }
}

.btn-icon {
  margin-right: 4px;
}
</style>
