<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElDialog,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElProgress,
  ElSegmented,
  ElSelect,
  ElTag,
  vLoading,
} from 'element-plus'
import {
  createStudio3dRenderJob,
  deleteStudio3dRenderJob,
  fetchStudio3dProjects,
  fetchStudio3dRenderJobs,
  updateStudio3dRenderJobStatus,
} from '../../../api/studio3d'
import { getDesktopBridge } from '../../../utils/desktopBridge'
import {
  PIPELINE_MODE_META,
  RENDER_ENGINE_LABEL,
  RENDER_STATUS_META,
  RESOLUTION_PRESETS,
  type Studio3dPipelineMode,
  type Studio3dRenderEngine,
  type Studio3dRenderJob,
  type Studio3dRenderStatus,
  type Studio3dSceneProject,
} from '../../../types/studio3d'

const router = useRouter()
const hasDesktopBridge = computed(() => Boolean(getDesktopBridge()))

const loading = ref(false)
const jobs = ref<Studio3dRenderJob[]>([])
const projects = ref<Studio3dSceneProject[]>([])

const filterMode = ref<'all' | Studio3dPipelineMode>('all')
const filterStatus = ref<'all' | Studio3dRenderStatus>('all')
const filterProjectId = ref('')

const createVisible = ref(false)
const creating = ref(false)

const renderForm = reactive({
  projectId: '',
  shotId: '',
  pipelineMode: 'depth_ai_restyle' as Studio3dPipelineMode,
  renderEngine: 'workbench_depth' as Studio3dRenderEngine,
  resolution: '720×1280',
  fps: 16,
  samples: 32,
})

const modeSegmentOptions = [
  { label: '全部任务', value: 'all' },
  { label: 'Blender 3D 直出', value: 'blender_direct' },
  { label: 'Depth 预演 + AI 重绘', value: 'depth_ai_restyle' },
]

const selectedProject = computed(
  () => projects.value.find((p) => p.id === renderForm.projectId) ?? null,
)

const resolutionOptions = computed(() => {
  const ratio = selectedProject.value?.aspectRatio ?? '9:16'
  return RESOLUTION_PRESETS[ratio]
})

const filteredJobs = computed(() =>
  jobs.value.filter((job) => {
    if (filterMode.value !== 'all' && job.pipelineMode !== filterMode.value) return false
    if (filterStatus.value !== 'all' && job.status !== filterStatus.value) return false
    if (filterProjectId.value && job.projectId !== filterProjectId.value) return false
    return true
  }),
)

const runningCount = computed(() => jobs.value.filter((j) => j.status === 'running').length)
const doneCount = computed(() => jobs.value.filter((j) => j.status === 'succeeded').length)

const loadAll = async () => {
  loading.value = true
  try {
    const [jobList, projList] = await Promise.all([
      fetchStudio3dRenderJobs(),
      fetchStudio3dProjects(),
    ])
    jobs.value = jobList
    projects.value = projList
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '加载 3D 渲染队列失败')
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadAll()
})

const openCreateDialog = () => {
  const firstProj = projects.value[0]
  renderForm.projectId = firstProj?.id ?? ''
  syncFormFromProject(firstProj ?? null)
  createVisible.value = true
}

const syncFormFromProject = (proj: Studio3dSceneProject | null) => {
  if (!proj) return
  renderForm.shotId = proj.shots[0]?.id ?? ''
  renderForm.pipelineMode = proj.pipelineMode
  renderForm.renderEngine = proj.renderEngine
  renderForm.resolution = RESOLUTION_PRESETS[proj.aspectRatio][0] ?? '720×1280'
  renderForm.fps = proj.fps
  renderForm.samples = proj.renderEngine === 'cycles' ? 128 : proj.renderEngine === 'eevee_next' ? 64 : 16
}

const handleProjectChange = (projectId: string) => {
  const proj = projects.value.find((p) => p.id === projectId) ?? null
  syncFormFromProject(proj)
}

const handleCreateRender = async () => {
  const proj = selectedProject.value
  if (!proj) {
    ElMessage.warning('请先选择一个 3D 场景工程')
    return
  }
  creating.value = true
  try {
    const shot = proj.shots.find((s) => s.id === renderForm.shotId)
    await createStudio3dRenderJob({
      projectId: proj.id,
      projectName: proj.name,
      shotId: shot?.id,
      shotLabel: shot ? `${shot.shotNo} · ${shot.title}` : '整工程渲染序列',
      workId: proj.workId,
      workTitle: proj.workTitle,
      pipelineMode: renderForm.pipelineMode,
      renderEngine: renderForm.renderEngine,
      resolution: renderForm.resolution,
      fps: renderForm.fps,
      samples: renderForm.samples,
    })
    createVisible.value = false
    ElMessage.success('渲染任务已加入队列')
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '提交渲染任务失败')
  } finally {
    creating.value = false
  }
}

const handleAdvanceStatus = async (job: Studio3dRenderJob, status: Studio3dRenderStatus, progress: number) => {
  await updateStudio3dRenderJobStatus(job.id, status, progress)
  ElMessage.success(`任务状态已更新为「${RENDER_STATUS_META[status].label}」`)
  await loadAll()
}

const handleDeleteJob = async (id: string) => {
  await deleteStudio3dRenderJob(id)
  ElMessage.success('已删除渲染任务')
  await loadAll()
}

const formatTime = (iso: string) => {
  try {
    return new Date(iso).toLocaleString('zh-CN', { hour12: false })
  } catch {
    return iso
  }
}
</script>

<template>
  <div class="renders-page">
    <header class="renders-header">
      <div>
        <div class="renders-header__title-row">
          <h1 class="renders-header__title">3D 渲染出片</h1>
          <ElTag size="small" type="primary" effect="plain">3D 制片工坊</ElTag>
        </div>
        <p class="renders-header__sub">
          统一调度 Blender 本地无头渲染与 3D 深度图导出任务：产出成片视频或 Depth 引导包后可直接归档至 MinIO 与作品剧集。
        </p>
      </div>

      <div class="renders-header__right">
        <div class="renders-stats">
          <div class="renders-stats__item">
            <span class="renders-stats__val">{{ jobs.length }}</span>
            <span class="renders-stats__lbl">总任务</span>
          </div>
          <div class="renders-stats__item">
            <span class="renders-stats__val">{{ runningCount }}</span>
            <span class="renders-stats__lbl">渲染中</span>
          </div>
          <div class="renders-stats__item">
            <span class="renders-stats__val">{{ doneCount }}</span>
            <span class="renders-stats__lbl">已完成</span>
          </div>
        </div>
        <ElButton plain @click="router.push('/studio3d/scenes')">
          <Icon icon="lucide:boxes" class="btn-icon" />
          <span>场景工程</span>
        </ElButton>
        <ElButton type="primary" @click="openCreateDialog">
          <Icon icon="lucide:play" class="btn-icon" />
          <span>新建渲染任务</span>
        </ElButton>
      </div>
    </header>

    <ElAlert
      :type="hasDesktopBridge ? 'success' : 'info'"
      :closable="false"
      show-icon
    >
      <template #title>
        <span v-if="hasDesktopBridge">
          已连接 Nebula Studio 桌面端桥接：支持直接调用本机 Blender CLI 执行无头渲染与自动上传 MinIO。
        </span>
        <span v-else>
          当前为浏览器预览模式：可编排与模拟管理渲染队列；连接 Nebula Studio 桌面端后即可一键驱动本机 Blender 渲染出片。
        </span>
      </template>
    </ElAlert>

    <section class="renders-toolbar">
      <ElSegmented v-model="filterMode" :options="modeSegmentOptions" />

      <div class="renders-toolbar__filters">
        <ElSelect v-model="filterStatus" style="width: 140px">
          <ElOption label="全部状态" value="all" />
          <ElOption
            v-for="(meta, key) in RENDER_STATUS_META"
            :key="key"
            :label="meta.label"
            :value="key"
          />
        </ElSelect>

        <ElSelect
          v-model="filterProjectId"
          clearable
          filterable
          placeholder="按 3D 工程筛选"
          style="width: 220px"
        >
          <ElOption
            v-for="p in projects"
            :key="p.id"
            :label="p.name"
            :value="p.id"
          />
        </ElSelect>
      </div>
    </section>

    <section v-loading="loading" class="renders-list">
      <article v-for="job in filteredJobs" :key="job.id" class="job-card">
        <div class="job-card__head">
          <div class="job-card__title-wrap">
            <ElTag size="small" :type="PIPELINE_MODE_META[job.pipelineMode].tagType" effect="dark">
              {{ PIPELINE_MODE_META[job.pipelineMode].shortLabel }}
            </ElTag>
            <ElTag size="small" :type="RENDER_STATUS_META[job.status].tagType">
              {{ RENDER_STATUS_META[job.status].label }}
            </ElTag>
            <h3 class="job-card__title">{{ job.projectName }} · {{ job.shotLabel }}</h3>
          </div>
          <span class="job-card__time">{{ formatTime(job.createdAt) }}</span>
        </div>

        <div class="job-card__specs">
          <span>引擎：{{ RENDER_ENGINE_LABEL[job.renderEngine] }}</span>
          <span>分辨率：{{ job.resolution }}</span>
          <span>帧率：{{ job.fps }}fps</span>
          <span>采样：{{ job.samples }} spp</span>
          <span v-if="job.workTitle">作品：{{ job.workTitle }}</span>
        </div>

        <ElProgress
          :percentage="job.progress"
          :status="job.status === 'succeeded' ? 'success' : job.status === 'failed' ? 'exception' : undefined"
          :stroke-width="8"
        />

        <div class="job-card__bottom">
          <div class="job-card__outputs">
            <ElTag
              v-for="out in job.outputs"
              :key="out.fileName"
              size="small"
              type="info"
              effect="plain"
            >
              {{ out.label }}：{{ out.fileName }}
            </ElTag>
          </div>

          <div class="job-card__ops">
            <ElButton
              v-if="job.status === 'queued'"
              size="small"
              type="primary"
              plain
              @click="handleAdvanceStatus(job, 'running', 45)"
            >
              开始渲染
            </ElButton>
            <ElButton
              v-if="job.status === 'running'"
              size="small"
              type="success"
              plain
              @click="handleAdvanceStatus(job, 'succeeded', 100)"
            >
              标记完成
            </ElButton>
            <ElButton
              v-if="job.status === 'succeeded' || job.status === 'failed'"
              size="small"
              plain
              @click="handleAdvanceStatus(job, 'queued', 0)"
            >
              重新渲染
            </ElButton>
            <ElPopconfirm
              title="确认删除该渲染任务？"
              confirm-button-text="删除"
              cancel-button-text="取消"
              @confirm="handleDeleteJob(job.id)"
            >
              <template #reference>
                <ElButton size="small" text type="danger">删除</ElButton>
              </template>
            </ElPopconfirm>
          </div>
        </div>
      </article>

      <ElEmpty v-if="!loading && filteredJobs.length === 0" description="暂无符合条件的 3D 渲染任务">
        <ElButton type="primary" @click="openCreateDialog">新建渲染任务</ElButton>
      </ElEmpty>
    </section>

    <ElDialog v-model="createVisible" title="新建 3D 渲染任务" width="560px" destroy-on-close>
      <ElForm label-position="top">
        <ElFormItem label="选择 3D 场景工程" required>
          <ElSelect
            v-model="renderForm.projectId"
            filterable
            placeholder="请选择工程"
            style="width: 100%"
            @change="handleProjectChange"
          >
            <ElOption
              v-for="p in projects"
              :key="p.id"
              :label="p.name"
              :value="p.id"
            />
          </ElSelect>
        </ElFormItem>

        <ElFormItem label="目标镜头（留空表示整工程）">
          <ElSelect v-model="renderForm.shotId" clearable placeholder="整工程渲染序列" style="width: 100%">
            <ElOption
              v-for="s in selectedProject?.shots ?? []"
              :key="s.id"
              :label="`${s.shotNo} · ${s.title}（帧 ${s.startFrame}-${s.endFrame}）`"
              :value="s.id"
            />
          </ElSelect>
        </ElFormItem>

        <div class="form-grid">
          <ElFormItem label="出片路线">
            <ElSelect v-model="renderForm.pipelineMode" style="width: 100%">
              <ElOption label="3D 灰模预演 + AI 重绘" value="depth_ai_restyle" />
              <ElOption label="Blender 3D 直出成片" value="blender_direct" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="渲染引擎">
            <ElSelect v-model="renderForm.renderEngine" style="width: 100%">
              <ElOption
                v-for="(label, key) in RENDER_ENGINE_LABEL"
                :key="key"
                :label="label"
                :value="key"
              />
            </ElSelect>
          </ElFormItem>
        </div>

        <div class="form-grid-3">
          <ElFormItem label="输出分辨率">
            <ElSelect v-model="renderForm.resolution" style="width: 100%">
              <ElOption
                v-for="res in resolutionOptions"
                :key="res"
                :label="res"
                :value="res"
              />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="帧率 (FPS)">
            <ElInputNumber v-model="renderForm.fps" :min="8" :max="60" style="width: 100%" />
          </ElFormItem>
          <ElFormItem label="采样数 (Samples)">
            <ElInputNumber v-model="renderForm.samples" :min="8" :max="1024" :step="16" style="width: 100%" />
          </ElFormItem>
        </div>
      </ElForm>

      <template #footer>
        <ElButton @click="createVisible = false">取消</ElButton>
        <ElButton type="primary" :loading="creating" @click="handleCreateRender">
          提交至队列
        </ElButton>
      </template>
    </ElDialog>
  </div>
</template>

<style scoped lang="scss">
.renders-page {
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: var(--space-page-y) var(--space-page-x);
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.renders-header {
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
  }

  &__right {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 10px;
  }
}

.renders-stats {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 8px 14px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);

  &__item {
    display: flex;
    flex-direction: column;
    align-items: center;
    min-width: 50px;
  }

  &__val {
    font-size: 16px;
    font-weight: 700;
    color: var(--color-text-primary);
  }

  &__lbl {
    font-size: 11px;
    color: var(--color-text-secondary);
  }
}

.renders-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 12px 16px;
  border-radius: var(--radius-xl);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);

  &__filters {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 10px;
  }
}

.renders-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-height: 220px;
}

.job-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
  border-radius: var(--radius-xl);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);

  &__head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 8px;
  }

  &__title-wrap {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
  }

  &__title {
    margin: 0;
    font-size: 15px;
    font-weight: 600;
    color: var(--color-text-primary);
  }

  &__time {
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__specs {
    display: flex;
    flex-wrap: wrap;
    gap: 14px;
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__bottom {
    display: flex;
    align-items: center;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 10px;
    padding-top: 8px;
    border-top: 1px solid var(--color-border);
  }

  &__outputs {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }

  &__ops {
    display: flex;
    align-items: center;
    gap: 6px;
  }
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.form-grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.btn-icon {
  margin-right: 4px;
}
</style>
