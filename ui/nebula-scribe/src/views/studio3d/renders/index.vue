<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElCheckbox,
  ElCheckboxGroup,
  ElDialog,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElProgress,
  ElSegmented,
  ElSelect,
  ElSwitch,
  ElTag,
  vLoading,
} from 'element-plus'
import {
  buildBlenderCliCommand,
  createStudio3dRenderJob,
  deleteStudio3dRenderJob,
  fetchStudio3dProjects,
  fetchStudio3dRenderJobs,
  pushStudio3dOutputsToStoryboard,
  updateStudio3dRenderJobStatus,
  uploadStudio3dRenderOutput,
} from '../../../api/studio3d'
import { fetchStoryboardEpisodes } from '../../../api/storyboard'
import { fetchWorks } from '../../../api/work'
import { getDesktopBridge } from '../../../utils/desktopBridge'
import {
  OUTPUT_KIND_META,
  PIPELINE_MODE_META,
  RENDER_ENGINE_LABEL,
  RENDER_STATUS_META,
  RESOLUTION_PRESETS,
  type Studio3dOutputKind,
  type Studio3dPipelineMode,
  type Studio3dRenderEngine,
  type Studio3dRenderJob,
  type Studio3dRenderOutput,
  type Studio3dRenderStatus,
  type Studio3dSceneProject,
} from '../../../types/studio3d'
import type { StoryboardEpisode } from '../../../types/storyboard'
import type { WorkListItem } from '../../../types/work'

const route = useRoute()
const router = useRouter()
const hasDesktopBridge = computed(() => Boolean(getDesktopBridge()))

const loading = ref(false)
const jobs = ref<Studio3dRenderJob[]>([])
const projects = ref<Studio3dSceneProject[]>([])
const works = ref<WorkListItem[]>([])

const filterMode = ref<'all' | Studio3dPipelineMode>('all')
const filterStatus = ref<'all' | Studio3dRenderStatus>('all')
const filterProjectId = ref(String(route.query.projectId || ''))

// 新建渲染任务弹窗
const createVisible = ref(false)
const creating = ref(false)

// 单个产物槽位上传状态
const fileInputRef = ref<HTMLInputElement | null>(null)
const pendingUploadTarget = ref<{ jobId: string; kind: Studio3dOutputKind } | null>(null)
const uploadingSlotKey = ref<string | null>(null)

// 产物在线预览弹窗
const previewVisible = ref(false)
const previewItem = ref<{
  title: string
  kind: Studio3dOutputKind
  url: string
  fileName: string
} | null>(null)

// Blender CLI 自动回传命令弹窗
const cliDialogVisible = ref(false)
const cliDialogJob = ref<Studio3dRenderJob | null>(null)

// 一键回写分镜抽卡池弹窗
const pushDialogVisible = ref(false)
const pushDialogJob = ref<Studio3dRenderJob | null>(null)
const pushEpisodes = ref<StoryboardEpisode[]>([])
const loadingPushEpisodes = ref(false)
const pushing = ref(false)

const pushForm = reactive({
  workId: '',
  episodeId: '',
  shotId: '',
  outputKinds: [] as Studio3dOutputKind[],
  select: true,
  note: '',
})

const renderForm = reactive({
  projectId: '',
  shotId: '',
  pipelineMode: 'depth_ai_restyle' as Studio3dPipelineMode,
  renderEngine: 'workbench_depth' as Studio3dRenderEngine,
  resolution: '720x1280',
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

const pushUploadedOutputs = computed(() =>
  (pushDialogJob.value?.outputs ?? []).filter((o) => Boolean(o.url)),
)

const pushEpisodeShots = computed(() => {
  const ep = pushEpisodes.value.find((e) => String(e.id) === pushForm.episodeId)
  return ep?.shots ?? []
})

const cliAutoCommand = computed(() => {
  const job = cliDialogJob.value
  if (!job) return ''
  return buildBlenderCliCommand({
    blendFileName: job.blendFileName || `${job.projectId}.blend`,
    pipelineMode: job.pipelineMode,
    renderEngine: job.renderEngine,
    resolution: job.resolution,
    fps: job.fps,
    samples: job.samples,
    startFrame: job.startFrame,
    endFrame: job.endFrame,
    shotNo: job.shotNo || 'S01',
    jobId: job.id,
    withAutoUpload: true,
  })
})

const loadAll = async () => {
  loading.value = true
  try {
    const [jobList, projList, workRes] = await Promise.all([
      fetchStudio3dRenderJobs(),
      fetchStudio3dProjects(),
      fetchWorks({ pageNum: 1, pageSize: 100 }).catch(() => ({ records: [] as WorkListItem[] })),
    ])
    jobs.value = jobList
    projects.value = projList
    works.value = workRes.records ?? []
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '加载 3D 渲染队列失败')
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadAll()
})

const loadEpisodesForPush = async (workId: string, preferredEpId?: string, preferredShotId?: string) => {
  pushEpisodes.value = []
  if (!workId) return
  loadingPushEpisodes.value = true
  try {
    const eps = await fetchStoryboardEpisodes(workId)
    pushEpisodes.value = eps
    if (preferredEpId && eps.some((e) => String(e.id) === preferredEpId)) {
      pushForm.episodeId = preferredEpId
      const targetEp = eps.find((e) => String(e.id) === preferredEpId)
      if (preferredShotId && targetEp?.shots.some((s) => String(s.id) === preferredShotId)) {
        pushForm.shotId = preferredShotId
      } else {
        pushForm.shotId = targetEp?.shots[0]?.id ? String(targetEp.shots[0].id) : ''
      }
    } else if (eps.length > 0) {
      pushForm.episodeId = String(eps[0]!.id)
      pushForm.shotId = eps[0]!.shots[0]?.id ? String(eps[0]!.shots[0].id) : ''
    } else {
      pushForm.episodeId = ''
      pushForm.shotId = ''
    }
  } catch {
    pushEpisodes.value = []
  } finally {
    loadingPushEpisodes.value = false
  }
}

watch(
  () => pushForm.workId,
  (nextWorkId, prevWorkId) => {
    if (!pushDialogVisible.value || nextWorkId === prevWorkId) return
    pushForm.episodeId = ''
    pushForm.shotId = ''
    void loadEpisodesForPush(nextWorkId)
  },
)

watch(
  () => pushForm.episodeId,
  (nextEpId, prevEpId) => {
    if (!pushDialogVisible.value || nextEpId === prevEpId) return
    const ep = pushEpisodes.value.find((e) => String(e.id) === nextEpId)
    if (ep && !ep.shots.some((s) => String(s.id) === pushForm.shotId)) {
      pushForm.shotId = ep.shots[0]?.id ? String(ep.shots[0].id) : ''
    }
  },
)

const openCreateDialog = () => {
  const firstProj =
    projects.value.find((p) => p.id === filterProjectId.value) ?? projects.value[0] ?? null
  renderForm.projectId = firstProj?.id ?? ''
  syncFormFromProject(firstProj)
  createVisible.value = true
}

const syncFormFromProject = (proj: Studio3dSceneProject | null) => {
  if (!proj) return
  renderForm.shotId = proj.shots[0]?.id ?? ''
  renderForm.pipelineMode = proj.pipelineMode
  renderForm.renderEngine = proj.renderEngine
  renderForm.resolution = RESOLUTION_PRESETS[proj.aspectRatio][0] ?? '720x1280'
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
      workId: proj.workId ?? undefined,
      workTitle: proj.workTitle ?? undefined,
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

const triggerSlotUpload = (job: Studio3dRenderJob, kind: Studio3dOutputKind) => {
  pendingUploadTarget.value = { jobId: job.id, kind }
  if (fileInputRef.value) {
    fileInputRef.value.accept = OUTPUT_KIND_META[kind].accept
    fileInputRef.value.click()
  }
}

const handleOutputFileSelected = async (event: Event) => {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  const target = pendingUploadTarget.value
  pendingUploadTarget.value = null
  if (!file || !target) return

  const key = `${target.jobId}:${target.kind}`
  uploadingSlotKey.value = key
  try {
    await uploadStudio3dRenderOutput(target.jobId, target.kind, file, target.kind === 'final_video')
    ElMessage.success(`已归档 ${OUTPUT_KIND_META[target.kind].label} 到 MinIO`)
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '上传产物失败')
  } finally {
    uploadingSlotKey.value = null
  }
}

const openOutputPreview = (job: Studio3dRenderJob, out: Studio3dRenderOutput) => {
  if (!out.url) return
  previewItem.value = {
    title: `${job.projectName} · ${out.label}`,
    kind: out.kind,
    url: out.url,
    fileName: out.fileName,
  }
  previewVisible.value = true
}

const openCliDialog = (job: Studio3dRenderJob) => {
  cliDialogJob.value = job
  cliDialogVisible.value = true
}

const copyAutoCli = async () => {
  if (!cliAutoCommand.value) return
  try {
    await navigator.clipboard.writeText(cliAutoCommand.value)
    ElMessage.success('已复制 Blender 自动渲染并回传命令')
  } catch {
    ElMessage.info('请手动复制命令行文本')
  }
}

const openPushDialog = (job: Studio3dRenderJob) => {
  const uploaded = job.outputs.filter((o) => Boolean(o.url))
  if (uploaded.length === 0) {
    ElMessage.warning('请先上传至少一个渲染产物（MP4 或首帧深度图），再投递到分镜')
    return
  }
  pushDialogJob.value = job
  const initialWorkId = job.workId
    ? String(job.workId)
    : works.value[0]?.id
      ? String(works.value[0].id)
      : ''
  pushForm.workId = initialWorkId
  pushForm.episodeId = ''
  pushForm.shotId = ''
  pushForm.outputKinds = uploaded.map((o) => o.kind)
  pushForm.select = true
  pushForm.note = ''
  pushDialogVisible.value = true

  const prefEp = job.pushedEpisodeId || job.linkedEpisodeId || undefined
  const prefShot = job.pushedShotId || job.linkedShotId || undefined
  void loadEpisodesForPush(initialWorkId, prefEp ?? undefined, prefShot ?? undefined)
}

const handleConfirmPush = async () => {
  if (!pushDialogJob.value) return
  if (!pushForm.workId || !pushForm.episodeId || !pushForm.shotId) {
    ElMessage.warning('请选择目标作品、分镜集与具体镜头')
    return
  }
  if (pushForm.outputKinds.length === 0) {
    ElMessage.warning('请至少勾选一个要投递的产物槽位')
    return
  }
  pushing.value = true
  try {
    const receipt = await pushStudio3dOutputsToStoryboard(pushDialogJob.value.id, {
      workId: pushForm.workId,
      episodeId: pushForm.episodeId,
      shotId: pushForm.shotId,
      outputKinds: pushForm.outputKinds,
      select: pushForm.select,
      note: pushForm.note,
    })
    ElMessage.success(`已成功将 ${receipt.pushedCount} 个 3D 产物投递到目标分镜抽卡池`)
    pushDialogVisible.value = false
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '投递到分镜失败')
  } finally {
    pushing.value = false
  }
}

const handleAdvanceStatus = async (job: Studio3dRenderJob, status: Studio3dRenderStatus, progress: number) => {
  try {
    await updateStudio3dRenderJobStatus(job.id, status, progress)
    ElMessage.success(`任务状态已更新为「${RENDER_STATUS_META[status].label}」`)
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '更新状态失败')
  }
}

const handleDeleteJob = async (id: string) => {
  try {
    await deleteStudio3dRenderJob(id)
    ElMessage.success('已删除渲染任务')
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '删除失败')
  }
}

const uploadedCountOf = (job: Studio3dRenderJob) => job.outputs.filter((o) => Boolean(o.url)).length

const formatTime = (iso?: string | null) => {
  if (!iso) return ''
  try {
    return new Date(iso).toLocaleString('zh-CN', { hour12: false })
  } catch {
    return iso
  }
}

const formatFileSize = (bytes?: number | null) => {
  if (!bytes || bytes <= 0) return ''
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}
</script>

<template>
  <div class="renders-page">
    <input
      ref="fileInputRef"
      type="file"
      class="hidden-file-input"
      @change="handleOutputFileSelected"
    />

    <header class="renders-header">
      <div>
        <div class="renders-header__title-row">
          <h1 class="renders-header__title">3D 渲染出片</h1>
          <ElTag size="small" type="primary" effect="plain">3D 制片工坊</ElTag>
        </div>
        <p class="renders-header__sub">
          管理 Blender 无头渲染与 3D 深度图导出任务：支持手动或通过 <code>export_nebula_previs.py</code> 自动上传 MinIO、在线播片，并一键回写到作品分镜抽卡池。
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
          已连接 Nebula Studio 桌面端：可复制任意任务的 Blender CLI 命令自动回传 MinIO，或直接在本页手动上传与预览成片。
        </span>
        <span v-else>
          双路径皆可立刻出片：点击任意任务卡片上的「Blender 自动回传命令」在本机跑完自动入库 MinIO，或在产物槽位直接上传 MP4 / 深度图并一键投递到分镜台。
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
            <ElTag v-if="job.pushedShotId" size="small" type="success" effect="plain">
              已回写分镜
            </ElTag>
          </div>
          <span class="job-card__time">任务 #{{ job.id }} · {{ formatTime(job.createdAt) }}</span>
        </div>

        <div class="job-card__specs">
          <span>引擎：{{ RENDER_ENGINE_LABEL[job.renderEngine] }}</span>
          <span>分辨率：{{ job.resolution }}</span>
          <span>帧率：{{ job.fps }}fps</span>
          <span>采样：{{ job.samples }} spp</span>
          <span v-if="job.startFrame != null && job.endFrame != null">
            帧区间：{{ job.startFrame }}–{{ job.endFrame }}
          </span>
          <span v-if="job.workTitle">作品：{{ job.workTitle }}</span>
        </div>

        <ElProgress
          :percentage="job.progress"
          :status="job.status === 'succeeded' ? 'success' : job.status === 'failed' ? 'exception' : undefined"
          :stroke-width="7"
        />

        <p v-if="job.errorMessage" class="job-card__error">
          <Icon icon="lucide:alert-circle" />
          <span>{{ job.errorMessage }}</span>
        </p>

        <!-- 产物槽位明细：支持上传、在线播放预览、下载 -->
        <div class="output-slots">
          <div
            v-for="out in job.outputs"
            :key="out.kind"
            class="output-slot"
            :class="{ 'is-ready': Boolean(out.url) }"
          >
            <div class="output-slot__left">
              <Icon
                :icon="out.kind === 'depth_frame0' ? 'lucide:image' : 'lucide:film'"
                class="output-slot__icon"
              />
              <div class="output-slot__meta">
                <div class="output-slot__top">
                  <strong>{{ out.label }}</strong>
                  <ElTag size="small" :type="out.url ? 'success' : 'info'" effect="plain">
                    {{ out.url ? '已归档 MinIO' : '待上传' }}
                  </ElTag>
                  <span v-if="out.fileSize" class="output-slot__size">{{ formatFileSize(out.fileSize) }}</span>
                </div>
                <span class="output-slot__file">{{ out.fileName }}</span>
              </div>
            </div>

            <div class="output-slot__ops">
              <ElButton
                v-if="out.url"
                size="small"
                type="primary"
                plain
                @click="openOutputPreview(job, out)"
              >
                <Icon :icon="out.kind === 'depth_frame0' ? 'lucide:eye' : 'lucide:play'" class="btn-icon" />
                预览
              </ElButton>
              <a
                v-if="out.url"
                :href="out.url"
                target="_blank"
                rel="noopener"
              >
                <ElButton size="small" plain>下载</ElButton>
              </a>
              <ElButton
                size="small"
                :type="out.url ? undefined : 'primary'"
                plain
                :loading="uploadingSlotKey === `${job.id}:${out.kind}`"
                @click="triggerSlotUpload(job, out.kind)"
              >
                <Icon icon="lucide:upload" class="btn-icon" />
                {{ out.url ? '重传' : '上传文件' }}
              </ElButton>
            </div>
          </div>
        </div>

        <div class="job-card__bottom">
          <div class="job-card__summary">
            <span>已归档 {{ uploadedCountOf(job) }} / {{ job.outputs.length }} 个产物</span>
            <span v-if="job.pushedAt"> · 最近回写：{{ formatTime(job.pushedAt) }}</span>
          </div>

          <div class="job-card__ops">
            <ElButton size="small" plain @click="openCliDialog(job)">
              <Icon icon="lucide:terminal" class="btn-icon" />
              Blender 自动回传命令
            </ElButton>
            <ElButton
              size="small"
              type="success"
              :disabled="uploadedCountOf(job) === 0"
              @click="openPushDialog(job)"
            >
              <Icon icon="lucide:send" class="btn-icon" />
              投递到分镜镜头
            </ElButton>
            <ElButton
              v-if="job.workId && job.pushedShotId"
              size="small"
              text
              type="primary"
              @click="router.push({ path: '/storyboard', query: { workId: String(job.workId) } })"
            >
              去分镜台查看
            </ElButton>
            <ElButton
              v-if="job.status === 'queued'"
              size="small"
              text
              @click="handleAdvanceStatus(job, 'running', 35)"
            >
              标为渲染中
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

    <!-- 新建 3D 渲染任务弹窗 -->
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

    <!-- 在线预览弹窗（视频播放 / 深度图高清查看） -->
    <ElDialog
      v-model="previewVisible"
      :title="previewItem?.title || '产物预览'"
      width="760px"
      destroy-on-close
    >
      <div v-if="previewItem" class="preview-stage">
        <video
          v-if="previewItem.kind !== 'depth_frame0'"
          :src="previewItem.url"
          controls
          autoplay
          playsinline
          class="preview-stage__media"
        />
        <img
          v-else
          :src="previewItem.url"
          :alt="previewItem.fileName"
          class="preview-stage__media"
        />
      </div>
      <template #footer>
        <a
          v-if="previewItem"
          :href="previewItem.url"
          target="_blank"
          rel="noopener"
        >
          <ElButton plain>
            <Icon icon="lucide:download" class="btn-icon" />
            下载原文件（{{ previewItem.fileName }}）
          </ElButton>
        </a>
        <ElButton type="primary" @click="previewVisible = false">关闭</ElButton>
      </template>
    </ElDialog>

    <!-- Blender 自动渲染并回传 MinIO 命令弹窗 -->
    <ElDialog
      v-model="cliDialogVisible"
      title="Blender 无头渲染并自动回传 MinIO"
      width="700px"
      destroy-on-close
    >
      <div v-if="cliDialogJob" class="cli-dialog">
        <p class="cli-dialog__tip">
          先在终端设置你的 API Key（在「MCP 接入」页签发），然后执行下方命令。脚本会在渲染过程中自动上报进度条，渲染结束后自动将所有产物上传至 MinIO 并标记完成。
        </p>
        <pre class="cli-box">$env:NEBULA_API_KEY = "sk-你的APIKey"
{{ cliAutoCommand }}</pre>
      </div>
      <template #footer>
        <ElButton @click="cliDialogVisible = false">关闭</ElButton>
        <ElButton type="primary" @click="copyAutoCli">
          <Icon icon="lucide:copy" class="btn-icon" />
          复制自动回传命令
        </ElButton>
      </template>
    </ElDialog>

    <!-- 一键回写到作品分镜抽卡池弹窗 -->
    <ElDialog
      v-model="pushDialogVisible"
      title="投递 3D 渲染产物到分镜镜头"
      width="600px"
      destroy-on-close
    >
      <ElForm label-position="top">
        <ElFormItem label="目标作品" required>
          <ElSelect
            v-model="pushForm.workId"
            filterable
            placeholder="请选择目标作品"
            style="width: 100%"
          >
            <ElOption
              v-for="w in works"
              :key="String(w.id)"
              :label="w.title"
              :value="String(w.id)"
            />
          </ElSelect>
        </ElFormItem>

        <div class="form-grid">
          <ElFormItem label="目标分镜集" required>
            <ElSelect
              v-model="pushForm.episodeId"
              :loading="loadingPushEpisodes"
              placeholder="请选择分镜集"
              style="width: 100%"
            >
              <ElOption
                v-for="ep in pushEpisodes"
                :key="String(ep.id)"
                :label="`第 ${ep.episodeNo} 集 · ${ep.title}`"
                :value="String(ep.id)"
              />
            </ElSelect>
          </ElFormItem>

          <ElFormItem label="目标分镜镜头" required>
            <ElSelect
              v-model="pushForm.shotId"
              :disabled="!pushForm.episodeId"
              placeholder="请选择具体镜头"
              style="width: 100%"
            >
              <ElOption
                v-for="(shot, idx) in pushEpisodeShots"
                :key="String(shot.id)"
                :label="`镜头 #${idx + 1} · ${(shot.visualAction || '未填画面').slice(0, 22)}`"
                :value="String(shot.id)"
              />
            </ElSelect>
          </ElFormItem>
        </div>

        <ElFormItem label="选择要投递的已归档产物" required>
          <ElCheckboxGroup v-model="pushForm.outputKinds" class="push-checks">
            <ElCheckbox
              v-for="out in pushUploadedOutputs"
              :key="out.kind"
              :value="out.kind"
            >
              <span>{{ out.label }}（{{ out.fileName }}）</span>
              <small class="push-checks__hint"> · {{ OUTPUT_KIND_META[out.kind].slotHint }}</small>
            </ElCheckbox>
          </ElCheckboxGroup>
        </ElFormItem>

        <ElFormItem label="设为对应槽位当前采用版本">
          <ElSwitch
            v-model="pushForm.select"
            active-text="按槽位独立采用（不覆盖首帧/其他槽位）"
          />
        </ElFormItem>

        <ElFormItem label="投递备注（可选）">
          <ElInput
            v-model="pushForm.note"
            placeholder="例如：Blender Eevee 24fps 第 2 版灯光"
            clearable
          />
        </ElFormItem>
      </ElForm>

      <template #footer>
        <ElButton @click="pushDialogVisible = false">取消</ElButton>
        <ElButton type="primary" :loading="pushing" @click="handleConfirmPush">
          <Icon icon="lucide:send" class="btn-icon" />
          确认投递到分镜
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

.hidden-file-input {
  display: none;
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
    font-family: var(--font-serif);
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
    font-variant-numeric: tabular-nums;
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
  padding: 16px 18px;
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
    font-family: var(--font-mono);
    color: var(--color-text-secondary);
  }

  &__specs {
    display: flex;
    flex-wrap: wrap;
    gap: 14px;
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__error {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    margin: 0;
    padding: 8px 10px;
    border-radius: var(--radius-md);
    background: color-mix(in srgb, var(--color-danger) 10%, transparent);
    color: var(--color-danger);
    font-size: 12px;
  }

  &__bottom {
    display: flex;
    align-items: center;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 10px;
    padding-top: 10px;
    border-top: 1px solid var(--color-border);
  }

  &__summary {
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__ops {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
  }
}

.output-slots {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.output-slot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);

  &.is-ready {
    border-color: color-mix(in srgb, var(--color-accent) 40%, var(--color-border));
  }

  &__left {
    display: flex;
    align-items: center;
    gap: 10px;
    min-width: 0;
  }

  &__icon {
    width: 18px;
    height: 18px;
    color: var(--color-brand);
    flex-shrink: 0;
  }

  &__meta {
    display: flex;
    flex-direction: column;
    gap: 2px;
    min-width: 0;
  }

  &__top {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 6px;
    font-size: 13px;
    color: var(--color-text-primary);
  }

  &__size {
    font-size: 11px;
    font-family: var(--font-mono);
    color: var(--color-text-secondary);
  }

  &__file {
    font-size: 12px;
    font-family: var(--font-mono);
    color: var(--color-text-secondary);
    word-break: break-all;
  }

  &__ops {
    display: flex;
    align-items: center;
    gap: 6px;
    flex-shrink: 0;
  }
}

.preview-stage {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 280px;
  max-height: 68vh;
  padding: 12px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);

  &__media {
    max-width: 100%;
    max-height: 62vh;
    border-radius: var(--radius-md);
    object-fit: contain;
  }
}

.cli-dialog {
  display: flex;
  flex-direction: column;
  gap: 12px;

  &__tip {
    margin: 0;
    font-size: 13px;
    line-height: 1.65;
    color: var(--color-text-secondary);
  }
}

.cli-box {
  margin: 0;
  padding: 12px 14px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);
  font-family: var(--font-mono);
  font-size: 12px;
  line-height: 1.6;
  color: var(--color-text-primary);
  white-space: pre-wrap;
  word-break: break-all;
}

.push-checks {
  display: flex;
  flex-direction: column;
  gap: 8px;

  &__hint {
    color: var(--color-text-secondary);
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
