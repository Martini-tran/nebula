/**
 * 写作台制片技能（共享平台 ai_skill 表）API 客户端
 */
import { del, get, post, put } from '../utils/request'
import type {
  ScribeSkillItem,
  ScribeSkillListResponse,
  ScribeSkillSavePayload,
} from '../types/skill'

export interface ScribeSkillListQuery {
  keyword?: string
  status?: number
  triggerType?: string
  includeAll?: boolean
}

export const fetchScribeSkills = (query?: ScribeSkillListQuery) => {
  return get<ScribeSkillListResponse>('/scribe/skills', { params: query })
}

export const fetchScribeSkillDetail = (skillCode: string) => {
  return get<ScribeSkillItem>(`/scribe/skills/${encodeURIComponent(skillCode)}`)
}

export const saveScribeSkill = (payload: ScribeSkillSavePayload) => {
  return post<ScribeSkillItem>('/scribe/skills', payload)
}

export const toggleScribeSkillStatus = (skillCode: string, status: number) => {
  return put<ScribeSkillItem>(`/scribe/skills/${encodeURIComponent(skillCode)}/status`, { status })
}

export const deleteScribeSkill = (skillCode: string) => {
  return del<{ deleted: boolean; skillCode: string; revertedToBuiltin: boolean; message: string }>(
    `/scribe/skills/${encodeURIComponent(skillCode)}`,
  )
}
