import type { EntityId } from './work'

/** 故事线分类：主线 / 支线 / 暗线 / 回忆 */
export type TimelineTrack = 'main' | 'sub' | 'hidden' | 'flashback'

export const TIMELINE_TRACK_LABEL: Record<TimelineTrack, string> = {
  main: '主线',
  sub: '支线',
  hidden: '暗线',
  flashback: '回忆',
}

/**
 * 故事编年事件：按「故事内真实发生顺序」排列，与章节目录（叙述顺序）构成双轴。
 */
export interface TimelineEvent {
  id: EntityId
  workId: EntityId
  /** 故事内时间标签（自由文本，如「永历三年·秋」「案发前夜」「子时三刻」） */
  timeLabel: string
  /** 事件标题 */
  title: string
  /** 事件经过、因果或伏笔备忘 */
  summary?: string | null
  /** 所属故事线 */
  track: TimelineTrack
  /** 关联章节（可选，点击可直达写作台该章） */
  chapterId?: EntityId | null
  /** 涉及的设定条目 ID（人物/地点/势力/道具/规则） */
  loreIds: EntityId[]
  /** 故事内排序值 */
  sortOrder: number
  updateTime?: string | null
}

/** 新建/修改时间线事件请求体 */
export interface TimelineEventSaveRequest {
  timeLabel: string
  title: string
  summary?: string
  track: TimelineTrack
  chapterId?: EntityId | null
  loreIds?: EntityId[]
}
