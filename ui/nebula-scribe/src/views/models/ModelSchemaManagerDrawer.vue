<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDrawer,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElSelect,
  ElSwitch,
  ElTabPane,
  ElTabs,
  ElTag,
  vLoading,
} from 'element-plus'
import {
  deleteModelCategory,
  deleteModelFacet,
  fetchModelSchema,
  saveModelCategory,
  saveModelFacet,
} from '../../api/modelAsset'
import {
  MODEL_CATEGORY_ICON_PRESETS,
  type ModelCategoryDefinition,
  type ModelFacetDefinition,
  type ModelFacetOption,
  type ModelSchema,
} from '../../types/modelAsset'

const props = defineProps<{
  visible: boolean
}>()

const emit = defineEmits<{
  (e: 'update:visible', val: boolean): void
  (e: 'updated', schema: ModelSchema): void
}>()

const activeTab = ref<'categories' | 'facets'>('categories')
const loading = ref(false)
const saving = ref(false)
const schema = ref<ModelSchema>({ categories: [], facets: [] })

// ---- 分类编辑表单 ----
const editingCategoryId = ref<number | undefined>(undefined)
const categoryForm = reactive({
  code: '',
  label: '',
  icon: 'lucide:box',
  sortOrder: 100,
  enabled: true,
})

// ---- 维度编辑表单 ----
const editingFacetId = ref<number | undefined>(undefined)
const facetForm = reactive({
  key: '',
  label: '',
  categories: [] as string[],
  options: [] as ModelFacetOption[],
  sortOrder: 100,
  enabled: true,
})
const newOptionValue = ref('')
const newOptionLabel = ref('')

const categoryOptions = computed(() =>
  schema.value.categories.map((c) => ({ label: c.label, value: c.value })),
)

const resetCategoryForm = () => {
  editingCategoryId.value = undefined
  categoryForm.code = ''
  categoryForm.label = ''
  categoryForm.icon = 'lucide:box'
  categoryForm.sortOrder = (schema.value.categories.length + 1) * 10
  categoryForm.enabled = true
}

const resetFacetForm = () => {
  editingFacetId.value = undefined
  facetForm.key = ''
  facetForm.label = ''
  facetForm.categories = []
  facetForm.options = []
  facetForm.sortOrder = (schema.value.facets.length + 1) * 10
  facetForm.enabled = true
  newOptionValue.value = ''
  newOptionLabel.value = ''
}

const loadSchema = async () => {
  loading.value = true
  try {
    schema.value = await fetchModelSchema(true)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '加载分类与维度配置失败')
  } finally {
    loading.value = false
  }
}

watch(
  () => props.visible,
  (open) => {
    if (open) {
      resetCategoryForm()
      resetFacetForm()
      void loadSchema()
    }
  },
)

const startEditCategory = (cat: ModelCategoryDefinition) => {
  editingCategoryId.value = cat.id
  categoryForm.code = cat.value
  categoryForm.label = cat.label
  categoryForm.icon = cat.icon || 'lucide:box'
  categoryForm.sortOrder = cat.sortOrder ?? 100
  categoryForm.enabled = cat.enabled !== false
}

const handleSaveCategory = async () => {
  if (!categoryForm.code.trim() || !categoryForm.label.trim()) {
    ElMessage.warning('请填写分类编码与名称')
    return
  }
  saving.value = true
  try {
    schema.value = await saveModelCategory({
      id: editingCategoryId.value,
      code: categoryForm.code.trim(),
      label: categoryForm.label.trim(),
      icon: categoryForm.icon,
      sortOrder: categoryForm.sortOrder,
      enabled: categoryForm.enabled,
    })
    ElMessage.success(editingCategoryId.value ? '已更新分类' : '已新增分类')
    resetCategoryForm()
    emit('updated', schema.value)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存分类失败')
  } finally {
    saving.value = false
  }
}

const handleDeleteCategory = async (cat: ModelCategoryDefinition) => {
  if (!cat.id) return
  saving.value = true
  try {
    schema.value = await deleteModelCategory(cat.id)
    if (editingCategoryId.value === cat.id) resetCategoryForm()
    ElMessage.success('已删除分类')
    emit('updated', schema.value)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '删除分类失败')
  } finally {
    saving.value = false
  }
}

const startEditFacet = (facet: ModelFacetDefinition) => {
  editingFacetId.value = facet.id
  facetForm.key = facet.key
  facetForm.label = facet.label
  facetForm.categories = [...facet.categories]
  facetForm.options = facet.options.map((o) => ({ ...o }))
  facetForm.sortOrder = facet.sortOrder ?? 100
  facetForm.enabled = facet.enabled !== false
}

const addFacetOption = () => {
  const label = newOptionLabel.value.trim()
  const value = (newOptionValue.value.trim() || label).replace(/\s+/g, '_')
  if (!label) {
    ElMessage.warning('请输入选项名称')
    return
  }
  if (facetForm.options.some((o) => o.value === value)) {
    ElMessage.warning(`选项值「${value}」已存在`)
    return
  }
  facetForm.options.push({ value, label })
  newOptionValue.value = ''
  newOptionLabel.value = ''
}

const removeFacetOption = (value: string) => {
  facetForm.options = facetForm.options.filter((o) => o.value !== value)
}

const handleSaveFacet = async () => {
  if (!facetForm.key.trim() || !facetForm.label.trim()) {
    ElMessage.warning('请填写维度编码与名称')
    return
  }
  if (facetForm.options.length === 0) {
    ElMessage.warning('请至少添加一个可选项')
    return
  }
  saving.value = true
  try {
    schema.value = await saveModelFacet({
      id: editingFacetId.value,
      key: facetForm.key.trim(),
      label: facetForm.label.trim(),
      categories: [...facetForm.categories],
      options: facetForm.options.map((o) => ({ ...o })),
      sortOrder: facetForm.sortOrder,
      enabled: facetForm.enabled,
    })
    ElMessage.success(editingFacetId.value ? '已更新筛选维度' : '已新增筛选维度')
    resetFacetForm()
    emit('updated', schema.value)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存筛选维度失败')
  } finally {
    saving.value = false
  }
}

const handleDeleteFacet = async (facet: ModelFacetDefinition) => {
  if (!facet.id) return
  saving.value = true
  try {
    schema.value = await deleteModelFacet(facet.id)
    if (editingFacetId.value === facet.id) resetFacetForm()
    ElMessage.success('已删除筛选维度')
    emit('updated', schema.value)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '删除筛选维度失败')
  } finally {
    saving.value = false
  }
}

const categoryLabelOf = (code: string) =>
  schema.value.categories.find((c) => c.value === code)?.label ?? code
</script>

<template>
  <ElDrawer
    :model-value="visible"
    title="分类与多条件筛选配置"
    size="720px"
    destroy-on-close
    @update:model-value="emit('update:visible', $event)"
  >
    <div v-loading="loading" class="schema-drawer">
      <p class="schema-drawer__hint">
        动态管理 3D 模型库的一级分类与各分类下的多条件筛选维度，保存后列表筛选面板与上传表单立即生效。
      </p>

      <ElTabs v-model="activeTab">
        <!-- Tab 1：一级分类管理 -->
        <ElTabPane label="一级分类" name="categories">
          <div class="schema-editor">
            <div class="schema-editor__head">
              <span>{{ editingCategoryId ? '编辑分类' : '新增分类' }}</span>
              <ElButton v-if="editingCategoryId" size="small" link @click="resetCategoryForm">
                取消编辑
              </ElButton>
            </div>
            <ElForm label-position="top">
              <div class="schema-editor__grid">
                <ElFormItem label="分类编码（英文标识）" required>
                  <ElInput
                    v-model="categoryForm.code"
                    placeholder="如：character / scene / vfx"
                    clearable
                  />
                </ElFormItem>
                <ElFormItem label="显示名称" required>
                  <ElInput v-model="categoryForm.label" placeholder="如：角色 / 场景 / 特效" clearable />
                </ElFormItem>
                <ElFormItem label="图标">
                  <ElSelect v-model="categoryForm.icon" style="width: 100%">
                    <ElOption
                      v-for="item in MODEL_CATEGORY_ICON_PRESETS"
                      :key="item.value"
                      :label="item.label"
                      :value="item.value"
                    />
                  </ElSelect>
                </ElFormItem>
                <ElFormItem label="排序与状态">
                  <div class="schema-editor__inline">
                    <ElInputNumber v-model="categoryForm.sortOrder" :min="0" :max="9999" size="small" />
                    <ElSwitch v-model="categoryForm.enabled" active-text="启用" inactive-text="停用" />
                  </div>
                </ElFormItem>
              </div>
              <ElButton type="primary" :loading="saving" @click="handleSaveCategory">
                {{ editingCategoryId ? '保存修改' : '添加分类' }}
              </ElButton>
            </ElForm>
          </div>

          <div class="schema-list">
            <div v-for="cat in schema.categories" :key="cat.value" class="schema-row">
              <div class="schema-row__main">
                <div class="schema-row__title">
                  <Icon :icon="cat.icon || 'lucide:box'" />
                  <strong>{{ cat.label }}</strong>
                  <ElTag size="small" type="info" effect="plain">{{ cat.value }}</ElTag>
                  <ElTag v-if="cat.enabled === false" size="small" type="warning">已停用</ElTag>
                </div>
                <span class="schema-row__meta">排序：{{ cat.sortOrder ?? 0 }}</span>
              </div>
              <div class="schema-row__ops">
                <ElButton size="small" text type="primary" @click="startEditCategory(cat)">
                  编辑
                </ElButton>
                <ElPopconfirm
                  v-if="cat.id"
                  title="确认删除该分类？"
                  confirm-button-text="删除"
                  cancel-button-text="取消"
                  @confirm="handleDeleteCategory(cat)"
                >
                  <template #reference>
                    <ElButton size="small" text type="danger">删除</ElButton>
                  </template>
                </ElPopconfirm>
              </div>
            </div>
          </div>
        </ElTabPane>

        <!-- Tab 2：筛选维度管理 -->
        <ElTabPane label="筛选维度与选项" name="facets">
          <div class="schema-editor">
            <div class="schema-editor__head">
              <span>{{ editingFacetId ? '编辑筛选维度' : '新增筛选维度' }}</span>
              <ElButton v-if="editingFacetId" size="small" link @click="resetFacetForm">
                取消编辑
              </ElButton>
            </div>
            <ElForm label-position="top">
              <div class="schema-editor__grid">
                <ElFormItem label="维度编码（英文键名）" required>
                  <ElInput v-model="facetForm.key" placeholder="如：gender / sceneStyle" clearable />
                </ElFormItem>
                <ElFormItem label="维度名称" required>
                  <ElInput v-model="facetForm.label" placeholder="如：性别 / 场景风格" clearable />
                </ElFormItem>
                <ElFormItem label="适用分类（留空表示全分类通用）">
                  <ElSelect
                    v-model="facetForm.categories"
                    multiple
                    clearable
                    placeholder="留空 = 全分类通用"
                    style="width: 100%"
                  >
                    <ElOption
                      v-for="opt in categoryOptions"
                      :key="opt.value"
                      :label="opt.label"
                      :value="opt.value"
                    />
                  </ElSelect>
                </ElFormItem>
                <ElFormItem label="排序与状态">
                  <div class="schema-editor__inline">
                    <ElInputNumber v-model="facetForm.sortOrder" :min="0" :max="9999" size="small" />
                    <ElSwitch v-model="facetForm.enabled" active-text="启用" inactive-text="停用" />
                  </div>
                </ElFormItem>
              </div>

              <ElFormItem label="可选项列表" required>
                <div class="schema-options">
                  <div class="schema-options__tags">
                    <ElTag
                      v-for="opt in facetForm.options"
                      :key="opt.value"
                      closable
                      type="primary"
                      effect="plain"
                      @close="removeFacetOption(opt.value)"
                    >
                      {{ opt.label }} ({{ opt.value }})
                    </ElTag>
                  </div>
                  <div class="schema-options__adder">
                    <ElInput
                      v-model="newOptionLabel"
                      size="small"
                      placeholder="选项显示名（如：古风仙侠）"
                      style="width: 180px"
                      @keyup.enter.prevent="addFacetOption"
                    />
                    <ElInput
                      v-model="newOptionValue"
                      size="small"
                      placeholder="编码值（选填，如：ancient_cn）"
                      style="width: 180px"
                      @keyup.enter.prevent="addFacetOption"
                    />
                    <ElButton size="small" plain @click="addFacetOption">
                      <Icon icon="lucide:plus" class="schema-icon" />
                      <span>添加选项</span>
                    </ElButton>
                  </div>
                </div>
              </ElFormItem>

              <ElButton type="primary" :loading="saving" @click="handleSaveFacet">
                {{ editingFacetId ? '保存维度修改' : '添加筛选维度' }}
              </ElButton>
            </ElForm>
          </div>

          <div class="schema-list">
            <div v-for="facet in schema.facets" :key="facet.key" class="schema-row">
              <div class="schema-row__main">
                <div class="schema-row__title">
                  <strong>{{ facet.label }}</strong>
                  <ElTag size="small" type="info" effect="plain">{{ facet.key }}</ElTag>
                  <ElTag v-if="facet.categories.length === 0" size="small" type="success" effect="plain">
                    全分类通用
                  </ElTag>
                  <ElTag
                    v-for="catCode in facet.categories"
                    :key="catCode"
                    size="small"
                    type="primary"
                    effect="plain"
                  >
                    {{ categoryLabelOf(catCode) }}
                  </ElTag>
                  <ElTag v-if="facet.enabled === false" size="small" type="warning">已停用</ElTag>
                </div>
                <div class="schema-row__options">
                  <ElTag
                    v-for="opt in facet.options"
                    :key="opt.value"
                    size="small"
                    type="info"
                    effect="plain"
                  >
                    {{ opt.label }}
                  </ElTag>
                </div>
              </div>
              <div class="schema-row__ops">
                <ElButton size="small" text type="primary" @click="startEditFacet(facet)">
                  编辑
                </ElButton>
                <ElPopconfirm
                  v-if="facet.id"
                  title="确认删除该筛选维度？"
                  confirm-button-text="删除"
                  cancel-button-text="取消"
                  @confirm="handleDeleteFacet(facet)"
                >
                  <template #reference>
                    <ElButton size="small" text type="danger">删除</ElButton>
                  </template>
                </ElPopconfirm>
              </div>
            </div>
          </div>
        </ElTabPane>
      </ElTabs>
    </div>
  </ElDrawer>
</template>

<style scoped lang="scss">
.schema-drawer {
  display: flex;
  flex-direction: column;
  gap: 12px;

  &__hint {
    margin: 0;
    font-size: 12px;
    color: var(--color-text-secondary);
    line-height: 1.6;
  }
}

.schema-editor {
  padding: 14px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);
  margin-bottom: 16px;

  &__head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 12px;
    font-size: 13px;
    font-weight: 600;
    color: var(--color-text-primary);
  }

  &__grid {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px 14px;
  }

  &__inline {
    display: flex;
    align-items: center;
    gap: 12px;
  }
}

.schema-options {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 8px;

  &__tags {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }

  &__adder {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
}

.schema-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.schema-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 12px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);

  &__main {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }

  &__title {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 6px;
    font-size: 13px;
    color: var(--color-text-primary);
  }

  &__meta {
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__options {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
  }

  &__ops {
    display: flex;
    align-items: center;
    gap: 4px;
    flex-shrink: 0;
  }
}

.schema-icon {
  margin-right: 4px;
}
</style>
