import { del, get, post } from '../utils/request'
import { delay, useMockFor } from './mock'
import { mockRelations } from '../data/relations'
import type { EntityId } from '../types/work'
import type { LoreRelation, LoreRelationSaveRequest } from '../types/relation'

/**
 * 人物与设定关系边接口：/scribe/works/{workId}/relations。
 * 现阶段前端走 Mock（useMockFor('relations')），后续后端建表后可直接切换。
 */
const BASE = '/scribe'
const isRelationsMock = () => useMockFor('relations')

const mockStore = new Map<string, LoreRelation[]>()

const mockRelationsOf = (workId: EntityId): LoreRelation[] => {
  const key = String(workId)
  let list = mockStore.get(key)
  if (!list) {
    const exact = mockRelations.filter((item) => String(item.workId) === key)
    const source = exact.length > 0 ? exact : mockRelations
    list = source.map((item) => ({ ...item, workId }))
    mockStore.set(key, list)
  }
  return list
}

export const fetchLoreRelations = async (workId: EntityId): Promise<LoreRelation[]> => {
  if (isRelationsMock()) {
    return delay(
      mockRelationsOf(workId).map((item) => ({ ...item })),
      160,
    )
  }
  return get<LoreRelation[]>(`${BASE}/works/${workId}/relations`)
}

export const createLoreRelation = async (
  workId: EntityId,
  body: LoreRelationSaveRequest,
): Promise<LoreRelation> => {
  if (isRelationsMock()) {
    const created: LoreRelation = {
      id: Date.now(),
      workId,
      sourceId: body.sourceId,
      targetId: body.targetId,
      label: body.label.trim(),
      category: body.category,
      note: body.note?.trim() || null,
      updateTime: new Date().toISOString(),
    }
    mockRelationsOf(workId).push(created)
    return delay({ ...created }, 140)
  }
  return post<LoreRelation>(`${BASE}/works/${workId}/relations`, body)
}

export const deleteLoreRelation = async (workId: EntityId, relationId: EntityId): Promise<void> => {
  if (isRelationsMock()) {
    const list = mockRelationsOf(workId)
    const idx = list.findIndex((item) => String(item.id) === String(relationId))
    if (idx !== -1) list.splice(idx, 1)
    await delay(null, 120)
    return
  }
  await del(`${BASE}/works/${workId}/relations/${relationId}`)
}
