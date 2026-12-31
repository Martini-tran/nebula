<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDialog,
  ElDrawer,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElSegmented,
  ElSelect,
  ElTag,
  vLoading,
} from 'element-plus'
import {
  addStudio3dShot,
  buildBlenderCliCommand,
  createStudio3dProject,
  createStudio3dRenderJob,
  deleteStudio3dProject,
  deleteStudio3dShot,
  fetchStudio3dProjects,
  updateStudio3dProject,
  uploadStudio3dBlendFile,
} from '../../../api/studio3d'
import { fetchModelAssets } from '../../../api/modelAsset'
import { fetchStoryboardEpisodes } from '../../../api/storyboard'
import { fetchWorks } from '../../../api/work'
import {
  PIPELINE_MODE_META,
  PROJECT_STATUS_META,
  RENDER_ENGINE_LABEL,
  RESOLUTION_PRESETS,
  type Studio3dAspectRatio,
  type Studio3dBoundAsset,
  type Studio3dPipelineMode,
  type Studio3dProjectStatus,
  type Studio3dRenderEngine,
  type Studio3dSceneProject,
  type Studio3dShot,
} from '../../../types/studio3d'
import type { ModelAsset } from '../../../types/modelAsset'
import type { StoryboardEpisode } from '../../../types/storyboard'
import type { WorkListItem } from '../../../types/work'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const projects = ref<Studio3dSceneProject[]>([])
const works = ref<WorkListItem[]>([])
const modelAssets = ref<ModelAsset[]>([])

const filterMode = ref<'all' | Studio3dPipelineMode>('all')
const filterWorkId = ref(String(route.query.workId || ''))
const keyword = ref('')

const formVisible = ref(false)
const formSubmitting = ref(false)
const editingProject = ref<Studio3dSceneProject | null>(null)

const drawerVisible = ref(false)
const activeProject = ref<Studio3dSceneProject | null>(null)
const uploadingBlend = ref(false)
const blendInputRef = ref<HTMLInputElement | null>(null)

// 供当前打开工程按关联作品绑定分镜集与目标镜头
const workEpisodes = ref<StoryboardEpisode[]>([])
const loadingEpisodes = ref(false)
const addingShot = ref(false)
const submittingRenderShotId = ref<string | null>(null)
const selectedCliShotId = ref<string>('')

const modeSegmentOptions = [
  { label: '全部工程', value: 'all' },
  { label: 'Blender 3D 直出', value: 'blender_direct' },
  { label: '3D 预演 + AI 重绘', value: 'depth_ai_restyle' },
]

const projectForm = reactive({
  name: '',
  workId: '' as string,
  episodeLabel: '',
  pipelineMode: 'depth_ai_restyle' as Studio3dPipelineMode,
  renderEngine: 'workbench_depth' as Studio3dRenderEngine,
  aspectRatio: '9:16' as Studio3dAspectRatio,
  fps: 16,
  blenderVersion: 'Blender 4.2 LTS',
  blendFileName: '',
  status: 'blocking' as Studio3dProjectStatus,
  description: '',
  boundAssetIds: [] as string[],
})

const shotForm = reactive({
  shotNo: '',
  title: '',
  startFrame: 1,
  endFrame: 80,
  cameraMove: '',
  motionNote: '',
  linkedEpisodeId: '',
  linkedShotId: '',
})

const selectedEpisodeShots = computed(() => {
  const ep = workEpisodes.value.find((e) => String(e.id) === shotForm.linkedEpisodeId)
  return ep?.shots ?? []
})

const filteredProjects = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return projects.value.filter((p) => {
    if (filterMode.value !== 'all' && p.pipelineMode !== filterMode.value) return false
    if (filterWorkId.value && String(p.workId ?? '') !== filterWorkId.value) return false
    if (kw) {
      const hit =
        p.name.toLowerCase().includes(kw) ||
        p.description.toLowerCase().includes(kw) ||
        (p.blendFileName ?? '').toLowerCase().includes(kw) ||
        p.boundAssets.some((a) => a.assetName.toLowerCase().includes(kw))
      if (!hit) return false
    }
    return true
  })
})

const totalShotCount = computed(() =>
  filteredProjects.value.reduce((sum, p) => sum + p.shots.length, 0),
)

const loadAll = async () => {
  loading.value = true
  try {
    const [projList, workRes, assetList] = await Promise.all([
      fetchStudio3dProjects(),
      fetchWorks({ pageNum: 1, pageSize: 100 }).catch(() => ({ records: [] as WorkListItem[] })),
      fetchModelAssets().catch(() => [] as ModelAsset[]),
    ])
    projects.value = projList
    works.value = workRes.records ?? []
    modelAssets.value = assetList
    if (activeProject.value) {
      activeProject.value = projList.find((p) => p.id === activeProject.value!.id) ?? null
    }
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '加载 3D 场景工程失败')
  } finally {
    loading.value = false
  }
}

const loadEpisodesForWork = async (workId?: string | number | null) => {
  workEpisodes.value = []
  if (!workId) return
  loadingEpisodes.value = true
  try {
    workEpisodes.value = await fetchStoryboardEpisodes(workId)
  } catch {
    workEpisodes.value = []
  } finally {
    loadingEpisodes.value = false
  }
}

watch(
  () => shotForm.linkedEpisodeId,
  () => {
    shotForm.linkedShotId = ''
  },
)

onMounted(() => {
  void loadAll()
})

const openCreateDialog = () => {
  editingProject.value = null
  projectForm.name = ''
  projectForm.workId = filterWorkId.value || ''
  projectForm.episodeLabel = ''
  projectForm.pipelineMode = 'depth_ai_restyle'
  projectForm.renderEngine = 'workbench_depth'
  projectForm.aspectRatio = '9:16'
  projectForm.fps = 16
  projectForm.blenderVersion = 'Blender 4.2 LTS'
  projectForm.blendFileName = ''
  projectForm.status = 'blocking'
  projectForm.description = ''
  projectForm.boundAssetIds = []
  formVisible.value = true
}

const openEditDialog = (project: Studio3dSceneProject) => {
  editingProject.value = project
  projectForm.name = project.name
  projectForm.workId = project.workId ? String(project.workId) : ''
  projectForm.episodeLabel = project.episodeLabel ?? ''
  projectForm.pipelineMode = project.pipelineMode
  projectForm.renderEngine = project.renderEngine
  projectForm.aspectRatio = project.aspectRatio
  projectForm.fps = project.fps
  projectForm.blenderVersion = project.blenderVersion
  projectForm.blendFileName = project.blendFileName ?? ''
  projectForm.status = project.status
  projectForm.description = project.description
  projectForm.boundAssetIds = project.boundAssets.map((a) => a.assetId)
  formVisible.value = true
}

const handleModeChangeInForm = (mode: Studio3dPipelineMode) => {
  if (mode === 'depth_ai_restyle') {
    projectForm.renderEngine = 'workbench_depth'
    projectForm.fps = 16
  } else {
    projectForm.renderEngine = 'eevee_next'
    projectForm.fps = 24
  }
}

const buildBoundAssets = (ids: string[], existing: Studio3dBoundAsset[] = []): Studio3dBoundAsset[] => {
  return ids.map((id) => {
    const found = modelAssets.value.find((a) => a.id === id)
    if (found) {
      return {
        assetId: found.id,
        assetName: found.name,
        category: found.category,
      }
    }
    const prev = existing.find((e) => e.assetId === id)
    return prev ?? { assetId: id, assetName: id, category: 'other' }
  })
}

const handleSaveProject = async () => {
  if (!projectForm.name.trim()) {
    ElMessage.warning('请填写 3D 场景工程名称')
    return
  }
  formSubmitting.value = true
  try {
    const work = works.value.find((w) => String(w.id) === projectForm.workId)
    const payload = {
      name: projectForm.name.trim(),
      workId: work ? work.id : projectForm.workId || undefined,
      workTitle: work?.title,
      episodeLabel: projectForm.episodeLabel,
      pipelineMode: projectForm.pipelineMode,
      renderEngine: projectForm.renderEngine,
      aspectRatio: projectForm.aspectRatio,
      fps: projectForm.fps,
      blenderVersion: projectForm.blenderVersion,
      blendFileName: projectForm.blendFileName,
      status: projectForm.status,
      description: projectForm.description,
      boundAssets: buildBoundAssets(
        projectForm.boundAssetIds,
        editingProject.value?.boundAssets ?? [],
      ),
    }
    if (editingProject.value) {
      const updated = await updateStudio3dProject(editingProject.value.id, payload)
      if (activeProject.value?.id === updated.id) {
        activeProject.value = updated
        void loadEpisodesForWork(updated.workId)
      }
      ElMessage.success('已更新 3D 场景工程')
    } else {
      const created = await createStudio3dProject(payload)
      openProjectDrawer(created)
      ElMessage.success('已创建 3D 场景工程')
    }
    formVisible.value = false
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    formSubmitting.value = false
  }
}

const handleDeleteProject = async (id: string) => {
  try {
    await deleteStudio3dProject(id)
    if (activeProject.value?.id === id) {
      drawerVisible.value = false
      activeProject.value = null
    }
    ElMessage.success('已删除 3D 场景工程')
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '删除失败')
  }
}

const resetShotFormForProject = (project: Studio3dSceneProject) => {
  const nextIdx = project.shots.length + 1
  const lastEnd = project.shots.length > 0 ? project.shots[project.shots.length - 1]!.endFrame : 0
  shotForm.shotNo = `S${String(nextIdx).padStart(2, '0')}`
  shotForm.title = ''
  shotForm.startFrame = lastEnd + 1
  shotForm.endFrame = lastEnd + project.fps * 5
  shotForm.cameraMove = ''
  shotForm.motionNote = ''
  shotForm.linkedEpisodeId = ''
  shotForm.linkedShotId = ''
}

const openProjectDrawer = (project: Studio3dSceneProject) => {
  activeProject.value = project
  selectedCliShotId.value = project.shots[0]?.id ?? ''
  resetShotFormForProject(project)
  drawerVisible.value = true
  void loadEpisodesForWork(project.workId)
}

const triggerBlendUpload = () => {
  blendInputRef.value?.click()
}

const handleBlendFileSelected = async (event: Event) => {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || !activeProject.value) return
  uploadingBlend.value = true
  try {
    const updated = await uploadStudio3dBlendFile(activeProject.value.id, file)
    activeProject.value = updated
    ElMessage.success(`已归档工程文件：${file.name}`)
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '上传 .blend 文件失败')
  } finally {
    uploadingBlend.value = false
  }
}

const handleAddShot = async () => {
  if (!activeProject.value) return
  if (!shotForm.title.trim()) {
    ElMessage.warning('请填写镜头名称')
    return
  }
  addingShot.value = true
  try {
    const updated = await addStudio3dShot(activeProject.value.id, {
      shotNo: shotForm.shotNo.trim() || undefined,
      title: shotForm.title.trim(),
      startFrame: shotForm.startFrame,
      endFrame: Math.max(shotForm.startFrame + 1, shotForm.endFrame),
      cameraMove: shotForm.cameraMove.trim() || '固定机位',
      motionNote: shotForm.motionNote.trim() || undefined,
      linkedEpisodeId: shotForm.linkedEpisodeId || null,
      linkedShotId: shotForm.linkedShotId || null,
    })
    activeProject.value = updated
    if (!selectedCliShotId.value && updated.shots.length > 0) {
      selectedCliShotId.value = updated.shots[updated.shots.length - 1]!.id
    }
    ElMessage.success('已添加 3D 镜头')
    resetShotFormForProject(updated)
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '添加镜头失败')
  } finally {
    addingShot.value = false
  }
}

const handleDeleteShot = async (shotId: string) => {
  if (!activeProject.value) return
  try {
    const updated = await deleteStudio3dShot(activeProject.value.id, shotId)
    activeProject.value = updated
    if (selectedCliShotId.value === shotId) {
      selectedCliShotId.value = updated.shots[0]?.id ?? ''
    }
    ElMessage.success('已移除该 3D 镜头')
    await loadAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '移除镜头失败')
  }
}

const handleSubmitShotRender = async (project: Studio3dSceneProject, shot?: Studio3dShot) => {
  const key = shot ? shot.id : '__all__'
  submittingRenderShotId.value = key
  try {
    const resolution = RESOLUTION_PRESETS[project.aspectRatio][0] ?? '720x1280'
    await createStudio3dRenderJob({
      projectId: project.id,
      projectName: project.name,
      shotId: shot?.id,
      shotLabel: shot ? `${shot.shotNo} · ${shot.title}` : '整工程预览序列',
      workId: project.workId ?? undefined,
      workTitle: project.workTitle ?? undefined,
      pipelineMode: project.pipelineMode,
      renderEngine: project.renderEngine,
      resolution,
      fps: project.fps,
      samples: project.renderEngine === 'cycles' ? 128 : project.renderEngine === 'eevee_next' ? 64 : 16,
    })
    ElMessage.success('已提交至「3D 渲染出片」队列，可在渲染队列查看命令、上传或预览产物')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '提交渲染任务失败')
  } finally {
    submittingRenderShotId.value = null
  }
}

const selectedCliShot = computed(() =>
  activeProject.value?.shots.find((s) => s.id === selectedCliShotId.value) ?? null,
)

const blenderCliCommand = computed(() => {
  const p = activeProject.value
  if (!p) return ''
  const shot = selectedCliShot.value
  return buildBlenderCliCommand({
    blendFileName: p.blendFileName || `${p.id}.blend`,
    pipelineMode: p.pipelineMode,
    renderEngine: p.renderEngine,
    resolution: RESOLUTION_PRESETS[p.aspectRatio][0],
    fps: p.fps,
    samples: p.renderEngine === 'cycles' ? 128 : p.renderEngine === 'eevee_next' ? 64 : 16,
    startFrame: shot?.startFrame,
    endFrame: shot?.endFrame,
    shotNo: shot?.shotNo || 'S01',
  })
})

const copyCliCommand = async () => {
  if (!blenderCliCommand.value) return
  try {
    await navigator.clipboard.writeText(blenderCliCommand.value)
    ElMessage.success('已复制 Blender CLI 命令')
  } catch {
    ElMessage.info('请手动复制命令行文本')
  }
}

const formatDurationSec = (shot: Studio3dShot, fps: number) => {
  const frames = Math.max(1, shot.endFrame - shot.startFrame + 1)
  return (frames / Math.max(1, fps)).toFixed(1)
}

const formatFileSize = (bytes?: number | null) => {
  if (!bytes || bytes <= 0) return ''
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

const linkedShotSummary = (shot: Studio3dShot) => {
  if (!shot.linkedEpisodeId || !shot.linkedShotId) return ''
  const ep = workEpisodes.value.find((e) => String(e.id) === String(shot.linkedEpisodeId))
  if (!ep) return `分镜 #${shot.linkedShotId}`
  const idx = ep.shots.findIndex((s) => String(s.id) === String(shot.linkedShotId))
  return idx >= 0 ? `第 ${ep.episodeNo} 集 · 镜头 #${idx + 1}` : `第 ${ep.episodeNo} 集`
}
</script>

<template>
  <div class="studio3d-page">
    <header class="studio3d-header">
      <div>
        <div class="studio3d-header__title-row">
          <h1 class="studio3d-header__title">3D 场景工程</h1>
          <ElTag size="small" type="primary" effect="plain">3D 制片工坊</ElTag>
        </div>
        <p class="studio3d-header__sub">
          独立于 AI 图文分镜的 3D 建模出片线：归档 <code>.blend</code> 工程、组装模型库资产与镜头帧区间，支持 <strong>Blender 3D 直出</strong> 与 <strong>Depth 预演 + AI 重绘</strong> 两条路径。
        </p>
      </div>

      <div class="studio3d-header__right">
        <div class="studio3d-stats">
          <div class="studio3d-stats__item">
            <span class="studio3d-stats__val">{{ filteredProjects.length }}</span>
            <span class="studio3d-stats__lbl">3D 工程</span>
          </div>
          <div class="studio3d-stats__item">
            <span class="studio3d-stats__val">{{ totalShotCount }}</span>
            <span class="studio3d-stats__lbl">编排镜头</span>
          </div>
        </div>
        <ElButton plain @click="router.push('/models')">
          <Icon icon="lucide:box" class="btn-icon" />
          <span>3D 模型库</span>
        </ElButton>
        <ElButton plain @click="router.push('/studio3d/renders')">
          <Icon icon="lucide:video" class="btn-icon" />
          <span>渲染队列</span>
        </ElButton>
        <ElButton type="primary" @click="openCreateDialog">
          <Icon icon="lucide:plus" class="btn-icon" />
          <span>新建 3D 工程</span>
        </ElButton>
      </div>
    </header>

    <section class="studio3d-toolbar">
      <ElSegmented v-model="filterMode" :options="modeSegmentOptions" />

      <div class="studio3d-toolbar__filters">
        <ElInput
          v-model="keyword"
          clearable
          placeholder="搜索工程名、.blend 文件或绑定模型…"
          style="width: 260px"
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
      </div>
    </section>

    <section v-loading="loading" class="studio3d-grid-wrap">
      <div v-if="filteredProjects.length > 0" class="studio3d-grid">
        <article
          v-for="proj in filteredProjects"
          :key="proj.id"
          class="scene-card"
          @click="openProjectDrawer(proj)"
        >
          <div class="scene-card__top">
            <div class="scene-card__badges">
              <ElTag size="small" :type="PIPELINE_MODE_META[proj.pipelineMode].tagType" effect="dark">
                {{ PIPELINE_MODE_META[proj.pipelineMode].shortLabel }}
              </ElTag>
              <ElTag size="small" :type="PROJECT_STATUS_META[proj.status].tagType" effect="plain">
                {{ PROJECT_STATUS_META[proj.status].label }}
              </ElTag>
            </div>
            <span class="scene-card__spec">{{ proj.aspectRatio }} · {{ proj.fps }}fps</span>
          </div>

          <h3 class="scene-card__title">{{ proj.name }}</h3>
          <p class="scene-card__desc">{{ proj.description || '暂无工程说明' }}</p>

          <div class="scene-card__meta">
            <span v-if="proj.workTitle" class="scene-card__meta-item">
              <Icon icon="lucide:clapperboard" />
              <span>{{ proj.workTitle }}</span>
            </span>
            <span v-if="proj.blendFileName" class="scene-card__meta-item">
              <Icon icon="lucide:file-code-2" />
              <span>{{ proj.blendFileName }}</span>
              <ElTag v-if="proj.blendFileUrl" size="small" type="success" effect="plain">已归档</ElTag>
            </span>
          </div>

          <div class="scene-card__assets">
            <ElTag
              v-for="asset in proj.boundAssets.slice(0, 3)"
              :key="asset.assetId"
              size="small"
              type="info"
              effect="plain"
            >
              {{ asset.assetName }}
            </ElTag>
            <ElTag v-if="proj.boundAssets.length > 3" size="small" type="info" effect="plain">
              +{{ proj.boundAssets.length - 3 }}
            </ElTag>
          </div>

          <div class="scene-card__footer" @click.stop>
            <span class="scene-card__counts">
              {{ proj.boundAssets.length }} 个模型 · {{ proj.shots.length }} 个镜头
            </span>
            <div class="scene-card__ops">
              <ElButton size="small" text type="primary" @click="openProjectDrawer(proj)">
                编排镜头
              </ElButton>
              <ElButton
                size="small"
                text
                @click="router.push({ path: '/studio3d/renders', query: { projectId: proj.id } })"
              >
                任务
              </ElButton>
              <ElButton size="small" text @click="openEditDialog(proj)">编辑</ElButton>
              <ElPopconfirm
                title="确认删除该 3D 场景工程？"
                confirm-button-text="删除"
                cancel-button-text="取消"
                @confirm="handleDeleteProject(proj.id)"
              >
                <template #reference>
                  <ElButton size="small" text type="danger">删除</ElButton>
                </template>
              </ElPopconfirm>
            </div>
          </div>
        </article>
      </div>

      <ElEmpty v-else-if="!loading" description="暂无 3D 场景工程，点击右上角「新建 3D 工程」开始搭建">
        <ElButton type="primary" @click="openCreateDialog">新建第一个 3D 工程</ElButton>
      </ElEmpty>
    </section>

    <!-- 新建 / 编辑 3D 场景工程弹窗 -->
    <ElDialog
      v-model="formVisible"
      :title="editingProject ? '编辑 3D 场景工程' : '新建 3D 场景工程'"
      width="680px"
      destroy-on-close
    >
      <ElForm label-position="top">
        <div class="form-grid">
          <ElFormItem label="工程名称" required>
            <ElInput v-model="projectForm.name" placeholder="如：高架轨道追车 · 3D 预演工程" clearable />
          </ElFormItem>
          <ElFormItem label="关联作品（可选，关联后可直连分镜）">
            <ElSelect v-model="projectForm.workId" clearable filterable placeholder="选择关联作品" style="width: 100%">
              <ElOption
                v-for="w in works"
                :key="String(w.id)"
                :label="w.title"
                :value="String(w.id)"
              />
            </ElSelect>
          </ElFormItem>
        </div>

        <div class="form-grid">
          <ElFormItem label="3D 出片路线" required>
            <ElSelect
              v-model="projectForm.pipelineMode"
              style="width: 100%"
              @change="handleModeChangeInForm"
            >
              <ElOption label="3D 灰模预演 + AI 重绘（推荐高控）" value="depth_ai_restyle" />
              <ElOption label="Blender 3D 直出成片（全 3D 渲染）" value="blender_direct" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="渲染引擎" required>
            <ElSelect v-model="projectForm.renderEngine" style="width: 100%">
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
          <ElFormItem label="画幅比例">
            <ElSelect v-model="projectForm.aspectRatio" style="width: 100%">
              <ElOption label="9:16 竖屏短剧" value="9:16" />
              <ElOption label="16:9 横屏番剧" value="16:9" />
              <ElOption label="1:1 方形" value="1:1" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="帧率 (FPS)">
            <ElInputNumber v-model="projectForm.fps" :min="8" :max="60" style="width: 100%" />
          </ElFormItem>
          <ElFormItem label="工程状态">
            <ElSelect v-model="projectForm.status" style="width: 100%">
              <ElOption
                v-for="(meta, key) in PROJECT_STATUS_META"
                :key="key"
                :label="meta.label"
                :value="key"
              />
            </ElSelect>
          </ElFormItem>
        </div>

        <div class="form-grid">
          <ElFormItem label="Blender 工程文件名（可选）">
            <ElInput v-model="projectForm.blendFileName" placeholder="如：ep01_chase_previs.blend" clearable />
          </ElFormItem>
          <ElFormItem label="集数 / 场次备注（可选）">
            <ElInput v-model="projectForm.episodeLabel" placeholder="如：第 1 集 · 开场追逐戏" clearable />
          </ElFormItem>
        </div>

        <ElFormItem label="从「3D 模型库」绑定资产">
          <ElSelect
            v-model="projectForm.boundAssetIds"
            multiple
            filterable
            clearable
            placeholder="勾选本工程使用的角色、场景、道具或载具模型"
            style="width: 100%"
          >
            <ElOption
              v-for="asset in modelAssets"
              :key="asset.id"
              :label="asset.name"
              :value="asset.id"
            />
          </ElSelect>
        </ElFormItem>

        <ElFormItem label="工程说明与布景备注">
          <ElInput
            v-model="projectForm.description"
            type="textarea"
            :rows="3"
            placeholder="记录轨道约束、灯光预设、角色骨骼动画或 Blender 插件依赖…"
          />
        </ElFormItem>
      </ElForm>

      <template #footer>
        <ElButton @click="formVisible = false">取消</ElButton>
        <ElButton type="primary" :loading="formSubmitting" @click="handleSaveProject">
          {{ editingProject ? '保存修改' : '创建工程' }}
        </ElButton>
      </template>
    </ElDialog>

    <!-- 3D 工程详情与镜头编排抽屉 -->
    <ElDrawer
      v-model="drawerVisible"
      :title="activeProject?.name || '3D 场景工程详情'"
      size="780px"
      destroy-on-close
    >
      <div v-if="activeProject" class="drawer-body">
        <section class="drawer-section">
          <div class="drawer-section__head">
            <div class="drawer-section__tags">
              <ElTag size="small" :type="PIPELINE_MODE_META[activeProject.pipelineMode].tagType" effect="dark">
                {{ PIPELINE_MODE_META[activeProject.pipelineMode].label }}
              </ElTag>
              <ElTag size="small" type="info">{{ activeProject.aspectRatio }} · {{ activeProject.fps }}fps</ElTag>
              <ElTag size="small" type="info">{{ RENDER_ENGINE_LABEL[activeProject.renderEngine] }}</ElTag>
            </div>
            <div class="drawer-section__ops">
              <ElButton size="small" plain @click="openEditDialog(activeProject)">编辑工程</ElButton>
              <ElButton
                size="small"
                type="primary"
                :loading="submittingRenderShotId === '__all__'"
                @click="handleSubmitShotRender(activeProject)"
              >
                整工程提交渲染
              </ElButton>
            </div>
          </div>
          <p class="drawer-section__desc">{{ activeProject.description || '暂无说明' }}</p>

          <!-- .blend 工程包 MinIO 归档条 -->
          <div class="blend-bar">
            <div class="blend-bar__info">
              <Icon icon="lucide:file-code-2" class="blend-bar__icon" />
              <div class="blend-bar__text">
                <strong>{{ activeProject.blendFileName || '尚未关联 .blend 文件' }}</strong>
                <span v-if="activeProject.blendFileUrl">
                  已云端归档 MinIO {{ formatFileSize(activeProject.blendFileSize) }}
                </span>
                <span v-else>可上传 .blend 或含贴图 .zip 工程包至 MinIO，跨机直接下载渲染</span>
              </div>
            </div>
            <div class="blend-bar__ops">
              <input
                ref="blendInputRef"
                type="file"
                accept=".blend,.zip"
                class="hidden-file-input"
                @change="handleBlendFileSelected"
              />
              <a
                v-if="activeProject.blendFileUrl"
                :href="activeProject.blendFileUrl"
                target="_blank"
                rel="noopener"
              >
                <ElButton size="small" plain>
                  <Icon icon="lucide:download" class="btn-icon" />
                  下载工程
                </ElButton>
              </a>
              <ElButton size="small" type="primary" plain :loading="uploadingBlend" @click="triggerBlendUpload">
                <Icon icon="lucide:upload" class="btn-icon" />
                {{ activeProject.blendFileUrl ? '更新 .blend' : '上传 .blend / .zip' }}
              </ElButton>
            </div>
          </div>
        </section>

        <!-- 绑定资产 -->
        <section class="drawer-section">
          <div class="drawer-section__head">
            <h4 class="drawer-section__title">
              <Icon icon="lucide:box" />
              <span>已绑定 3D 模型资产（{{ activeProject.boundAssets.length }}）</span>
            </h4>
            <ElButton size="small" link type="primary" @click="router.push('/models')">
              前往 3D 模型库
            </ElButton>
          </div>
          <div v-if="activeProject.boundAssets.length > 0" class="bound-list">
            <div v-for="item in activeProject.boundAssets" :key="item.assetId" class="bound-chip">
              <Icon icon="lucide:box" />
              <span>{{ item.assetName }}</span>
              <ElTag size="small" type="info" effect="plain">{{ item.category }}</ElTag>
            </div>
          </div>
          <p v-else class="drawer-section__empty">暂未绑定模型资产，可点击右上角「编辑工程」从 3D 模型库勾选。</p>
        </section>

        <!-- 镜头清单与渲染投递 -->
        <section class="drawer-section">
          <div class="drawer-section__head">
            <h4 class="drawer-section__title">
              <Icon icon="lucide:film" />
              <span>3D 镜头与帧区间编排（{{ activeProject.shots.length }}）</span>
            </h4>
            <ElButton
              size="small"
              link
              type="primary"
              @click="router.push({ path: '/studio3d/renders', query: { projectId: activeProject.id } })"
            >
              查看本工程渲染队列
            </ElButton>
          </div>

          <div class="shot-adder">
            <div class="shot-adder__row">
              <ElInput v-model="shotForm.shotNo" size="small" placeholder="镜号 S01" style="width: 88px" />
              <ElInput v-model="shotForm.title" size="small" placeholder="镜头名称（如：弯道俯拍入镜）" style="flex: 1" />
              <ElInputNumber v-model="shotForm.startFrame" size="small" :min="0" style="width: 96px" />
              <span class="shot-adder__tilde">~</span>
              <ElInputNumber v-model="shotForm.endFrame" size="small" :min="1" style="width: 96px" />
            </div>
            <div class="shot-adder__row">
              <ElInput v-model="shotForm.cameraMove" size="small" placeholder="机位与运镜（如：平行轨道匀速跟拍）" style="flex: 1" />
              <ElInput v-model="shotForm.motionNote" size="small" placeholder="动作/路径备注（选填）" style="flex: 1" />
            </div>
            <div v-if="activeProject.workId" class="shot-adder__row">
              <ElSelect
                v-model="shotForm.linkedEpisodeId"
                size="small"
                clearable
                :loading="loadingEpisodes"
                placeholder="可选关联分镜集（便于出片直推）"
                style="width: 210px"
              >
                <ElOption
                  v-for="ep in workEpisodes"
                  :key="String(ep.id)"
                  :label="`第 ${ep.episodeNo} 集 · ${ep.title}`"
                  :value="String(ep.id)"
                />
              </ElSelect>
              <ElSelect
                v-model="shotForm.linkedShotId"
                size="small"
                clearable
                :disabled="!shotForm.linkedEpisodeId"
                placeholder="可选关联具体分镜镜头"
                style="flex: 1"
              >
                <ElOption
                  v-for="(sbShot, idx) in selectedEpisodeShots"
                  :key="String(sbShot.id)"
                  :label="`镜头 #${idx + 1} · ${(sbShot.visualAction || '未填画面').slice(0, 26)}`"
                  :value="String(sbShot.id)"
                />
              </ElSelect>
              <ElButton size="small" type="primary" :loading="addingShot" @click="handleAddShot">
                添加镜头
              </ElButton>
            </div>
            <div v-else class="shot-adder__row shot-adder__row--end">
              <ElButton size="small" type="primary" :loading="addingShot" @click="handleAddShot">
                添加镜头
              </ElButton>
            </div>
          </div>

          <div v-if="activeProject.shots.length > 0" class="shot-list">
            <div v-for="shot in activeProject.shots" :key="shot.id" class="shot-row">
              <div class="shot-row__main">
                <div class="shot-row__top">
                  <ElTag size="small" type="primary">{{ shot.shotNo }}</ElTag>
                  <strong>{{ shot.title }}</strong>
                  <span class="shot-row__frames">
                    帧 {{ shot.startFrame }}–{{ shot.endFrame }}（{{ formatDurationSec(shot, activeProject.fps) }}s）
                  </span>
                  <ElTag
                    v-if="linkedShotSummary(shot)"
                    size="small"
                    type="success"
                    effect="plain"
                  >
                    {{ linkedShotSummary(shot) }}
                  </ElTag>
                </div>
                <div class="shot-row__sub">
                  <span>运镜：{{ shot.cameraMove }}</span>
                  <span v-if="shot.motionNote"> · {{ shot.motionNote }}</span>
                </div>
              </div>
              <div class="shot-row__ops">
                <ElButton
                  size="small"
                  type="primary"
                  plain
                  :loading="submittingRenderShotId === shot.id"
                  @click="handleSubmitShotRender(activeProject, shot)"
                >
                  提交渲染
                </ElButton>
                <ElPopconfirm
                  title="移除该镜头？"
                  confirm-button-text="移除"
                  cancel-button-text="取消"
                  @confirm="handleDeleteShot(shot.id)"
                >
                  <template #reference>
                    <ElButton size="small" text type="danger">删除</ElButton>
                  </template>
                </ElPopconfirm>
              </div>
            </div>
          </div>
          <p v-else class="drawer-section__empty">尚未编排镜头，可在上方快速添加帧区间并一键提交渲染。</p>
        </section>

        <!-- Blender CLI 一键导出命令 -->
        <section class="drawer-section">
          <div class="drawer-section__head">
            <h4 class="drawer-section__title">
              <Icon icon="lucide:terminal" />
              <span>Blender 无头导出命令（本地离线）</span>
            </h4>
            <div class="drawer-section__ops">
              <ElSelect
                v-if="activeProject.shots.length > 0"
                v-model="selectedCliShotId"
                size="small"
                clearable
                placeholder="整工程帧区间"
                style="width: 170px"
              >
                <ElOption
                  v-for="s in activeProject.shots"
                  :key="s.id"
                  :label="`${s.shotNo} (${s.startFrame}-${s.endFrame})`"
                  :value="s.id"
                />
              </ElSelect>
              <ElButton size="small" plain @click="copyCliCommand">复制命令</ElButton>
            </div>
          </div>
          <pre class="cli-box">{{ blenderCliCommand }}</pre>
          <p class="drawer-section__empty">
            提示：先点击上方「提交渲染」生成任务 ID，即可在「3D 渲染出片」队列复制带 <code>--job-id</code> 的自动回传命令，渲染完成自动上传 MinIO。
          </p>
        </section>
      </div>
    </ElDrawer>
  </div>
</template>

<style scoped lang="scss">
.studio3d-page {
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: var(--space-page-y) var(--space-page-x);
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.studio3d-header {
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

.studio3d-stats {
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
    min-width: 52px;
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

.studio3d-toolbar {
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

.studio3d-grid-wrap {
  min-height: 260px;
}

.studio3d-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
  gap: 18px;
}

.scene-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px;
  border-radius: var(--radius-xl);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  cursor: pointer;
  transition:
    transform var(--duration-leave) var(--ease-soft),
    border-color var(--duration-leave) var(--ease-soft);

  &:hover {
    transform: translateY(-2px);
    border-color: color-mix(in srgb, var(--color-brand) 40%, var(--color-border));
  }

  &__top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
  }

  &__badges {
    display: flex;
    align-items: center;
    gap: 6px;
  }

  &__spec {
    font-size: 12px;
    font-family: var(--font-mono);
    color: var(--color-text-secondary);
  }

  &__title {
    margin: 0;
    font-size: 16px;
    font-weight: 600;
    color: var(--color-text-primary);
  }

  &__desc {
    margin: 0;
    font-size: 12px;
    line-height: 1.6;
    color: var(--color-text-secondary);
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }

  &__meta {
    display: flex;
    flex-wrap: wrap;
    gap: 10px;
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__meta-item {
    display: inline-flex;
    align-items: center;
    gap: 4px;
  }

  &__assets {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }

  &__footer {
    margin-top: auto;
    padding-top: 10px;
    border-top: 1px solid var(--color-border);
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
  }

  &__counts {
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__ops {
    display: flex;
    align-items: center;
    gap: 2px;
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

.drawer-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.drawer-section {
  padding: 14px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  display: flex;
  flex-direction: column;
  gap: 10px;

  &__head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 8px;
  }

  &__tags {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }

  &__ops {
    display: flex;
    align-items: center;
    gap: 8px;
  }

  &__title {
    margin: 0;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 14px;
    font-weight: 600;
    color: var(--color-text-primary);
  }

  &__desc {
    margin: 0;
    font-size: 13px;
    line-height: 1.6;
    color: var(--color-text-secondary);
  }

  &__empty {
    margin: 0;
    font-size: 12px;
    line-height: 1.55;
    color: var(--color-text-secondary);

    code {
      font-family: var(--font-mono);
      padding: 1px 4px;
      border-radius: var(--radius-sm);
      background: var(--color-bg-soft);
      color: var(--color-text-primary);
    }
  }
}

.blend-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);

  &__info {
    display: flex;
    align-items: center;
    gap: 8px;
    min-width: 0;
  }

  &__icon {
    width: 18px;
    height: 18px;
    color: var(--color-brand);
    flex-shrink: 0;
  }

  &__text {
    display: flex;
    flex-direction: column;
    gap: 2px;
    min-width: 0;

    strong {
      font-size: 13px;
      color: var(--color-text-primary);
      word-break: break-all;
    }

    span {
      font-size: 11px;
      color: var(--color-text-secondary);
    }
  }

  &__ops {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-shrink: 0;
  }
}

.hidden-file-input {
  display: none;
}

.bound-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.bound-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);
  font-size: 12px;
  color: var(--color-text-primary);
}

.shot-adder {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);

  &__row {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;

    &--end {
      justify-content: flex-end;
    }
  }

  &__tilde {
    color: var(--color-text-secondary);
  }
}

.shot-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.shot-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);

  &__main {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 4px;
  }

  &__top {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    font-size: 13px;
    color: var(--color-text-primary);
  }

  &__frames {
    font-size: 12px;
    font-family: var(--font-mono);
    color: var(--color-text-secondary);
  }

  &__sub {
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__ops {
    display: flex;
    align-items: center;
    gap: 6px;
    flex-shrink: 0;
  }
}

.cli-box {
  margin: 0;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
  font-family: var(--font-mono);
  font-size: 12px;
  color: var(--color-text-primary);
  white-space: pre-wrap;
  word-break: break-all;
}

.btn-icon {
  margin-right: 4px;
}
</style>
