import { del, get, post } from '../utils/request'
import { delay, useMockFor } from './mock'
import type {
  ShotEndFrameGeneratePayload,
  ShotEndFrameGenerateResult,
  VideoCapabilitiesResponse,
  VideoJob,
  VideoJobSubmitPayload,
} from '../types/videoJob'

/**
 * 统一视频生成、一致尾帧（M2）与 3D Depth AI 重绘（M4）后端接口契约：
 * - GET    /scribe/video/capabilities
 * - POST   /scribe/video/works/{workId}/episodes/{episodeId}/shots/{shotId}/end-frame
 * - GET    /scribe/video/jobs
 * - GET    /scribe/video/jobs/{id}
 * - POST   /scribe/video/jobs
 * - POST   /scribe/video/jobs/{id}/poll
 * - POST   /scribe/video/jobs/{id}/upload-result
 * - DELETE /scribe/video/jobs/{id}
 */
const BASE = '/scribe/video'
const MOCK_JOBS_KEY = 'nebula-scribe:video-jobs-mock:v1'
export const COMFYUI_BASE_URL_STORAGE_KEY = 'nebula-scribe:comfyui-base-url'

const isVideoMock = () => useMockFor('video')

const DEFAULT_CAPABILITIES: VideoCapabilitiesResponse = {
  providers: [
    {
      code: 'comfyui',
      displayName: 'ComfyUI（本机 / 云端 API）',
      available: false,
      capabilities: ['I2V', 'FIRST_LAST_FRAME', 'DEPTH_KEYFRAME', 'V2V_DEPTH_CONTROL', 'SUBJECT_REFERENCE'],
    },
    {
      code: 'workflow_export',
      displayName: '导出 ComfyUI Workflow（本机/RunningHub 手动跑片）',
      available: true,
      capabilities: ['I2V', 'FIRST_LAST_FRAME', 'DEPTH_KEYFRAME', 'V2V_DEPTH_CONTROL', 'SUBJECT_REFERENCE'],
    },
  ],
  workflows: [
    {
      code: 'wf_v2v_depth_ref',
      label: '3D Depth 深度强控 + 锁脸重绘（Wan VACE）',
      mode: 'v2v_depth_control',
      outputMediaKind: 'video',
      requiredInputs: ['startFrameUrl', 'depthVideoUrl', 'castingFaceUrls'],
      description: '以 Blender 深度视频锁定 3D 轨迹，并透传主角定妆正脸防跑脸，杜绝大运镜穿帮。',
    },
    {
      code: 'wf_i2v_first_last',
      label: '首尾帧双锚点控速过渡（Wan FLF2V）',
      mode: 'first_last_frame',
      outputMediaKind: 'video',
      requiredInputs: ['startFrameUrl', 'endFrameUrl'],
      description: '以首帧与一致尾帧双锚点锁死起止构图，适合常规连贯运动镜头。',
    },
    {
      code: 'wf_depth_keyframe',
      label: '3D 首帧深度图对齐生成电影首帧（Flux Depth）',
      mode: 'depth_keyframe',
      outputMediaKind: 'image',
      requiredInputs: ['depthFrame0Url', 'castingFaceUrls'],
      description: '按 Blender 第 1 帧深度图生成像素级边缘对齐的电影级首帧，供后续 Depth 视频重绘使用。',
    },
  ],
}

function loadMockJobs(): VideoJob[] {
  if (typeof window === 'undefined') return []
  try {
    const raw = localStorage.getItem(MOCK_JOBS_KEY)
    if (raw) {
      const parsed = JSON.parse(raw) as VideoJob[]
      if (Array.isArray(parsed)) return parsed
    }
  } catch {
    // ignore
  }
  return []
}

function saveMockJobs(list: VideoJob[]) {
  if (typeof window === 'undefined') return
  try {
    localStorage.setItem(MOCK_JOBS_KEY, JSON.stringify(list))
  } catch {
    // ignore
  }
}

export const readSavedComfyUiBaseUrl = (): string => {
  if (typeof window === 'undefined') return ''
  try {
    return localStorage.getItem(COMFYUI_BASE_URL_STORAGE_KEY) || ''
  } catch {
    return ''
  }
}

export const saveComfyUiBaseUrl = (url: string) => {
  if (typeof window === 'undefined') return
  try {
    const clean = url.trim()
    if (clean) localStorage.setItem(COMFYUI_BASE_URL_STORAGE_KEY, clean)
    else localStorage.removeItem(COMFYUI_BASE_URL_STORAGE_KEY)
  } catch {
    // ignore
  }
}

export const fetchVideoCapabilities = async (): Promise<VideoCapabilitiesResponse> => {
  if (isVideoMock()) {
    return delay(structuredClone(DEFAULT_CAPABILITIES), 60)
  }
  return get<VideoCapabilitiesResponse>(`${BASE}/capabilities`)
}

export const generateShotEndFrame = async (
  workId: string,
  episodeId: string,
  shotId: string,
  payload: ShotEndFrameGeneratePayload,
): Promise<ShotEndFrameGenerateResult> => {
  if (isVideoMock()) {
    throw new Error('请关闭「无后端 Mock」开关后调用站内 AI 图生图生成一致尾帧')
  }
  return post<ShotEndFrameGenerateResult>(
    `${BASE}/works/${workId}/episodes/${episodeId}/shots/${shotId}/end-frame`,
    payload,
  )
}

export const fetchVideoJobs = async (params?: {
  workId?: string
  episodeId?: string
  shotId?: string
  status?: string
}): Promise<VideoJob[]> => {
  if (isVideoMock()) {
    let list = loadMockJobs()
    if (params?.workId) list = list.filter((j) => j.workId === params.workId)
    if (params?.episodeId) list = list.filter((j) => j.episodeId === params.episodeId)
    if (params?.shotId) list = list.filter((j) => j.shotId === params.shotId)
    if (params?.status) list = list.filter((j) => j.status === params.status)
    return delay(list, 50)
  }
  const query: Record<string, string> = {}
  if (params?.workId) query.workId = params.workId
  if (params?.episodeId) query.episodeId = params.episodeId
  if (params?.shotId) query.shotId = params.shotId
  if (params?.status) query.status = params.status
  return get<VideoJob[]>(`${BASE}/jobs`, query)
}

export const getVideoJob = async (id: string): Promise<VideoJob> => {
  if (isVideoMock()) {
    const found = loadMockJobs().find((j) => j.id === id)
    if (!found) throw new Error('视频任务不存在')
    return delay(found, 40)
  }
  return get<VideoJob>(`${BASE}/jobs/${id}`)
}

export const submitVideoJob = async (payload: VideoJobSubmitPayload): Promise<VideoJob> => {
  if (isVideoMock()) {
    const now = new Date().toISOString()
    const id = `vjob-${Date.now().toString(36)}`
    const workflowCode = payload.workflowCode || 'wf_v2v_depth_ref'
    const job: VideoJob = {
      id,
      workId: payload.workId,
      episodeId: payload.episodeId,
      shotId: payload.shotId,
      studio3dJobId: payload.studio3dJobId ?? null,
      providerCode: payload.providerCode || 'workflow_export',
      workflowCode,
      mode: payload.mode || 'v2v_depth_control',
      externalTaskId: `export-${id}`,
      status: 'PENDING',
      progress: 10,
      requestSnapshot: { ...payload, providerApiKey: undefined },
      compiledWorkflowJson: JSON.stringify(
        {
          _mock: true,
          workflowCode,
          prompt: payload.prompt || '',
          fps: payload.fps ?? 16,
        },
        null,
        2,
      ),
      createdAt: now,
      updatedAt: now,
    }
    const list = loadMockJobs()
    list.unshift(job)
    saveMockJobs(list)
    return delay(job, 80)
  }
  return post<VideoJob>(`${BASE}/jobs`, {
    ...payload,
    workId: Number(payload.workId),
    episodeId: Number(payload.episodeId),
    shotId: Number(payload.shotId),
    studio3dJobId: payload.studio3dJobId ? Number(payload.studio3dJobId) : undefined,
  })
}

export const pollVideoJob = async (
  id: string,
  opts?: { providerBaseUrl?: string; providerApiKey?: string },
): Promise<VideoJob> => {
  if (isVideoMock()) {
    const found = loadMockJobs().find((j) => j.id === id)
    if (!found) throw new Error('视频任务不存在')
    return delay(found, 60)
  }
  return post<VideoJob>(`${BASE}/jobs/${id}/poll`, opts ?? {})
}

export const completeVideoJobWithUpload = async (
  id: string,
  file: File,
  note?: string,
): Promise<VideoJob> => {
  if (isVideoMock()) {
    const list = loadMockJobs()
    const target = list.find((j) => j.id === id)
    if (!target) throw new Error('视频任务不存在')
    target.status = 'SUCCEEDED'
    target.progress = 100
    target.resultUrl = URL.createObjectURL(file)
    target.updatedAt = new Date().toISOString()
    saveMockJobs(list)
    return delay({ ...target }, 80)
  }
  const form = new FormData()
  form.append('file', file)
  if (note?.trim()) {
    form.append('note', note.trim())
  }
  return post<VideoJob>(`${BASE}/jobs/${id}/upload-result`, form)
}

export const deleteVideoJob = async (id: string): Promise<void> => {
  if (isVideoMock()) {
    saveMockJobs(loadMockJobs().filter((j) => j.id !== id))
    await delay(null, 40)
    return
  }
  await del<void>(`${BASE}/jobs/${id}`)
}

/** 触发浏览器下载编译后的可执行 ComfyUI Workflow JSON 文件 */
export const downloadCompiledWorkflow = (job: VideoJob) => {
  if (!job.compiledWorkflowJson) return
  let formatted = job.compiledWorkflowJson
  try {
    formatted = JSON.stringify(JSON.parse(job.compiledWorkflowJson), null, 2)
  } catch {
    // keep raw text
  }
  const blob = new Blob([formatted], { type: 'application/json;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `nebula_job_${job.id}_${job.workflowCode || 'workflow'}.json`
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
