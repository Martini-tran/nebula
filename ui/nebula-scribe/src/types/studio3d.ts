import type { EntityId } from './work'
import type { StoryboardShot } from './storyboard'

/** 3D 制片输出线路 */
export type Studio3dPipelineMode = 'blender_direct' | 'depth_ai_restyle'

/** Blender 渲染引擎 */
export type Studio3dRenderEngine = 'eevee_next' | 'cycles' | 'workbench_depth'

/** 3D 工程状态 */
export type Studio3dProjectStatus = 'blocking' | 'ready' | 'rendering' | 'done'

/** 3D 渲染任务状态 */
export type Studio3dRenderStatus = 'queued' | 'running' | 'succeeded' | 'failed'

/** 画幅比例 */
export type Studio3dAspectRatio = '9:16' | '16:9' | '1:1'

/** 渲染产物槽位类型 */
export type Studio3dOutputKind =
  | 'final_video'
  | 'previs_video'
  | 'depth_video'
  | 'depth_frame0'

/** 3D 工程内的单镜配置 */
export interface Studio3dShot {
  id: string
  shotNo: string
  title: string
  startFrame: number
  endFrame: number
  cameraMove: string
  motionNote?: string | null
  /** 可选直连作品分镜集 ID */
  linkedEpisodeId?: string | null
  /** 可选直连作品分镜镜头 ID */
  linkedShotId?: string | null
  /** 是否已导出灰模/深度图或渲染完成 */
  status: 'draft' | 'exported' | 'rendered'
}

/** 3D 工程绑定的模型资产引用（来自 /models 全局 3D 模型库） */
export interface Studio3dBoundAsset {
  assetId: string
  assetName: string
  category: string
  roleNote?: string | null
}

/** 3D 场景与镜头工程 */
export interface Studio3dSceneProject {
  id: string
  name: string
  workId?: EntityId | null
  workTitle?: string | null
  episodeLabel?: string | null
  pipelineMode: Studio3dPipelineMode
  renderEngine: Studio3dRenderEngine
  aspectRatio: Studio3dAspectRatio
  fps: number
  blenderVersion: string
  blendFileName?: string | null
  blendFileUrl?: string | null
  blendFileSize?: number
  status: Studio3dProjectStatus
  description: string
  boundAssets: Studio3dBoundAsset[]
  shots: Studio3dShot[]
  createdAt: string
  updatedAt: string
}

/** 3D 渲染任务单个产物槽位 */
export interface Studio3dRenderOutput {
  label: string
  kind: Studio3dOutputKind
  fileName: string
  url?: string | null
  fileSize?: number | null
  uploadedAt?: string | null
}

/** 3D 渲染与出片任务 */
export interface Studio3dRenderJob {
  id: string
  projectId: string
  projectName: string
  blendFileName?: string | null
  blendFileUrl?: string | null
  aspectRatio?: Studio3dAspectRatio
  shotId?: string | null
  shotNo?: string | null
  shotLabel: string
  startFrame?: number | null
  endFrame?: number | null
  linkedEpisodeId?: string | null
  linkedShotId?: string | null
  workId?: EntityId | null
  workTitle?: string | null
  pipelineMode: Studio3dPipelineMode
  renderEngine: Studio3dRenderEngine
  resolution: string
  fps: number
  samples: number
  status: Studio3dRenderStatus
  progress: number
  /** 输出产物清单（如 preview.mp4 / depth.mp4 / frame0_depth.png / final.mp4） */
  outputs: Studio3dRenderOutput[]
  errorMessage?: string | null
  pushedEpisodeId?: string | null
  pushedShotId?: string | null
  pushedAt?: string | null
  createdAt: string
  updatedAt: string
}

export interface Studio3dProjectSavePayload {
  name: string
  workId?: EntityId
  workTitle?: string
  episodeLabel?: string
  pipelineMode: Studio3dPipelineMode
  renderEngine: Studio3dRenderEngine
  aspectRatio: Studio3dAspectRatio
  fps: number
  blenderVersion: string
  blendFileName?: string
  status?: Studio3dProjectStatus
  description: string
  boundAssets: Studio3dBoundAsset[]
}

export interface Studio3dShotSavePayload {
  shotNo?: string
  title: string
  startFrame: number
  endFrame: number
  cameraMove?: string
  motionNote?: string
  linkedEpisodeId?: EntityId | null
  linkedShotId?: EntityId | null
  status?: 'draft' | 'exported' | 'rendered'
}

export interface Studio3dRenderCreatePayload {
  projectId: string
  projectName?: string
  shotId?: string
  shotLabel?: string
  workId?: EntityId
  workTitle?: string
  pipelineMode: Studio3dPipelineMode
  renderEngine: Studio3dRenderEngine
  resolution: string
  fps: number
  samples: number
}

export interface Studio3dPushToStoryboardPayload {
  workId: EntityId
  episodeId: EntityId
  shotId: EntityId
  outputKinds?: Studio3dOutputKind[]
  select?: boolean
  note?: string
}

export interface Studio3dPushReceipt {
  job: Studio3dRenderJob
  shot: StoryboardShot
  pushedCount: number
}

export const PIPELINE_MODE_META: Record<
  Studio3dPipelineMode,
  { label: string; shortLabel: string; tagType: 'primary' | 'success'; desc: string }
> = {
  blender_direct: {
    label: 'Blender 3D 直出成片',
    shortLabel: '3D 直出',
    tagType: 'primary',
    desc: '使用精模、材质与灯光在 Blender Eevee/Cycles 直接渲染最终视频，物理与角色 100% 稳定',
  },
  depth_ai_restyle: {
    label: '3D 灰模预演 + AI 重绘',
    shortLabel: 'Depth + AI',
    tagType: 'success',
    desc: '极速搭建语义灰模并导出 Depth 深度图视频，交给 AI 按定妆画风重绘成电影质感',
  },
}

export const RENDER_ENGINE_LABEL: Record<Studio3dRenderEngine, string> = {
  eevee_next: 'Eevee Next（实时高速）',
  cycles: 'Cycles（光线追踪）',
  workbench_depth: 'Workbench + Depth 深度导出',
}

export const PROJECT_STATUS_META: Record<
  Studio3dProjectStatus,
  { label: string; tagType: 'info' | 'warning' | 'primary' | 'success' }
> = {
  blocking: { label: '场景搭建中', tagType: 'info' },
  ready: { label: '待渲染导出', tagType: 'warning' },
  rendering: { label: '渲染队列中', tagType: 'primary' },
  done: { label: '已出片', tagType: 'success' },
}

export const RENDER_STATUS_META: Record<
  Studio3dRenderStatus,
  { label: string; tagType: 'info' | 'primary' | 'success' | 'danger' }
> = {
  queued: { label: '排队中', tagType: 'info' },
  running: { label: '渲染中', tagType: 'primary' },
  succeeded: { label: '已完成', tagType: 'success' },
  failed: { label: '失败', tagType: 'danger' },
}

export const OUTPUT_KIND_META: Record<
  Studio3dOutputKind,
  { label: string; mediaType: 'video' | 'image'; accept: string; slotHint: string }
> = {
  final_video: {
    label: '3D 直出成片',
    mediaType: 'video',
    accept: 'video/mp4,video/webm,video/quicktime,.mp4,.webm,.mov',
    slotHint: '推入分镜「成片视频」槽位',
  },
  previs_video: {
    label: '灰模预演视频',
    mediaType: 'video',
    accept: 'video/mp4,video/webm,video/quicktime,.mp4,.webm,.mov',
    slotHint: '推入分镜「3D 灰模预演」槽位',
  },
  depth_video: {
    label: 'Depth 深度视频',
    mediaType: 'video',
    accept: 'video/mp4,video/webm,video/quicktime,.mp4,.webm,.mov',
    slotHint: '推入分镜「Depth 深度视频」槽位',
  },
  depth_frame0: {
    label: '首帧深度图',
    mediaType: 'image',
    accept: 'image/png,image/jpeg,image/webp,.png,.jpg,.jpeg,.webp',
    slotHint: '推入分镜「首帧深度图」槽位',
  },
}

export const RESOLUTION_PRESETS: Record<Studio3dAspectRatio, string[]> = {
  '9:16': ['720x1280', '1080x1920'],
  '16:9': ['1280x720', '1920x1080'],
  '1:1': ['1024x1024', '1440x1440'],
}
