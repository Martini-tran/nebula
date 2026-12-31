import { delay } from './mock'
import type {
  Studio3dProjectSavePayload,
  Studio3dRenderCreatePayload,
  Studio3dRenderJob,
  Studio3dRenderStatus,
  Studio3dSceneProject,
  Studio3dShot,
} from '../types/studio3d'

/**
 * 3D 制片工坊前端持久化层（后续对接 PostgreSQL 后端 /scribe/studio3d/**）
 */
const PROJECTS_KEY = 'nebula-scribe:studio3d-projects:v1'
const RENDERS_KEY = 'nebula-scribe:studio3d-renders:v1'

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
    shotId: 'shot-tram-01',
    shotLabel: 'S01 · 高架弯道俯拍入镜',
    workId: '1',
    workTitle: '演示作品 · 雾都纪事',
    pipelineMode: 'depth_ai_restyle',
    renderEngine: 'workbench_depth',
    resolution: '720×1280',
    fps: 16,
    samples: 16,
    status: 'succeeded',
    progress: 100,
    outputs: [
      { label: '灰模预演视频', kind: 'previs_video', fileName: 'shot_S01_preview.mp4' },
      { label: 'Depth 深度视频', kind: 'depth_video', fileName: 'shot_S01_depth.mp4' },
      { label: '首帧深度图', kind: 'depth_frame0', fileName: 'shot_S01_frame0_depth.png' },
    ],
    createdAt: '2026-12-31T09:10:00.000Z',
    updatedAt: '2026-12-31T09:12:30.000Z',
  },
  {
    id: 'rjob-102',
    projectId: 's3d-proj-courtyard',
    projectName: '烟雨江南庭院 · 3D 直出古风番剧',
    shotId: 'shot-cy-01',
    shotLabel: 'S01 · 长廊缓推背影转身',
    workId: '1',
    workTitle: '演示作品 · 雾都纪事',
    pipelineMode: 'blender_direct',
    renderEngine: 'eevee_next',
    resolution: '1920×1080',
    fps: 24,
    samples: 64,
    status: 'running',
    progress: 68,
    outputs: [
      { label: '3D 直出成片', kind: 'final_video', fileName: 'ep02_S01_eevee_final.mp4' },
    ],
    createdAt: '2026-12-31T10:55:00.000Z',
    updatedAt: '2026-12-31T11:02:00.000Z',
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

export const fetchStudio3dProjects = async (): Promise<Studio3dSceneProject[]> => {
  const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
  list.sort((a, b) => new Date(b.updatedAt).getTime() - new Date(a.updatedAt).getTime())
  return delay(list, 80)
}

export const createStudio3dProject = async (
  payload: Studio3dProjectSavePayload,
): Promise<Studio3dSceneProject> => {
  const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
  const now = new Date().toISOString()
  const created: Studio3dSceneProject = {
    id: `s3d-proj-${Date.now().toString(36)}`,
    name: payload.name.trim(),
    workId: payload.workId,
    workTitle: payload.workTitle,
    episodeLabel: payload.episodeLabel?.trim() || undefined,
    pipelineMode: payload.pipelineMode,
    renderEngine: payload.renderEngine,
    aspectRatio: payload.aspectRatio,
    fps: payload.fps,
    blenderVersion: payload.blenderVersion.trim() || 'Blender 4.2 LTS',
    blendFileName: payload.blendFileName?.trim() || undefined,
    status: payload.status ?? 'blocking',
    description: payload.description.trim(),
    boundAssets: payload.boundAssets.map((a) => ({ ...a })),
    shots: [],
    createdAt: now,
    updatedAt: now,
  }
  list.unshift(created)
  saveList(PROJECTS_KEY, list)
  return delay(created, 80)
}

export const updateStudio3dProject = async (
  id: string,
  payload: Partial<Studio3dProjectSavePayload> & { shots?: Studio3dShot[] },
): Promise<Studio3dSceneProject> => {
  const list = loadList(PROJECTS_KEY, SEED_PROJECTS)
  const target = list.find((p) => p.id === id)
  if (!target) throw new Error('3D 场景工程不存在')
  if (payload.name !== undefined) target.name = payload.name.trim()
  if (payload.workId !== undefined) target.workId = payload.workId
  if (payload.workTitle !== undefined) target.workTitle = payload.workTitle
  if (payload.episodeLabel !== undefined) target.episodeLabel = payload.episodeLabel.trim() || undefined
  if (payload.pipelineMode !== undefined) target.pipelineMode = payload.pipelineMode
  if (payload.renderEngine !== undefined) target.renderEngine = payload.renderEngine
  if (payload.aspectRatio !== undefined) target.aspectRatio = payload.aspectRatio
  if (payload.fps !== undefined) target.fps = payload.fps
  if (payload.blenderVersion !== undefined) target.blenderVersion = payload.blenderVersion.trim()
  if (payload.blendFileName !== undefined) target.blendFileName = payload.blendFileName.trim() || undefined
  if (payload.status !== undefined) target.status = payload.status
  if (payload.description !== undefined) target.description = payload.description.trim()
  if (payload.boundAssets !== undefined) target.boundAssets = payload.boundAssets.map((a) => ({ ...a }))
  if (payload.shots !== undefined) target.shots = payload.shots.map((s) => ({ ...s }))
  target.updatedAt = new Date().toISOString()
  saveList(PROJECTS_KEY, list)
  return delay({ ...target }, 80)
}

export const deleteStudio3dProject = async (id: string): Promise<void> => {
  const list = loadList(PROJECTS_KEY, SEED_PROJECTS).filter((p) => p.id !== id)
  saveList(PROJECTS_KEY, list)
  await delay(null, 60)
}

export const fetchStudio3dRenderJobs = async (): Promise<Studio3dRenderJob[]> => {
  const list = loadList(RENDERS_KEY, SEED_RENDERS)
  list.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
  return delay(list, 80)
}

export const createStudio3dRenderJob = async (
  payload: Studio3dRenderCreatePayload,
): Promise<Studio3dRenderJob> => {
  const list = loadList(RENDERS_KEY, SEED_RENDERS)
  const now = new Date().toISOString()
  const safeSlug = payload.shotLabel.replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 12) || 'shot'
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
    projectName: payload.projectName,
    shotId: payload.shotId,
    shotLabel: payload.shotLabel,
    workId: payload.workId,
    workTitle: payload.workTitle,
    pipelineMode: payload.pipelineMode,
    renderEngine: payload.renderEngine,
    resolution: payload.resolution,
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
  return delay(job, 80)
}

export const updateStudio3dRenderJobStatus = async (
  id: string,
  status: Studio3dRenderStatus,
  progress: number,
): Promise<Studio3dRenderJob> => {
  const list = loadList(RENDERS_KEY, SEED_RENDERS)
  const target = list.find((j) => j.id === id)
  if (!target) throw new Error('渲染任务不存在')
  target.status = status
  target.progress = progress
  target.updatedAt = new Date().toISOString()
  saveList(RENDERS_KEY, list)
  return delay({ ...target }, 60)
}

export const deleteStudio3dRenderJob = async (id: string): Promise<void> => {
  const list = loadList(RENDERS_KEY, SEED_RENDERS).filter((j) => j.id !== id)
  saveList(RENDERS_KEY, list)
  await delay(null, 60)
}
