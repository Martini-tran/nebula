import type { EntityId } from './work'
import type { LoreEntry } from './lore'

/**
 * 长篇小说 4 层记忆系统前端类型定义（对齐后端 MemoryController / WritingContextPackVO）。
 */

/** L0：作品文风与硬规则记忆 */
export interface WritingStyleMemory {
  workId: EntityId
  pov?: string | null
  tenseAndTone?: string | null
  pacingRule?: string | null
  tabooRules: string[]
  promptRules?: string | null
  updateTime?: string | null
}

export interface WritingStyleSaveRequest {
  pov?: string
  tenseAndTone?: string
  pacingRule?: string
  tabooRules: string[]
  promptRules?: string
}

/** L1：单章记忆卡 */
export interface ChapterMemory {
  workId: EntityId
  chapterId: EntityId
  chapterTitle?: string | null
  summary: string
  keyEvents: string[]
  featuredLoreIds: EntityId[]
  endingHook?: string | null
  sourceRevision?: number | null
  currentRevision?: number | null
  stale?: boolean
  updateTime?: string | null
}

export interface ChapterMemorySaveRequest {
  summary: string
  keyEvents: string[]
  featuredLoreIds: EntityId[]
  endingHook?: string
}

/** L2：伏笔状态与重要度 */
export type ForeshadowingStatus = 'open' | 'paid_off' | 'abandoned'
export type ForeshadowingPriority = 'high' | 'medium' | 'low'

export const FORESHADOWING_STATUS_LABEL: Record<ForeshadowingStatus, string> = {
  open: '未回收',
  paid_off: '已回收',
  abandoned: '已废弃',
}

export const FORESHADOWING_PRIORITY_LABEL: Record<ForeshadowingPriority, string> = {
  high: '高优主线',
  medium: '常规伏笔',
  low: '细节彩蛋',
}

export interface ForeshadowingItem {
  id: EntityId
  workId: EntityId
  title: string
  detail: string
  status: ForeshadowingStatus
  priority: ForeshadowingPriority
  plantedChapterId?: EntityId | null
  payoffChapterId?: EntityId | null
  payoffHint?: string | null
  relatedLoreIds: EntityId[]
  updateTime?: string | null
}

export interface ForeshadowingSaveRequest {
  title: string
  detail: string
  status?: ForeshadowingStatus
  priority?: ForeshadowingPriority
  plantedChapterId?: EntityId | null
  payoffChapterId?: EntityId | null
  payoffHint?: string
  relatedLoreIds?: EntityId[]
}

/** L2：角色与关键实体最新状态快照 */
export interface EntityStateSnapshot {
  workId: EntityId
  loreEntryId: EntityId
  loreName?: string | null
  loreKind?: string | null
  asOfChapterId?: EntityId | null
  currentLocation?: string | null
  statusSummary: string
  possessions: string[]
  activeGoals?: string | null
  secretKnowledge?: string | null
  updateTime?: string | null
}

export interface EntityStateSaveRequest {
  asOfChapterId?: EntityId | null
  currentLocation?: string
  statusSummary: string
  possessions: string[]
  activeGoals?: string
  secretKnowledge?: string
}

/** L3：记忆召回命中条目 */
export interface MemoryRecallHit {
  sourceType: 'chapter_memory' | 'foreshadowing' | 'entity_state' | 'lore' | 'chapter_excerpt' | string
  sourceId: string
  title: string
  snippet: string
  score: number
  matchedTerms: string[]
}

/** L0+L1+L2+L3 写作上下文聚合包 */
export interface WritingContextPack {
  workId: EntityId
  workTitle: string
  retrieverType: string
  estimatedTokens: number
  l0Style: WritingStyleMemory
  l0PinnedLore: LoreEntry[]
  l1RecentMemories: ChapterMemory[]
  l1PreviousChapterTail?: string | null
  l1CurrentChapterTitle?: string | null
  l2OpenForeshadowings: ForeshadowingItem[]
  l2EntityStates: EntityStateSnapshot[]
  l3RecallHits: MemoryRecallHit[]
  renderedPrompt: string
}
