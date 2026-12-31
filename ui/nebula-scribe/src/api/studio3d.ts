import { del, get, post, put } from '../utils/request'
import { delay, useMockFor } from './mock'
import {
  OUTPUT_KIND_META,
  type Studio3dOutputKind,
  type Studio3dPipelineMode,
  type Studio3dProjectSavePayload,
  type Studio3dPushReceipt,
  type Studio3dPushToStoryboardPayload,
  type Studio3dRenderCreatePayload,
  type Studio3dRenderJob,
  type Studio3dRenderStatus,
  type Studio3dSceneProject,
  type Studio3dShot,
  type Studio3dShotSavePayload,
} from '../types/studio3d'

/**
 * 3D 制片工坊后端接口契约（默认走 PostgreSQL/MySQL 持久化 /scribe/studio3d/**，仅在开启无后端 Mock 时退回本地演示数据）：
 * - GET    /scribe/studio3d/projects
 * - GET    /scribe/studio3d/projects/{id}
 * - POST   /scribe/studio3d/projects
 * - PUT    /scribe/studio3d/projects/{id}
 * - DELETE /scribe/studio3d/projects/{id}
 * - POST   /scribe/studio3d/projects/{id}/blend
 * - POST   /scribe/studio3d/projects/{id}/shots
 * - PUT    /scribe/studio3d/projects/{id}/shots/{shotId}
 * - DELETE /scribe/studio3d/projects/{id}/shots/{shotId}
 * - GET    /scribe/studio3d/renders
 * - POST   /scribe/studio3d/renders
 * - PUT    /scribe/studio3d/renders/{id}/status
 * - POST   /scribe/studio3d/renders/{id}/outputs/upload
 * - POST   /scribe/studio3d/renders/{id}/push-to-storyboard
 * - DELETE /scribe/studio3d/renders/{id}
 */
const BASE = '/scribe/studio3d'
const PROJECTS_KEY = 'nebula-scribe:studio3d-projects:v2'
const RENDERS_KEY = 'nebula-scribe:studio3d-renders:v2'

const isStudio3dMock = () => useMockFor('studio3d')

const SEED_PROJECTS: Studio3dSceneProject[] = [
  {
    id: 's3d-proj-tram',
    name: '高架轨道追车 · 3D 空间预演工程',
    workId: '1',
    workTitle: '演示作品 · 雾都纪事',
    episodeLabel: '第 1 集 · 开场高能桥段',
    pipelineMode: 'depth_ai_restyle',
    renderEngine: 'workbench_depth',
    aspectRatio: '9:16',
    fps: 16,
    blenderVersion: 'Blender 4.2 LTS',
    blendFileName: 'ep01_elevated_tram_previs.blend',
    status: 'ready',
    description:
      '使用 Bezier Curve + Follow Path 约束严格锁定列车与高架轨道的接触关系，导出 16fps 灰模预演视频与归一化深度图，送入 AI 风格化重绘，彻底解决纯图生视频车辆脱轨穿帮问题。',
    boundAssets: [
      {
        assetId: 'mdl-rail-tram-01',
        assetName: '高架轨道列车 · 语义色块预演载具',
        category: 'vehicle',
        roleNote: '主体载具 + 轨道曲线',
      },
      {
        assetId: 'mdl-rainy-alley-blend',
        assetName: '雨夜旧巷 · 赛博都市 Blender 场景',
        category: 'scene',
        roleNote: '背景建筑群与街道透视',
      },
    ],
    shots: [
      {
        id: 'shot-tram-01',
        shotNo: 'S01',
        title: '高架弯道俯拍入镜',
        startFrame: 1,
        endFrame: 80,
        cameraMove: '高机位平行轨道匀速跟拍',
        motionNote: '列车沿 Bezier 轨道匀速驶过弯道，车厢微倾 4°',
        status: 'exported',
      },
      {
        id: 'shot-tram-02',
        shotNo: 'S02',
        title: '车头低角度仰拍掠过',
        startFrame: 81,
        endFrame: 160,
        cameraMove: '低机位固定微微上摇',
        motionNote: '车头从画面右下向左上疾驰掠过，背景霓虹虚化',
        status: 'draft',
      },
    ],
    createdAt: '2026-12-30T10:00:00.000Z',
    updatedAt: '2026-12-31T09:20:00.000Z',
  },
  {
    id: 's3d-proj-courtyard',
    name: '烟雨江南庭院 · 3D 直出古风番剧',
    workId: '1',
    workTitle: '演示作品 · 雾都纪事',
    episodeLabel: '第 2 集 · 庭院对峙',
    pipelineMode: 'blender_direct',
    renderEngine: 'eevee_next',
    aspectRatio: '16:9',
    fps: 24,
    blenderVersion: 'Blender 4.2 LTS',
    blendFileName: 'ep02_jiangnan_courtyard_eevee.blend',
    status: 'rendering',
    description:
      '全 3D 资产直出路线：青衫侠女 Rigify 绑定角色导入江南庭院工程，使用 Eevee Next 实时体积雾与黄昏天光直接渲染 24fps 成片，角色五官与服装纹理跨镜头 100% 锁定。',
    boundAssets: [
      {
        assetId: 'mdl-female-hanfu-01',
        assetName: '青衫侠女 · 古风仙侠角色工程',
        category: 'character',
        roleNote: '主角（Rigify 骨骼绑定）',
      },
      {
        assetId: 'mdl-ancient-courtyard',
        assetName: '烟雨江南庭院 · 古风仙侠场景',
        category: 'scene',
        roleNote: '主场景与黄昏灯光预设',
      },
    ],
    shots: [
      {
        id: 'shot-cy-01',
        shotNo: 'S01',
        title: '长廊缓推背影转身',
        startFrame: 1,
        endFrame: 120,
        cameraMove: '长焦镜头沿回廊缓慢推进',
        motionNote: '导入 Mixamo 转身动作，大袖布料物理缓存 120 帧',
        status: 'rendered',
      },
    ],
    createdAt: '2026-12-30T14:30:00.000Z',
    updatedAt: '2026-12-31T11:00:00.000Z',
  },
]

const SEED_RENDERS: Studio3dRenderJob[] = [
  {
    id: 'rjob-101',
    projectId: 's3d-proj-tram',
    projectName: '高架轨道追车 · 3D 空间预演工程',
    blendFileName: 'ep01_elevated_tram_previs.blend',
    aspectRatio: '9:16',
    shotId: 'shot-tram-01',
    shotNo: 'S01',
    shotLabel: 'S01 · 高架弯道俯拍入镜',
    startFrame: 1,
    endFrame: 80,
    workId: '1',
    workTitle: '演示作品 · 雾都纪事',
    pipelineMode: 'depth_ai_restyle',
    renderEngine: 'workbench_depth',
    resolution: '720x1280',
    fps: 16,
    samples: 16,
    status: 'succeeded',
    progress: 100,
    outputs: [
      { label: '灰模预演视频', kind: 'previs_video', fileName: 'S01_preview.mp4' },
      { label: 'Depth 深度视频', kind: 'depth_video', fileName: 'S01_depth.mp4' },
      { label: '首帧深度图', kind: 'depth_frame0', fileName: 'S01_frame0_depth.png' },
    ],
    createdAt: '2026-12-31T09:10:00.000Z',
    updatedAt: '2026-12-31T09:12:30.000Z',
  },
]

function loadList<T>(key: string, fallback: T[]): T[] {
  if (typeof window === 'undefined') return structuredClone(fallback)
  try {
    const raw = localStorage.getItem(key)
    if (raw) {
      const parsed = JSON.parse(raw) as T[]
      if (Array.isArray(parsed)) return parsed
    }
  } catch {
    // ignore
  }
  const cloned = structuredClone(fallback)
  try {
    localStorage.setItem(key, JSON.stringify(cloned))
  } catch {
    // ignore
  }
  return cloned
}

function saveList<T>(key: string, list: T[]) {
  if (typeof window === 'undefined') return
  try {
    localStorage.setItem(key, JSON.stringify(list))
  } catch {
    // ignore
  }
}

/** 构造适用于当前工程或渲染任务的 Blender CLI 无头执行命令 */
export function buildBlenderCliCommand(opts: {
  blendFileName?: string | null
  pipelineMode: Studio3dPipelineMode
  renderEngine: string
  aspectRatio?: string | null
  resolution?: string | null
  fps: number
  samples?: number
  startFrame?: number | null
  endFrame?: number | null
  shotNo?: string | null
  jobId?: string | null
  withAutoUpload?: boolean
}): string {
  const file = opts.blendFileName?.trim() || 'scene.blend'
  const modeFlag = opts.pipelineMode === 'depth_ai_restyle' ? 'previs_depth' : opts.renderEngine
  const parts = [
    `blender -b "${file}" --python script/blender/export_nebula_previs.py --`,
    `--mode ${modeFlag}`,
  ]
  if (opts.resolution) {
    parts.push(`--resolution ${opts.resolution.replace('×', 'x')}`)
  } else if (opts.aspectRatio) {
    parts.push(`--ratio ${opts.aspectRatio}`)
  }
  parts.push(`--fps ${opts.fps}`)
  if (opts.samples && opts.samples > 0 && modeFlag !== 'previs_depth') {
    parts.push(`--samples ${opts.samples}`)
  }
  if (opts.startFrame != null && opts.endFrame != null) {
    parts.push(`--start-frame ${opts.startFrame} --end-frame ${opts.endFrame}`)
  }
  if (opts.shotNo) {
    parts.push(`--shot-no ${opts.shotNo}`)
  }
  if (opts.withAutoUpload && opts.jobId) {
    const origin =
      typeof window !== 'undefined' && window.location?.origin
        ? window.location.origin
        : 'https://scribe.orccode.com'
    parts.push(`--api-base ${origin}/api/scribe --job-id ${opts.jobId}`)
  }
  return parts.join(' ')
}

export const fetchStudio3dProjects = async (params?: {
  pipelineMode?: string
  workId?: string
  keyword?: string
}): Promise<Studio3dSceneProject[]> => {
  if (isStudio3dMock()) {
    const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
    list.sort((a, b) => new Date(b.updatedAt).getTime() - new Date(a.updatedAt).getTime())
    return delay(list, 60)
  }
  const query: Record<string, string> = {}
  if (params?.pipelineMode && params.pipelineMode !== 'all') query.pipelineMode = params.pipelineMode
  if (params?.workId) query.workId = params.workId
  if (params?.keyword?.trim()) query.keyword = params.keyword.trim()
  return get<Studio3dSceneProject[]>(`${BASE}/projects`, query)
}

export const createStudio3dProject = async (
  payload: Studio3dProjectSavePayload,
): Promise<Studio3dSceneProject> => {
  if (isStudio3dMock()) {
    const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
    const now = new Date().toISOString()
    const created: Studio3dSceneProject = {
      id: `s3d-proj-${Date.now().toString(36)}`,
      name: payload.name.trim(),
      workId: payload.workId ?? null,
      workTitle: payload.workTitle ?? null,
      episodeLabel: payload.episodeLabel?.trim() || null,
      pipelineMode: payload.pipelineMode,
      renderEngine: payload.renderEngine,
      aspectRatio: payload.aspectRatio,
      fps: payload.fps,
      blenderVersion: payload.blenderVersion.trim() || 'Blender 4.2 LTS',
      blendFileName: payload.blendFileName?.trim() || null,
      status: payload.status ?? 'blocking',
      description: payload.description.trim(),
      boundAssets: payload.boundAssets.map((a) => ({ ...a })),
      shots: [],
      createdAt: now,
      updatedAt: now,
    }
    list.unshift(created)
    saveList(PROJECTS_KEY, list)
    return delay(created, 60)
  }
  return post<Studio3dSceneProject>(`${BASE}/projects`, {
    ...payload,
    workId: payload.workId ? Number(payload.workId) : undefined,
  })
}

export const updateStudio3dProject = async (
  id: string,
  payload: Studio3dProjectSavePayload,
): Promise<Studio3dSceneProject> => {
  if (isStudio3dMock()) {
    const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
    const target = list.find((p) => p.id === id)
    if (!target) throw new Error('3D 场景工程不存在')
    Object.assign(target, {
      ...payload,
      name: payload.name.trim(),
      description: payload.description.trim(),
      boundAssets: payload.boundAssets.map((a) => ({ ...a })),
      updatedAt: new Date().toISOString(),
    })
    saveList(PROJECTS_KEY, list)
    return delay({ ...target }, 60)
  }
  return put<Studio3dSceneProject>(`${BASE}/projects/${id}`, {
    ...payload,
    workId: payload.workId ? Number(payload.workId) : undefined,
  })
}

export const deleteStudio3dProject = async (id: string): Promise<void> => {
  if (isStudio3dMock()) {
    const list = loadList(PROJECTS_KEY, SEED_PROJECTS).filter((p) => p.id !== id)
    saveList(PROJECTS_KEY, list)
    await delay(null, 50)
    return
  }
  await del<void>(`${BASE}/projects/${id}`)
}

export const uploadStudio3dBlendFile = async (
  projectId: string,
  file: File,
): Promise<Studio3dSceneProject> => {
  if (isStudio3dMock()) {
    const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
    const target = list.find((p) => p.id === projectId)
    if (!target) throw new Error('3D 场景工程不存在')
    target.blendFileName = file.name
    target.blendFileSize = file.size
    target.blendFileUrl = URL.createObjectURL(file)
    target.updatedAt = new Date().toISOString()
    saveList(PROJECTS_KEY, list)
    return delay({ ...target }, 80)
  }
  const form = new FormData()
  form.append('file', file)
  return post<Studio3dSceneProject>(`${BASE}/projects/${projectId}/blend`, form)
}

export const addStudio3dShot = async (
  projectId: string,
  payload: Studio3dShotSavePayload,
): Promise<Studio3dSceneProject> => {
  if (isStudio3dMock()) {
    const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
    const target = list.find((p) => p.id === projectId)
    if (!target) throw new Error('3D 场景工程不存在')
    const shot: Studio3dShot = {
      id: `shot-${Date.now().toString(36)}`,
      shotNo: payload.shotNo?.trim() || `S${String(target.shots.length + 1).padStart(2, '0')}`,
      title: payload.title.trim(),
      startFrame: payload.startFrame,
      endFrame: Math.max(payload.startFrame + 1, payload.endFrame),
      cameraMove: payload.cameraMove?.trim() || '固定机位',
      motionNote: payload.motionNote?.trim() || null,
      linkedEpisodeId: payload.linkedEpisodeId ? String(payload.linkedEpisodeId) : null,
      linkedShotId: payload.linkedShotId ? String(payload.linkedShotId) : null,
      status: payload.status ?? 'draft',
    }
    target.shots.push(shot)
    target.updatedAt = new Date().toISOString()
    saveList(PROJECTS_KEY, list)
    return delay({ ...target }, 60)
  }
  return post<Studio3dSceneProject>(`${BASE}/projects/${projectId}/shots`, {
    ...payload,
    linkedEpisodeId: payload.linkedEpisodeId ? Number(payload.linkedEpisodeId) : undefined,
    linkedShotId: payload.linkedShotId ? Number(payload.linkedShotId) : undefined,
  })
}

export const updateStudio3dShot = async (
  projectId: string,
  shotId: string,
  payload: Studio3dShotSavePayload,
): Promise<Studio3dSceneProject> => {
  if (isStudio3dMock()) {
    const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
    const target = list.find((p) => p.id === projectId)
    const shot = target?.shots.find((s) => s.id === shotId)
    if (!target || !shot) throw new Error('3D 镜头不存在')
    Object.assign(shot, {
      ...payload,
      linkedEpisodeId: payload.linkedEpisodeId ? String(payload.linkedEpisodeId) : null,
      linkedShotId: payload.linkedShotId ? String(payload.linkedShotId) : null,
    })
    target.updatedAt = new Date().toISOString()
    saveList(PROJECTS_KEY, list)
    return delay({ ...target }, 60)
  }
  return put<Studio3dSceneProject>(`${BASE}/projects/${projectId}/shots/${shotId}`, {
    ...payload,
    linkedEpisodeId: payload.linkedEpisodeId ? Number(payload.linkedEpisodeId) : undefined,
    linkedShotId: payload.linkedShotId ? Number(payload.linkedShotId) : undefined,
  })
}

export const deleteStudio3dShot = async (
  projectId: string,
  shotId: string,
): Promise<Studio3dSceneProject> => {
  if (isStudio3dMock()) {
    const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
    const target = list.find((p) => p.id === projectId)
    if (!target) throw new Error('3D 场景工程不存在')
    target.shots = target.shots.filter((s) => s.id !== shotId)
    target.updatedAt = new Date().toISOString()
    saveList(PROJECTS_KEY, list)
    return delay({ ...target }, 50)
  }
  return del<Studio3dSceneProject>(`${BASE}/projects/${projectId}/shots/${shotId}`)
}

export const fetchStudio3dRenderJobs = async (params?: {
  pipelineMode?: string
  status?: string
  projectId?: string
}): Promise<Studio3dRenderJob[]> => {
  if (isStudio3dMock()) {
    const list = loadList(RENDERS_KEY, SEED_RENDERS)
    list.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
    return delay(list, 60)
  }
  const query: Record<string, string> = {}
  if (params?.pipelineMode && params.pipelineMode !== 'all') query.pipelineMode = params.pipelineMode
  if (params?.status && params.status !== 'all') query.status = params.status
  if (params?.projectId) query.projectId = params.projectId
  return get<Studio3dRenderJob[]>(`${BASE}/renders`, query)
}

export const createStudio3dRenderJob = async (
  payload: Studio3dRenderCreatePayload,
): Promise<Studio3dRenderJob> => {
  if (isStudio3dMock()) {
    const list = loadList(RENDERS_KEY, SEED_RENDERS)
    const now = new Date().toISOString()
    const safeSlug = (payload.shotLabel || 'shot').replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 12) || 'shot'
    const outputs: Studio3dRenderJob['outputs'] =
      payload.pipelineMode === 'depth_ai_restyle'
        ? [
            { label: '灰模预演视频', kind: 'previs_video', fileName: `${safeSlug}_preview.mp4` },
            { label: 'Depth 深度视频', kind: 'depth_video', fileName: `${safeSlug}_depth.mp4` },
            { label: '首帧深度图', kind: 'depth_frame0', fileName: `${safeSlug}_frame0_depth.png` },
          ]
        : [{ label: '3D 直出成片', kind: 'final_video', fileName: `${safeSlug}_final.mp4` }]

    const job: Studio3dRenderJob = {
      id: `rjob-${Date.now().toString(36)}`,
      projectId: payload.projectId,
      projectName: payload.projectName || '3D 工程',
      shotId: payload.shotId ?? null,
      shotLabel: payload.shotLabel || '整工程渲染序列',
      workId: payload.workId ?? null,
      workTitle: payload.workTitle ?? null,
      pipelineMode: payload.pipelineMode,
      renderEngine: payload.renderEngine,
      resolution: payload.resolution.replace('×', 'x'),
      fps: payload.fps,
      samples: payload.samples,
      status: 'queued',
      progress: 0,
      outputs,
      createdAt: now,
      updatedAt: now,
    }
    list.unshift(job)
    saveList(RENDERS_KEY, list)
    return delay(job, 60)
  }
  return post<Studio3dRenderJob>(`${BASE}/renders`, {
    projectId: Number(payload.projectId),
    shotId: payload.shotId ? Number(payload.shotId) : undefined,
    shotLabel: payload.shotLabel,
    pipelineMode: payload.pipelineMode,
    renderEngine: payload.renderEngine,
    resolution: payload.resolution.replace('×', 'x'),
    fps: payload.fps,
    samples: payload.samples,
  })
}

export const updateStudio3dRenderJobStatus = async (
  id: string,
  status: Studio3dRenderStatus,
  progress: number,
  errorMessage?: string,
): Promise<Studio3dRenderJob> => {
  if (isStudio3dMock()) {
    const list = loadList(RENDERS_KEY, SEED_RENDERS)
    const target = list.find((j) => j.id === id)
    if (!target) throw new Error('渲染任务不存在')
    target.status = status
    target.progress = progress
    target.errorMessage = errorMessage ?? null
    target.updatedAt = new Date().toISOString()
    saveList(RENDERS_KEY, list)
    return delay({ ...target }, 50)
  }
  return put<Studio3dRenderJob>(`${BASE}/renders/${id}/status`, {
    status,
    progress,
    errorMessage,
  })
}

export const uploadStudio3dRenderOutput = async (
  jobId: string,
  kind: Studio3dOutputKind,
  file: File,
  markSucceeded = false,
): Promise<Studio3dRenderJob> => {
  if (isStudio3dMock()) {
    const list = loadList(RENDERS_KEY, SEED_RENDERS)
    const target = list.find((j) => j.id === jobId)
    if (!target) throw new Error('渲染任务不存在')
    const url = URL.createObjectURL(file)
    let item = target.outputs.find((o) => o.kind === kind)
    if (!item) {
      item = { label: OUTPUT_KIND_META[kind].label, kind, fileName: file.name }
      target.outputs.push(item)
    }
    item.fileName = file.name
    item.url = url
    item.fileSize = file.size
    item.uploadedAt = new Date().toISOString()
    if (markSucceeded || target.outputs.every((o) => Boolean(o.url))) {
      target.status = 'succeeded'
      target.progress = 100
    } else {
      target.status = 'running'
      target.progress = Math.max(target.progress, 60)
    }
    target.updatedAt = new Date().toISOString()
    saveList(RENDERS_KEY, list)
    return delay({ ...target }, 80)
  }
  const form = new FormData()
  form.append('kind', kind)
  form.append('file', file)
  form.append('markSucceeded', markSucceeded ? 'true' : 'false')
  return post<Studio3dRenderJob>(`${BASE}/renders/${jobId}/outputs/upload`, form)
}

export const pushStudio3dOutputsToStoryboard = async (
  jobId: string,
  payload: Studio3dPushToStoryboardPayload,
): Promise<Studio3dPushReceipt> => {
  if (isStudio3dMock()) {
    throw new Error('请关闭「无后端 Mock」开关后将 3D 渲染产物回写到真实作品分镜')
  }
  return post<Studio3dPushReceipt>(`${BASE}/renders/${jobId}/push-to-storyboard`, {
    workId: Number(payload.workId),
    episodeId: Number(payload.episodeId),
    shotId: Number(payload.shotId),
    outputKinds: payload.outputKinds,
    select: payload.select ?? true,
    note: payload.note?.trim() || undefined,
  })
}

export const deleteStudio3dRenderJob = async (id: string): Promise<void> => {
  if (isStudio3dMock()) {
    const list = loadList(RENDERS_KEY, SEED_RENDERS).filter((j) => j.id !== id)
    saveList(RENDERS_KEY, list)
    await delay(null, 50)
    return
  }
  await del<void>(`${BASE}/renders/${id}`)
}
