import type { EntityId } from './work'
import type { DramaAspectRatio } from './casting'

/**
 * 短剧分镜台（Storyboard）类型定义：
 * 打通「小说章节原文段落 ↔ 时间线剧情节点 ↔ 视觉定妆多图资产 ↔ 生视频任务单」。
 */

/** 短剧剧情节拍类型 */
export type PlotBeatType =
  | 'hook'
  | 'setup'
  | 'conflict'
  | 'twist'
  | 'climax'
  | 'cliffhanger'

export const PLOT_BEAT_LABEL: Record<PlotBeatType, string> = {
  hook: '黄金钩子',
  setup: '铺垫',
  conflict: '冲突升级',
  twist: '反转',
  climax: '高潮爆发',
  cliffhanger: '集尾卡点',
}

/** 景别 */
export type ShotSize =
  | 'extreme_closeup'
  | 'closeup'
  | 'medium_close'
  | 'medium'
  | 'full'
  | 'wide'

export const SHOT_SIZE_LABEL: Record<ShotSize, string> = {
  extreme_closeup: '大特写',
  closeup: '特写',
  medium_close: '近景',
  medium: '中景',
  full: '全景',
  wide: '大远景',
}

/** 运镜方式 */
export type CameraMove =
  | 'static'
  | 'push_in'
  | 'pull_out'
  | 'pan'
  | 'follow'
  | 'orbit'
  | 'handheld'

export const CAMERA_MOVE_LABEL: Record<CameraMove, string> = {
  static: '固定',
  push_in: '缓推 / 急推',
  pull_out: '拉远',
  pan: '横摇 / 纵摇',
  follow: '跟拍',
  orbit: '环绕',
  handheld: '手持微晃',
}

/** 机位角度 */
export type CameraAngle = 'eye' | 'low' | 'high' | 'ots' | 'dutch'

export const CAMERA_ANGLE_LABEL: Record<CameraAngle, string> = {
  eye: '平视',
  low: '仰拍',
  high: '俯拍',
  ots: '过肩（OTS）',
  dutch: '倾斜构图',
}

/** 镜间连续性 / 剪辑续接方式 */
export type ShotContinuity =
  | 'cut'
  | 'carry_tail'
  | 'shot_reverse'
  | 'j_cut'
  | 'l_cut'

export const CONTINUITY_LABEL: Record<ShotContinuity, string> = {
  cut: '硬切（Cut）',
  carry_tail: '首尾帧接力',
  shot_reverse: '正反打',
  j_cut: '声先画后（J-Cut）',
  l_cut: '画先声后（L-Cut）',
}

/** 声音与口型驱动模式（编导控成本核心字段） */
export type VoiceMode = 'lipsync' | 'vo' | 'os' | 'silent'

export const VOICE_MODE_LABEL: Record<VoiceMode, string> = {
  lipsync: '实拍对口型',
  vo: '画外音 VO',
  os: '内心独白 OS',
  silent: '纯画面无对白',
}

/** 单镜出片状态 */
export type ShotStatus = 'draft' | 'keyframe_ready' | 'video_ready' | 'approved'

export const SHOT_STATUS_LABEL: Record<ShotStatus, string> = {
  draft: '脚本草稿',
  keyframe_ready: '首帧就绪',
  video_ready: '视频已出',
  approved: '已定稿',
}

/** 镜头绑定的角色及其具体定妆造型组 */
export interface ShotCharacterBinding {
  characterId: EntityId
  groupId?: string | null
}

/** 抽卡版本素材槽位类型（兼容首帧、尾帧、3D 预演/深度图与最终视频） */
export type ShotTakeKind =
  | 'keyframe'
  | 'end_frame'
  | 'previs_video'
  | 'depth_video'
  | 'depth_frame0'
  | 'pose_video'
  | 'video'

export const SHOT_TAKE_KIND_LABEL: Record<ShotTakeKind, string> = {
  keyframe: '首帧',
  end_frame: '尾帧',
  previs_video: '3D 灰模预演',
  depth_video: 'Depth 深度视频',
  depth_frame0: '首帧深度图',
  pose_video: '骨骼动作视频',
  video: '成片视频',
}

export const SHOT_TAKE_KIND_TAG_TYPE: Record<
  ShotTakeKind,
  'primary' | 'success' | 'warning' | 'info'
> = {
  keyframe: 'info',
  end_frame: 'warning',
  previs_video: 'warning',
  depth_video: 'primary',
  depth_frame0: 'primary',
  pose_video: 'info',
  video: 'success',
}

/** 抽卡版本池条目（单镜可存多版首帧/3D预演/深度图/视频，按槽位独立选中入片） */
export interface ShotTake {
  id: string
  label: string
  kind: ShotTakeKind
  imageUrl: string
  videoUrl?: string | null
  model?: string | null
  seed?: string | null
  note?: string | null
  selected: boolean
  createTime?: string | null
}

/** 单镜视频生成模式 */
export type VideoGenMode = 'i2v' | 'first_last_frame' | 'v2v_depth_control'

export const VIDEO_GEN_MODE_LABEL: Record<VideoGenMode, string> = {
  i2v: '纯首帧 I2V',
  first_last_frame: '首尾帧控速',
  v2v_depth_control: '3D 深度图强控',
}

/** 运动速度档位 */
export type MotionSpeed = 'very_slow' | 'slow' | 'normal'

export const MOTION_SPEED_LABEL: Record<MotionSpeed, string> = {
  very_slow: '极慢（最稳）',
  slow: '慢速（推荐）',
  normal: '正常',
}

/** 视频提示词语言路由 */
export type VideoPromptLang = 'auto' | 'zh' | 'en'

export const VIDEO_PROMPT_LANG_LABEL: Record<VideoPromptLang, string> = {
  auto: '自动（欧美角色切英文）',
  zh: '中文',
  en: 'English（防欧变亚）',
}

/** 单镜生视频结构化控速与防漂移配置（M1） */
export interface ShotVideoConfig {
  mode: VideoGenMode
  speed: MotionSpeed
  /** 运动幅度 0.1~1.0（越低越稳） */
  motionStrength: number
  /** 原图忠实度 0.1~1.0（越高越贴首帧） */
  imageFidelity: number
  promptLang: VideoPromptLang
  /** 极短身份/空间物理锁词，如 "the same European man" / "车轮始终紧贴轨道上方" */
  stabilityAnchor?: string | null
  /** 是否自动透传角色定妆正脸图作为主体参考 */
  attachCastingRefs?: boolean
}

export const DEFAULT_SHOT_VIDEO_CONFIG: ShotVideoConfig = {
  mode: 'i2v',
  speed: 'slow',
  motionStrength: 0.35,
  imageFidelity: 0.85,
  promptLang: 'auto',
  stabilityAnchor: null,
  attachCastingRefs: true,
}

/** 单个分镜镜头 */
export interface StoryboardShot {
  id: string
  sortOrder: number
  /** 时长（秒），建议 2~10s */
  durationSec: number
  shotSize: ShotSize
  cameraMove: CameraMove
  cameraAngle: CameraAngle
  continuity: ShotContinuity
  /** 转场或轴线提醒 */
  transitionNote?: string | null

  /** 小说原文锚点 */
  sourceChapterId?: EntityId | null
  /** 对应章节正文第几段（1-indexed） */
  sourceParagraphs: number[]
  /** 原文摘录快照 */
  sourceQuote?: string | null

  /** 剧情走势坐标 */
  timelineEventId?: EntityId | null
  beatType: PlotBeatType
  /** 情绪/冲突张力值（1~5） */
  tension: 1 | 2 | 3 | 4 | 5

  /** 视觉资产绑定（人物+造型组 / 场景+时段组 / 道具） */
  characterBindings: ShotCharacterBinding[]
  locationId?: EntityId | null
  locationGroupId?: string | null
  itemIds: EntityId[]

  /** 视听脚本 */
  visualAction: string
  dialogue?: string | null
  speakerId?: EntityId | null
  voiceMode: VoiceMode
  sfx?: string | null

  /** 首帧生图提示词（融合定妆外貌、场景材质与全剧画风圣经，专用于生成/精修首帧） */
  imagePrompt?: string | null
  /** 生视频提示词（I2V 动静分离，仅描述单动作、微物理、运镜与防变形护栏） */
  videoPrompt?: string | null
  /** 生视频结构化控速与防漂移配置 */
  videoConfig?: ShotVideoConfig | null
  status: ShotStatus
  /** 多版本抽卡池 */
  takes: ShotTake[]
  updateTime?: string | null
}

/** 分镜集（对应短剧第 N 集） */
export interface StoryboardEpisode {
  id: string
  workId: EntityId
  episodeNo: number
  title: string
  /** 改编自哪几章小说 */
  chapterIds: EntityId[]
  /** 本集推进的时间线事件 ID */
  timelineEventIds: EntityId[]
  aspectRatio: DramaAspectRatio
  /** 目标集长（秒），竖屏短剧常用 60~90s */
  targetDurationSec: number
  /** 短剧三段骨架：开篇钩子 / 本集爆点 / 集尾卡点 */
  hook?: string | null
  climax?: string | null
  cliffhanger?: string | null
  /** 已上传或绑定的整集成片 MP4 直链 */
  finalVideoUrl?: string | null
  /** 整集成片总时长（秒） */
  finalVideoDurationSec?: number | null
  /** 整集成片最近更新时间 */
  finalVideoUpdatedAt?: string | null
  shots: StoryboardShot[]
  /** 本集镜头总数（精简首屏模式下未展开 shots 时也可展示统计） */
  shotCount?: number
  /** 本集累计总时长（秒，精简首屏模式下由后端直接聚合返回） */
  totalDurationSec?: number
  /** 本集镜头明细是否已加载完成（false 表示待按需加载） */
  shotsLoaded?: boolean
  updateTime?: string | null
}

/** 创建/更新分镜集请求 */
export interface EpisodeSaveRequest {
  episodeNo: number
  title: string
  chapterIds: EntityId[]
  timelineEventIds: EntityId[]
  aspectRatio: DramaAspectRatio
  targetDurationSec: number
  hook?: string
  climax?: string
  cliffhanger?: string
}

/** 编导节奏体检单条结果 */
export interface PacingCheckItem {
  id: string
  level: 'ok' | 'warn' | 'error'
  title: string
  detail: string
}
