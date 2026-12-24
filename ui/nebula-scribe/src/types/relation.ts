import type { EntityId } from './work'

/** 关系类别：用于图谱连线语义着色与筛选 */
export type RelationCategory = 'ally' | 'rival' | 'secret' | 'belong' | 'other'

export const RELATION_CATEGORY_LABEL: Record<RelationCategory, string> = {
  ally: '同盟 / 信任',
  rival: '敌对 / 冲突',
  secret: '隐秘 / 伏笔',
  belong: '归属 / 持有',
  other: '关联',
}

/**
 * 设定/人物之间的关系边：
 * - 两端均为 character 时，呈现在「人物关系图谱」与「设定全图谱」；
 * - 任一端为地点/势力/道具/规则时，呈现在「设定全图谱」。
 */
export interface LoreRelation {
  id: EntityId
  workId: EntityId
  sourceId: EntityId
  targetId: EntityId
  /** 连线上的简短关系名，如「旧识」「佩带」「隐瞒真相」 */
  label: string
  category: RelationCategory
  /** 关系补充说明 */
  note?: string | null
  updateTime?: string | null
}

export interface LoreRelationSaveRequest {
  sourceId: EntityId
  targetId: EntityId
  label: string
  category: RelationCategory
  note?: string
}
