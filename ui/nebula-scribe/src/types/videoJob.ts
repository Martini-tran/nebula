import type { StoryboardShot } from './storyboard'

/** 异步视频 / 3D Depth 重绘任务状态 */
export type VideoJobStatus =
  | 'PENDING'
  | 'SUBMITTED'
  | 'RUNNING'
  | 'UPLOADING'
  | 'SUCCEEDED'
  | 'FAILED'

/** 标准化 ComfyUI 工作流模板编码 */
export type VideoWorkflowCode =
  | 'wf_v2v_depth_ref'
  | 'wf_i2v_first_last'
  | 'wf_depth_keyframe'

/** 视频提供商编码 */
export type VideoProviderCode = 'comfyui' | 'workflow_export'

export interface VideoProviderInfo {
  code: string
  displayName: string
  available: boolean
  capabilities: string[]
}

export interface VideoWorkflowInfo {
  code: VideoWorkflowCode
  label: string
  mode: string
  outputMediaKind: 'video' | 'image'
  requiredInputs: string[]
  description: string
}

export interface VideoCapabilitiesResponse {
  providers: VideoProviderInfo[]
  workflows: VideoWorkflowInfo[]
}

/** M2：基于首帧单步图生图生成一致尾帧请求 */
export interface ShotEndFrameGeneratePayload {
  deltaPrompt: string
  sourceKeyframeUrl?: string
  aspectRatio?: string
  attachCastingRefs?: boolean
  select?: boolean
  note?: string
}

/** M2：一致尾帧生成回执 */
export interface ShotEndFrameGenerateResult {
  shot: StoryboardShot
  imageUrl: string
  takeId: string
  sourceKeyframeUrl: string
  castingRefCount: number
  mode?: string
  costMs: number
}

/** M4：提交异步视频生成 / 3D Depth AI 重绘任务请求 */
export interface VideoJobSubmitPayload {
  workId: string
  episodeId: string
  shotId: string
  studio3dJobId?: string
  providerCode?: VideoProviderCode | string
  workflowCode?: VideoWorkflowCode
  mode?: string
  prompt?: string
  negativePrompt?: string
  startFrameUrl?: string
  endFrameUrl?: string
  depthVideoUrl?: string
  depthFrame0Url?: string
  attachCastingRefs?: boolean
  fps?: number
  durationSec?: number
  steps?: number
  cfg?: number
  motionStrength?: number
  imageFidelity?: number
  seed?: number
  providerBaseUrl?: string
  providerApiKey?: string
}

/** M4：异步视频生成任务视图 */
export interface VideoJob {
  id: string
  workId?: string | null
  episodeId?: string | null
  shotId?: string | null
  studio3dJobId?: string | null
  providerCode: string
  workflowCode: VideoWorkflowCode | string
  mode: string
  externalTaskId?: string | null
  status: VideoJobStatus
  progress: number
  resultUrl?: string | null
  resultTakeId?: string | null
  errorMessage?: string | null
  costMs?: number | null
  requestSnapshot?: Record<string, unknown>
  compiledWorkflowJson?: string | null
  createdAt?: string
  updatedAt?: string
}

export const VIDEO_JOB_STATUS_LABEL: Record<VideoJobStatus, string> = {
  PENDING: '待执行 / 待回传',
  SUBMITTED: '已提交队列',
  RUNNING: 'GPU 推理中',
  UPLOADING: '归档 MinIO 中',
  SUCCEEDED: '已入库分镜',
  FAILED: '执行失败',
}

export const VIDEO_JOB_STATUS_TAG: Record<
  VideoJobStatus,
  'info' | 'warning' | 'primary' | 'success' | 'danger'
> = {
  PENDING: 'info',
  SUBMITTED: 'warning',
  RUNNING: 'primary',
  UPLOADING: 'primary',
  SUCCEEDED: 'success',
  FAILED: 'danger',
}

export const VIDEO_WORKFLOW_LABEL: Record<string, string> = {
  wf_v2v_depth_ref: '3D Depth 强控 + 锁脸重绘（Wan VACE）',
  wf_i2v_first_last: '首尾帧双锚点控速过渡（Wan FLF2V）',
  wf_depth_keyframe: '3D 首帧深度图对齐生成首帧（Flux Depth）',
}
