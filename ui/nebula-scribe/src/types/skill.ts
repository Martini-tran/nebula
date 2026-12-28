/**
 * 写作台制片技能（共享表 ai_skill）类型定义
 */

export type SkillTriggerType = 'AUTO' | 'MANUAL'

export interface ScribeSkillItem {
  id: string | null
  skillCode: string
  slug: string
  name: string
  description?: string | null
  instructions: string
  triggerType: SkillTriggerType
  toolCodes: string[]
  mcpServerCodes: string[]
  sortNo: number
  status: number
  remark?: string | null
  source: 'database' | 'builtin'
  editable: boolean
  updateTime?: string | null
}

export interface ScribeSkillStats {
  total: number
  filtered: number
  enabledCount: number
  autoCount: number
  scribeCount: number
}

export interface ScribeSkillListResponse {
  items: ScribeSkillItem[]
  stats: ScribeSkillStats
}

export interface ScribeSkillSavePayload {
  skillCode: string
  name: string
  description?: string
  instructions: string
  triggerType?: SkillTriggerType
  toolCodes?: string[]
  mcpServerCodes?: string[]
  sortNo?: number
  status?: number
  remark?: string
}

export const SKILL_TRIGGER_LABEL: Record<SkillTriggerType, string> = {
  AUTO: 'AUTO · 自动常驻',
  MANUAL: 'MANUAL · 按需调用',
}
