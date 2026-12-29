<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElCheckbox,
  ElCheckboxGroup,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElProgress,
  ElSelect,
  ElTabPane,
  ElTabs,
  ElTag,
} from 'element-plus'
import { deleteWork, fetchWorkDetail, updateWork } from '../../api/work'
import StateBlock from '../../components/StateBlock.vue'
import ChapterToc from './components/ChapterToc.vue'
import { formatCount, formatRelative } from '../../utils/format'
import {
  DEFAULT_WORK_MODULES,
  resolveWorkModules,
  resolveWorkType,
  WORK_AUDIENCE_LABEL,
  WORK_MODULE_LABEL,
  WORK_STATUS_LABEL,
  WORK_TYPE_LABEL,
  WORK_TYPE_SHORT_LABEL,
  type WorkAudience,
  type WorkDetail,
  type WorkModule,
  type WorkStatus,
  type WorkType,
  type WorkUpdateRequest,
} from '../../types/work'

const route = useRoute()
const router = useRouter()

const workId = computed(() => String(route.params.id))

const work = ref<WorkDetail | null>(null)
const loading = ref(true)
const loadError = ref('')
const activeTab = ref<'toc' | 'settings'>('toc')

/** 表单用纯字符串承载，数组字段以逗号分隔编辑，提交时再拆 */
interface FormState {
  title: string
  workType: WorkType
  enabledModules: WorkModule[]
  status: WorkStatus
  summary: string
  logline: string
  intro: string
  audience: WorkAudience | ''
  genre: string
  tags: string
  protagonists: string
  targetWordCount: number | null
}

const form = reactive<FormState>({
  title: '',
  workType: 'novel',
  enabledModules: [...DEFAULT_WORK_MODULES.novel],
  status: 'draft',
  summary: '',
  logline: '',
  intro: '',
  audience: '',
  genre: '',
  tags: '',
  protagonists: '',
  targetWordCount: null,
})

const snapshot = ref('')

const saving = ref(false)
const saveError = ref('')
const savedHint = ref(false)
const submitted = ref(false)
let savedTimer: ReturnType<typeof setTimeout> | undefined

const deleting = ref(false)
const deleteError = ref('')

const statusOptions = Object.entries(WORK_STATUS_LABEL) as Array<[WorkStatus, string]>
const audienceOptions = Object.entries(WORK_AUDIENCE_LABEL) as Array<[WorkAudience, string]>
const workTypeOptions = Object.entries(WORK_TYPE_LABEL) as Array<[WorkType, string]>
const moduleOptions = Object.entries(WORK_MODULE_LABEL) as Array<[WorkModule, string]>

const currentWorkType = computed(() => resolveWorkType(work.value))
const currentModules = computed(() => resolveWorkModules(work.value))
const hasModule = (mod: WorkModule) => currentModules.value.includes(mod)

const onWorkTypeChange = (nextType: WorkType) => {
  form.enabledModules = [...DEFAULT_WORK_MODULES[nextType]]
}

const titleMissing = computed(() => submitted.value && !form.title.trim())
const dirty = computed(() => JSON.stringify(form) !== snapshot.value)

const progressPercent = computed(() => {
  const target = work.value?.targetWordCount
  if (!target || target <= 0) return null
  return Math.min(100, Math.round(((work.value?.wordCount ?? 0) / target) * 100))
})

const statusTagType = computed<'primary' | 'success' | 'info' | 'warning'>(() => {
  switch (work.value?.status) {
    case 'serializing':
      return 'primary'
    case 'finished':
      return 'success'
    case 'paused':
      return 'warning'
    default:
      return 'info'
  }
})

const joinList = (values?: string[] | null) => (values ?? []).join('，')
const splitList = (value: string) =>
  value
    .split(/[,，、]/)
    .map((item) => item.trim())
    .filter(Boolean)

const fillForm = (detail: WorkDetail) => {
  form.title = detail.title
  form.workType = resolveWorkType(detail)
  form.enabledModules = [...resolveWorkModules(detail)]
  form.status = detail.status
  form.summary = detail.summary ?? ''
  form.logline = detail.logline ?? ''
  form.intro = detail.intro ?? ''
  form.audience = detail.audience ?? ''
  form.genre = detail.genre ?? ''
  form.tags = joinList(detail.tags)
  form.protagonists = joinList(detail.protagonists)
  form.targetWordCount = detail.targetWordCount ?? null
  snapshot.value = JSON.stringify(form)
}

const load = async () => {
  loading.value = true
  loadError.value = ''
  activeTab.value = 'toc'
  try {
    const detail = await fetchWorkDetail(workId.value)
    work.value = detail
    fillForm(detail)
  } catch (error) {
    work.value = null
    loadError.value = error instanceof Error ? error.message : '加载失败'
  } finally {
    loading.value = false
  }
}

watch(workId, load, { immediate: true })

const buildRequest = (): WorkUpdateRequest => ({
  title: form.title.trim(),
  workType: form.workType,
  enabledModules: form.enabledModules.length ? [...form.enabledModules] : undefined,
  status: form.status,
  summary: form.summary.trim() || undefined,
  logline: form.logline.trim() || undefined,
  intro: form.intro.trim() || undefined,
  audience: form.audience || undefined,
  genre: form.genre.trim() || undefined,
  tags: splitList(form.tags).slice(0, 10),
  protagonists: splitList(form.protagonists).slice(0, 5),
  targetWordCount: form.targetWordCount && form.targetWordCount > 0 ? form.targetWordCount : undefined,
})

const save = async () => {
  submitted.value = true
  saveError.value = ''
  if (!form.title.trim() || saving.value || !dirty.value) return

  saving.value = true
  try {
    const updated = await updateWork(workId.value, buildRequest())
    work.value = updated
    fillForm(updated)
    window.dispatchEvent(new CustomEvent('scribe:work-updated', { detail: updated }))
    submitted.value = false
    savedHint.value = true
    clearTimeout(savedTimer)
    savedTimer = setTimeout(() => {
      savedHint.value = false
    }, 2200)
    ElMessage.success('作品信息已保存')
  } catch (error) {
    saveError.value = error instanceof Error ? error.message : '保存失败，请稍后重试'
  } finally {
    saving.value = false
  }
}

const resetForm = () => {
  if (!work.value) return
  fillForm(work.value)
  submitted.value = false
  saveError.value = ''
}

const remove = async () => {
  if (deleting.value) return
  deleting.value = true
  deleteError.value = ''
  try {
    await deleteWork(workId.value)
    ElMessage.success('作品已移入回收站')
    await router.replace('/works')
  } catch (error) {
    deleteError.value = error instanceof Error ? error.message : '删除失败，请稍后重试'
  } finally {
    deleting.value = false
  }
}

/** 章节增删只刷新头部统计，不重载整页，避免冲掉正在编辑的作品表单 */
const onChapterStats = (stats: { chapterCount: number; wordCount: number }) => {
  if (work.value) {
    work.value = { ...work.value, ...stats }
  }
}

onBeforeUnmount(() => clearTimeout(savedTimer))
</script>

<template>
  <div class="page book-page">
    <StateBlock v-if="loading" state="loading" />
    <StateBlock
      v-else-if="!work"
      state="error"
      :title="loadError || '加载失败'"
      description="作品可能已被删除，或不属于当前账号。"
      action-label="回到作品列表"
      @action="router.push('/works')"
    />

    <template v-else>
      <header class="book-head">
        <div class="book-head__main">
          <div class="book-head__title-row">
            <h1 class="page-title">{{ work.title }}</h1>
            <ElTag type="warning" size="small" effect="plain">
              {{ WORK_TYPE_SHORT_LABEL[currentWorkType] }}
            </ElTag>
            <ElTag :type="statusTagType" size="small" effect="plain">
              {{ WORK_STATUS_LABEL[work.status] }}
            </ElTag>
            <ElTag v-if="work.genre" type="info" size="small" effect="plain">
              {{ work.genre }}
            </ElTag>
          </div>

          <p v-if="work.summary" class="book-head__summary">{{ work.summary }}</p>

          <div class="book-head__stats">
            <span><Icon icon="lucide:file-text" />{{ formatCount(work.wordCount) }} 字</span>
            <span><Icon icon="lucide:list" />{{ work.chapterCount }} 章</span>
            <span v-if="work.updateTime"><Icon icon="lucide:clock" />{{ formatRelative(work.updateTime) }}更新</span>
            <div v-if="progressPercent !== null" class="book-head__progress">
              <ElProgress :percentage="progressPercent" :stroke-width="6" :show-text="false" style="width: 5.5rem" />
              <small>{{ progressPercent }}%（目标 {{ formatCount(work.targetWordCount) }}）</small>
            </div>
          </div>
        </div>

        <div class="book-head__actions">
          <ElButton v-if="hasModule('editor')" type="primary" @click="router.push(`/editor/${workId}`)">
            <Icon icon="lucide:pen-line" class="btn-icon" />
            {{ currentWorkType === 'short_drama' || currentWorkType === 'script' ? '进入剧本台' : '继续写作' }}
          </ElButton>
          <ElButton v-if="hasModule('casting')" @click="router.push({ path: '/casting', query: { workId } })">
            <Icon icon="lucide:clapperboard" class="btn-icon" />
            视觉定妆
          </ElButton>
          <ElButton v-if="hasModule('storyboard')" @click="router.push({ path: '/storyboard', query: { workId } })">
            <Icon icon="lucide:film" class="btn-icon" />
            分镜台
          </ElButton>
          <ElButton @click="router.push({ path: '/characters', query: { workId } })">
            <Icon icon="lucide:users" class="btn-icon" />
            人物
          </ElButton>
          <ElButton v-if="hasModule('lore')" @click="router.push({ path: '/lore', query: { workId } })">
            <Icon icon="lucide:book-marked" class="btn-icon" />
            设定库
          </ElButton>
          <ElButton v-if="hasModule('timeline')" @click="router.push({ path: '/timeline', query: { workId } })">
            <Icon icon="lucide:clock-3" class="btn-icon" />
            时间线
          </ElButton>
        </div>
      </header>

      <ElTabs v-model="activeTab" class="book-tabs">
        <ElTabPane label="章节目录" name="toc">
          <div class="toc-wrap">
            <ChapterToc :work-id="workId" @stats="onChapterStats" />
          </div>
        </ElTabPane>

        <ElTabPane label="作品设置" name="settings">
          <div class="settings-wrap">
            <section class="panel surface" aria-labelledby="info-title">
              <h2 id="info-title" class="panel__title">基本信息</h2>

              <ElForm label-position="top" class="settings-form" @submit.prevent="save">
                <ElFormItem label="作品标题" required :error="titleMissing ? '请填写标题' : ''">
                  <ElInput v-model="form.title" maxlength="100" placeholder="输入书名" />
                </ElFormItem>

                <div class="grid-2">
                  <ElFormItem label="作品形态">
                    <ElSelect v-model="form.workType" style="width: 100%" @change="onWorkTypeChange">
                      <ElOption v-for="[value, label] in workTypeOptions" :key="value" :label="label" :value="value" />
                    </ElSelect>
                  </ElFormItem>
                  <ElFormItem label="连载状态">
                    <ElSelect v-model="form.status" style="width: 100%">
                      <ElOption v-for="[value, label] in statusOptions" :key="value" :label="label" :value="value" />
                    </ElSelect>
                  </ElFormItem>
                </div>

                <ElFormItem label="启用的工作台能力模块">
                  <ElCheckboxGroup v-model="form.enabledModules">
                    <ElCheckbox v-for="[value, label] in moduleOptions" :key="value" :value="value">
                      {{ label }}
                    </ElCheckbox>
                  </ElCheckboxGroup>
                </ElFormItem>

                <div class="grid-2">
                  <ElFormItem label="目标读者">
                    <ElSelect v-model="form.audience" placeholder="暂不设定" clearable style="width: 100%">
                      <ElOption v-for="[value, label] in audienceOptions" :key="value" :label="label" :value="value" />
                    </ElSelect>
                  </ElFormItem>
                  <ElFormItem label="题材">
                    <ElInput v-model="form.genre" maxlength="32" placeholder="如：古代悬疑 / 东方玄幻" />
                  </ElFormItem>
                </div>

                <ElFormItem label="目标字数">
                  <ElInputNumber
                    v-model="form.targetWordCount"
                    :min="0"
                    :step="10000"
                    controls-position="right"
                    placeholder="留空表示暂不设定"
                    style="width: 100%"
                  />
                </ElFormItem>

                <ElFormItem label="一句话简介">
                  <ElInput v-model="form.summary" maxlength="200" placeholder="展示在作品列表与顶部" />
                </ElFormItem>

                <ElFormItem label="核心立意">
                  <ElInput
                    v-model="form.logline"
                    type="textarea"
                    :rows="2"
                    maxlength="300"
                    placeholder="用一句话说清这本书的核心冲突与主题"
                  />
                </ElFormItem>

                <ElFormItem label="作品简介">
                  <ElInput
                    v-model="form.intro"
                    type="textarea"
                    :rows="4"
                    maxlength="5000"
                    placeholder="发布到平台时的默认简介，纯文本"
                  />
                </ElFormItem>

                <div class="grid-2">
                  <ElFormItem label="标签（逗号分隔，最多 10 个）">
                    <ElInput v-model="form.tags" placeholder="悬疑，慢热" />
                  </ElFormItem>
                  <ElFormItem label="主角（逗号分隔，最多 5 个）">
                    <ElInput v-model="form.protagonists" placeholder="沈砚" />
                  </ElFormItem>
                </div>

                <p v-if="saveError" class="form__error" role="alert">{{ saveError }}</p>

                <footer class="form__actions">
                  <span v-if="savedHint" class="saved" role="status">
                    <Icon icon="lucide:check" />
                    已保存
                  </span>
                  <ElButton :disabled="!dirty || saving" @click="resetForm">撤销修改</ElButton>
                  <ElButton type="primary" native-type="submit" :disabled="!dirty" :loading="saving">
                    保存设置
                  </ElButton>
                </footer>
              </ElForm>
            </section>

            <section class="panel surface danger" aria-labelledby="danger-title">
              <div>
                <h2 id="danger-title" class="danger__title">删除作品</h2>
                <p class="danger__desc">作品会移入回收站，不会立即清除。</p>
                <p v-if="deleteError" class="form__error" role="alert">{{ deleteError }}</p>
              </div>
              <ElPopconfirm
                :title="`确定删除《${work.title}》吗？`"
                confirm-button-text="确认删除"
                cancel-button-text="取消"
                confirm-button-type="danger"
                @confirm="remove"
              >
                <template #reference>
                  <ElButton type="danger" plain :loading="deleting">
                    <Icon icon="lucide:trash-2" class="btn-icon" />
                    删除这部作品
                  </ElButton>
                </template>
              </ElPopconfirm>
            </section>
          </div>
        </ElTabPane>
      </ElTabs>
    </template>
  </div>
</template>

<style scoped lang="scss">
.book-page {
  max-width: 66rem;
}

.book-head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem 1.25rem;
  margin-bottom: 1.25rem;
}

.book-head__main {
  flex: 1 1 26rem;
  min-width: min(100%, 26rem);
}

.book-head__title-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.55rem;
}

.book-head__summary {
  margin-top: 0.5rem;
  max-width: 42rem;
  font-size: 0.92rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

.book-head__stats {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem 1.1rem;
  margin-top: 0.75rem;
  font-size: 0.84rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.book-head__stats > span {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
}

.book-head__stats svg {
  width: 0.9rem;
  height: 0.9rem;
}

.book-head__progress {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
}

.book-head__progress small {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.book-head__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
}

.btn-icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.35rem;
}

.toc-wrap {
  padding-top: 0.35rem;
}

.settings-wrap {
  display: flex;
  flex-direction: column;
  gap: 1.25rem;
  max-width: 48rem;
  padding-top: 0.35rem;
}

.panel__title {
  padding: 1.15rem 1.35rem 0;
  font-size: 1rem;
  font-weight: 700;
}

.settings-form {
  padding: 1.15rem 1.35rem 1.35rem;
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 1.15rem;
}

.form__actions {
  align-items: center;
  padding-top: 0.5rem;
}

.saved {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  margin-right: auto;
  font-size: 0.86rem;
  color: var(--color-accent-text);
}

.saved svg {
  width: 0.95rem;
  height: 0.95rem;
}

.danger {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding: 1.15rem 1.35rem;
}

.danger__title {
  font-size: 0.96rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.danger__desc {
  margin-top: 0.25rem;
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}

@media (max-width: 600px) {
  .grid-2 {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
