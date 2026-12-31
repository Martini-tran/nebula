import type { EntityId } from './work'

/**
 * 灵感池（Ideas）前端类型定义。
 *
 * 核心模型：四级成熟度（种子 → 线索 → 场景 → 可写）+ 孵化追记 + 一键转正。
 * 支持不绑定作品的「独立脑洞」（workId 为 null），也支持归属具体作品。
 */

/** 想法四级成熟度 */
export type IdeaMaturity = 'seed' | 'clue' | 'scene' | 'ready'

export const IDEA_MATURITY_ORDER: IdeaMaturity[] = ['seed', 'clue', 'scene', 'ready']

export const IDEA_MATURITY_LABEL: Record<IdeaMaturity, string> = {
  seed: '种子',
  clue: '线索',
  scene: '场景',
  ready: '可写',
}

export const IDEA_MATURITY_LEVEL: Record<IdeaMaturity, number> = {
  seed: 1,
  clue: 2,
  scene: 3,
  ready: 4,
}

export const IDEA_MATURITY_DESC: Record<IdeaMaturity, string> = {
  seed: '一句话闪念或模糊直觉',
  clue: '有了人物、动机或核心冲突',
  scene: '形成了具体画面、互动或反转',
  ready: '已成熟，随时可转正建书或入章',
}

/** 轻量灵感类型 */
export type IdeaKind = 'premise' | 'plot' | 'character' | 'dialogue' | 'world' | 'memo'

export const IDEA_KIND_LABEL: Record<IdeaKind, string> = {
  premise: '开书脑洞',
  plot: '情节',
  character: '人物',
  dialogue: '台词',
  world: '设定',
  memo: '随笔',
}

export const IDEA_KIND_ICON: Record<IdeaKind, string> = {
  premise: 'lucide:sparkles',
  plot: 'lucide:git-branch',
  character: 'lucide:user-round',
  dialogue: 'lucide:message-square-quote',
  world: 'lucide:globe',
  memo: 'lucide:sticky-note',
}

/** 灵感生命周期状态 */
export type IdeaStatus = 'active' | 'used' | 'archived'

export const IDEA_STATUS_LABEL: Record<IdeaStatus, string> = {
  active: '养护中',
  used: '已采用',
  archived: '已归档',
}

/** 一键转正目标类型 */
export type IdeaPromoteTarget = 'work' | 'lore' | 'foreshadowing' | 'chapter'

export const IDEA_PROMOTE_LABEL: Record<IdeaPromoteTarget, string> = {
  work: '创建新作品',
  lore: '存入设定库',
  foreshadowing: '记为伏笔',
  chapter: '建为大纲章',
}

/** 孵化追记 / AI 追问 */
export interface IdeaNote {
  id: string
  role: 'user' | 'ai_prompt'
  content: string
  createTime: string
}

/** 转正沉淀记录 */
export interface IdeaPromotion {
  id: string
  targetType: IdeaPromoteTarget
  targetId: EntityId
  targetLabel: string
  workId?: EntityId | null
  workTitle?: string | null
  promotedAt: string
}

/** 灵感条目 */
export interface IdeaItem {
  id: string
  /** 可选标题；零摩擦捕获时允许为空 */
  title?: string | null
  /** 核心正文（支持多段纯文本 / 轻量 Markdown） */
  content: string
  kind: IdeaKind
  maturity: IdeaMaturity
  status: IdeaStatus
  /** 归属作品 ID；为空表示「独立脑洞 / 开书前想法」 */
  workId?: EntityId | null
  workTitle?: string | null
  tags: string[]
  pinned: boolean
  /** 孵化追记与 AI 追问记录 */
  notes: IdeaNote[]
  /** 已转正沉淀记录 */
  promotions: IdeaPromotion[]
  /** 由哪几条灵感碰撞合并而来 */
  mergedFromIds?: string[]
  createTime: string
  updateTime: string
}

export interface IdeaCreateRequest {
  title?: string | null
  content: string
  kind?: IdeaKind
  maturity?: IdeaMaturity
  workId?: EntityId | null
  workTitle?: string | null
  tags?: string[]
  pinned?: boolean
}

export interface IdeaUpdateRequest {
  title?: string | null
  content?: string
  kind?: IdeaKind
  maturity?: IdeaMaturity
  status?: IdeaStatus
  workId?: EntityId | null
  workTitle?: string | null
  tags?: string[]
  pinned?: boolean
}

export interface IdeaMergeRequest {
  sourceIds: string[]
  title?: string | null
  content: string
  kind: IdeaKind
  maturity: IdeaMaturity
  workId?: EntityId | null
  workTitle?: string | null
  archiveSources?: boolean
}

export type IdeaSortKey = 'recent' | 'maturity' | 'oldest'
