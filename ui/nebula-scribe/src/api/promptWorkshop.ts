/**
 * 提示词工坊后端 API 客户端
 */
import { get, post } from '../utils/request'
import type {
  PromptDistillPayload,
  PromptDistillResult,
  PromptFeedbackItem,
  PromptFeedbackPayload,
  PromptOptimizePayload,
  PromptVersionItem,
  PromptWorkshopItem,
  PromptWorkshopListResponse,
  PromptWorkshopSavePayload,
} from '../types/promptWorkshop'

export interface PromptWorkshopListQuery {
  stage?: string
  style?: string
  modelFamily?: string
  status?: string
  keyword?: string
}

export const fetchPromptWorkshopList = (query?: PromptWorkshopListQuery) => {
  return get<PromptWorkshopListResponse>('/scribe/prompts', { params: query })
}

export const fetchPromptWorkshopDetail = (promptCode: string) => {
  return get<PromptWorkshopItem>(`/scribe/prompts/${encodeURIComponent(promptCode)}`)
}

export const savePromptWorkshopItem = (payload: PromptWorkshopSavePayload) => {
  return post<PromptWorkshopItem>('/scribe/prompts', payload)
}

export const activatePromptVersion = (promptCode: string, versionNo: number) => {
  return post<PromptWorkshopItem>(
    `/scribe/prompts/${encodeURIComponent(promptCode)}/versions/${versionNo}/activate`,
  )
}

export const recordPromptFeedback = (promptCode: string, payload: PromptFeedbackPayload) => {
  return post<PromptFeedbackItem>(
    `/scribe/prompts/${encodeURIComponent(promptCode)}/feedback`,
    payload,
  )
}

export const autoClassifyPrompt = (promptCode: string) => {
  return post<PromptWorkshopItem>(`/scribe/prompts/${encodeURIComponent(promptCode)}/classify`)
}

export const optimizePromptWithAi = (promptCode: string, payload?: PromptOptimizePayload) => {
  return post<PromptVersionItem>(
    `/scribe/prompts/${encodeURIComponent(promptCode)}/optimize`,
    payload ?? {},
  )
}

export const distillPromptTemplate = (payload: PromptDistillPayload) => {
  return post<PromptDistillResult>('/scribe/prompts/distill', payload)
}

export const previewRenderPrompt = (promptCode: string, variables: Record<string, string>) => {
  return post<{ promptCode: string; renderedContent: string; negativePrompt: string }>(
    `/scribe/prompts/${encodeURIComponent(promptCode)}/render`,
    variables,
  )
}
