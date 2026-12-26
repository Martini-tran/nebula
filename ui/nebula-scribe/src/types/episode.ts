import type { EntityId } from './work'

/**
 * 剧集全生命周期管理 & 多平台发行管理类型定义。
 * 与分镜台（StoryboardEpisode）通过 episodeId 共享同一套剧集实体。
 */

/** 剧集制片阶段 */
export type EpisodeStage =
  | 'planning'
  | 'storyboarding'
  | 'producing'
  | 'editing'
  | 'ready'
  | 'published'

export const EPISODE_STAGE_LABEL: Record<EpisodeStage, string> = {
  planning: '筹备大纲',
  storyboarding: '分镜拆解',
  producing: '视频生成中',
  editing: '剪辑成片',
  ready: '待发布',
  published: '已上线',
}

export const EPISODE_STAGE_ORDER: EpisodeStage[] = [
  'planning',
  'storyboarding',
  'producing',
  'editing',
  'ready',
  'published',
]

/** 商业化 / 解锁策略 */
export type EpisodeAccessType = 'free' | 'ad_unlock' | 'paid'

export const EPISODE_ACCESS_LABEL: Record<EpisodeAccessType, string> = {
  free: '免费引流',
  ad_unlock: '广告解锁',
  paid: '付费卡点',
}

/** 常见短剧发行平台 */
export type PublishPlatform =
  | 'hongguo'
  | 'douyin'
  | 'wechat_channels'
  | 'kuaishou'
  | 'bilibili'
  | 'overseas'

export interface PlatformSpec {
  id: PublishPlatform
  name: string
  shortName: string
  icon: string
  ratioHint: string
  monetizationHint: string
  note: string
}

export const PLATFORM_SPECS: Record<PublishPlatform, PlatformSpec> = {
  hongguo: {
    id: 'hongguo',
    name: '红果短剧',
    shortName: '红果',
    icon: 'lucide:flame',
    ratioHint: '9:16 竖屏',
    monetizationHint: '免费看广告 / 完播分账',
    note: '强依赖黄金 3 秒钩子与连播留存率',
  },
  douyin: {
    id: 'douyin',
    name: '抖音短剧',
    shortName: '抖音',
    icon: 'lucide:music-2',
    ratioHint: '9:16 竖屏',
    monetizationHint: '前 N 集免费 + 付费解锁 / 投流',
    note: '重单集爆点标题、话题标签与付费卡点转化',
  },
  wechat_channels: {
    id: 'wechat_channels',
    name: '微信视频号 / 小程序',
    shortName: '视频号',
    icon: 'lucide:message-circle',
    ratioHint: '9:16 竖屏',
    monetizationHint: '小程序付费 / 社交裂变',
    note: '需注意微短剧备案号与字幕安全区规范',
  },
  kuaishou: {
    id: 'kuaishou',
    name: '快手星芒短剧',
    shortName: '快手',
    icon: 'lucide:zap',
    ratioHint: '9:16 竖屏',
    monetizationHint: '星芒合作 / 付费分账',
    note: '节奏快、冲突直给，注重评论区讨论钩子',
  },
  bilibili: {
    id: 'bilibili',
    name: 'B站 / 漫剧频道',
    shortName: 'B站',
    icon: 'lucide:tv',
    ratioHint: '9:16 或 16:9',
    monetizationHint: '合集连载 / 充电 / 激励',
    note: '适合高品质漫剧与悬疑推理，重视弹幕互动点',
  },
  overseas: {
    id: 'overseas',
    name: '出海平台（TikTok / ReelShort）',
    shortName: '出海',
    icon: 'lucide:globe',
    ratioHint: '9:16 竖屏',
    monetizationHint: '海外订阅 / 单集解锁',
    note: '需准备英文字幕/配音与本地化吸睛标题',
  },
}

export const ALL_PLATFORMS: PublishPlatform[] = [
  'hongguo',
  'douyin',
  'wechat_channels',
  'kuaishou',
  'bilibili',
  'overseas',
]

/** 单集在单个平台上的发布状态 */
export type PlatformReleaseStatus =
  | 'unscheduled'
  | 'reviewing'
  | 'scheduled'
  | 'published'
  | 'rejected'

export const RELEASE_STATUS_LABEL: Record<PlatformReleaseStatus, string> = {
  unscheduled: '未排期',
  reviewing: '审核中',
  scheduled: '已定时',
  published: '已发布',
  rejected: '驳回需改',
}

/** 作品级发行总配置 */
export interface WorkDistributionConfig {
  workId: EntityId
  /** 已启用的目标发行平台 */
  enabledPlatforms: PublishPlatform[]
  /** 发行变现模式说明 */
  monetizationModel: 'free_ad' | 'freemium_paywall' | 'platform_buyout'
  /** 前 N 集免费试看（超过该集号默认建议标为付费卡点） */
  freeEpisodeLimit: number
  /** 微短剧备案号 / 上线登记号（选填） */
  filingNumber?: string | null
  /** 宣发一句话核心卖点 */
  promoTagline?: string | null
  /** 默认通用话题标签 */
  defaultHashtags: string[]
  /** 计划全剧总集数 */
  plannedTotalEpisodes: number
  updateTime?: string | null
}

/** 单集 × 单平台发布记录 */
export interface EpisodePlatformRelease {
  platform: PublishPlatform
  status: PlatformReleaseStatus
  /** 该平台适配的吸睛标题（留空则沿用剧集标题） */
  customTitle?: string | null
  /** 该平台话题标签 */
  hashtags?: string[]
  /** 计划或实际发布时间（YYYY-MM-DD HH:mm） */
  publishAt?: string | null
  /** 已发布线上链接或平台剧集 ID */
  publishUrl?: string | null
  /** 平台审核意见 / 驳回原因 / 投流备注 */
  reviewNote?: string | null
  /** 复盘数据：播放量 */
  views?: number | null
  /** 复盘数据：完播率（%） */
  completionRate?: number | null
  updateTime?: string | null
}

/** 剧集管理与发行扩展元数据（按 episodeId 绑定到 StoryboardEpisode） */
export interface EpisodeDistributionMeta {
  episodeId: string
  workId: EntityId
  stage: EpisodeStage
  accessType: EpisodeAccessType
  /** 计划交付/上线日期 */
  plannedReleaseDate?: string | null
  /** 剧集竖版封面图 URL（9:16） */
  coverUrl?: string | null
  /** 封面主标题花字文案 */
  coverTitle?: string | null
  /** 制片负责人 / 备注 */
  producerNote?: string | null
  /** 各平台发布状态与数据 */
  releases: EpisodePlatformRelease[]
  updateTime?: string | null
}
