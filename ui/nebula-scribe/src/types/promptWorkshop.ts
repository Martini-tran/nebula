/**
 * 提示词工坊类型定义与中文标签字典
 */

export type PromptStage =
  | 'writing'
  | 'casting'
  | 'storyboard'
  | 'video'
  | 'review'
  | 'cover'
  | 'memory'
  | 'general'

export type PromptStyle =
  | 'general'
  | 'cinematic_ancient'
  | 'modern_urban'
  | 'cyber_noir'
  | 'anime'
  | 'realistic'

export type PromptModelFamily =
  | 'general'
  | 'llm'
  | 'gemini_image'
  | 'flux'
  | 'kling'
  | 'seedance'

export type PromptFeedbackType = 'adopted' | 'rejected' | 'refine_issue' | 'manual_note'

export type PromptIssueTag =
  | 'hands_anatomy'
  | 'face_consistency'
  | 'lighting'
  | 'composition'
  | 'text_artifact'
  | 'style_drift'
  | 'other'

export interface PromptVariableSpec {
  name: string
  type?: string
  required?: boolean
  description?: string
}

export interface PromptVersionItem {
  id: string | null
  promptCode: string
  versionNo: number
  name: string
  role: string
  content: string
  negativePrompt?: string | null
  variables: PromptVariableSpec[]
  remark?: string | null
  changeLog?: string | null
  origin: string
  status: 'draft' | 'active' | 'archived'
  createTime?: string | null
}

export interface PromptFeedbackItem {
  id: string
  promptCode: string
  versionNo?: number | null
  feedbackType: PromptFeedbackType
  issueTag?: string | null
  feedbackText?: string | null
  workId?: string | null
  createTime?: string | null
}

export interface PromptWorkshopItem {
  id: string | null
  promptCode: string
  name: string
  role: string
  content: string
  negativePrompt: string
  variables: PromptVariableSpec[]
  remark: string
  source: 'database' | 'builtin'
  stage: PromptStage
  style: PromptStyle
  modelFamily: PromptModelFamily
  scope: string
  workId?: string | null
  tags: string[]
  status: 'draft' | 'active' | 'archived'
  activeVersion: number
  latestDraftVersion?: number | null
  versionCount: number
  adoptedCount: number
  rejectedCount: number
  refineCount: number
  adoptionRate?: number | null
  healthStatus: 'healthy' | 'attention' | 'unrated'
  updateTime?: string | null
  versions?: PromptVersionItem[]
  feedbacks?: PromptFeedbackItem[]
  issueTagCounts?: Record<string, number>
}

export interface PromptWorkshopStats {
  total: number
  filtered: number
  attentionCount: number
  draftCount: number
  byStage: Record<string, number>
}

export interface PromptWorkshopListResponse {
  items: PromptWorkshopItem[]
  stats: PromptWorkshopStats
}

export interface PromptWorkshopSavePayload {
  promptCode: string
  name?: string
  role?: string
  content: string
  negativePrompt?: string
  variables?: PromptVariableSpec[]
  remark?: string
  stage?: string
  style?: string
  modelFamily?: string
  tags?: string[]
  status?: string
  changeLog?: string
  origin?: string
  saveAsDraft?: boolean
}

export interface PromptFeedbackPayload {
  feedbackType: PromptFeedbackType
  versionNo?: number
  issueTag?: string
  feedbackText?: string
  workId?: string | number
}

export interface PromptOptimizePayload {
  goal?: string
  extraGuidance?: string
  autoClassify?: boolean
}

export interface PromptDistillPayload {
  rawPrompt: string
  instruction?: string
  targetPromptCode?: string
  targetName?: string
  stage?: string
  style?: string
  modelFamily?: string
  saveAsDraft?: boolean
}

export interface PromptDistillResult {
  promptCode: string
  name: string
  role: string
  stage: PromptStage
  style: PromptStyle
  modelFamily: PromptModelFamily
  content: string
  negativePrompt: string
  variables: PromptVariableSpec[]
  tags: string[]
  remark: string
  usedAi: boolean
  saved?: PromptWorkshopItem
}

export const PROMPT_STAGE_LABEL: Record<PromptStage, string> = {
  casting: '视觉定妆',
  storyboard: '分镜拆镜/首帧',
  video: '图生视频运镜',
  cover: '封面宣发',
  writing: '小说写作',
  memory: '记忆提炼',
  review: '审图防吃书',
  general: '通用模板',
}

export const PROMPT_STYLE_LABEL: Record<PromptStyle, string> = {
  general: '通用画风',
  cinematic_ancient: '古风电影',
  modern_urban: '现代都市',
  cyber_noir: '赛博悬疑',
  anime: '国漫二次元',
  realistic: '真人写实',
}

export const PROMPT_MODEL_LABEL: Record<PromptModelFamily, string> = {
  general: '通用模型',
  llm: '大语言模型 (LLM)',
  gemini_image: 'Gemini / Rova 生图',
  flux: 'Flux 生图',
  kling: '可灵 (Kling) 视频',
  seedance: '即梦 (Seedance) 视频',
}

export const PROMPT_ISSUE_TAG_LABEL: Record<PromptIssueTag, string> = {
  hands_anatomy: '手部/手指畸变',
  face_consistency: '面部跑脸/神态',
  lighting: '光影/曝光问题',
  composition: '构图/景别比例',
  text_artifact: '多余文字/水印',
  style_drift: '画风质感漂移',
  other: '其他问题',
}

export const PROMPT_FEEDBACK_TYPE_LABEL: Record<PromptFeedbackType, string> = {
  adopted: '采纳选定',
  rejected: '淘汰重抽',
  refine_issue: '精修缺陷',
  manual_note: '评审笔记',
}

export const PROMPT_ORIGIN_LABEL: Record<string, string> = {
  manual: '人工编辑',
  mcp: 'MCP 写入',
  ai_optimize: 'AI 自动优化',
  rollback: '版本回滚',
  distill: '好词提炼',
  builtin: '系统内置',
}
