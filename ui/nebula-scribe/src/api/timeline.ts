import { del, get, post, put, ApiError } from '../utils/request'
import { delay, useMockFor } from './mock'
import { mockTimelineEvents } from '../data/timeline'
import type { EntityId } from '../types/work'
import type { TimelineEvent, TimelineEventSaveRequest } from '../types/timeline'

/**
 * 故事时间线接口，挂在作品下：/scribe/works/{workId}/timeline。
 * 现阶段前端优先走 Mock（useMockFor('timeline')），后端表与接口落地后可直接切换。
 */
const BASE = '/scribe'
const isTimelineMock = () => useMockFor('timeline')

const mockStore = new Map<string, TimelineEvent[]>()

const mockEventsOf = (workId: EntityId): TimelineEvent[] => {
  const key = String(workId)
  let list = mockStore.get(key)
  if (!list) {
    const numId = Number(workId)
    const exact = mockTimelineEvents.filter((item) => String(item.workId) === key)
    const source = exact.length > 0 ? exact : mockTimelineEvents
    list = source
      .map((item) => {
        // 将示范事件里的章节 ID（1001~1005）映射到当前 mock 作品对应的章节 ID（workId*1000 + 1..5）
        const mappedChapterId =
          item.chapterId !== null && item.chapterId !== undefined && Number.isFinite(numId)
            ? numId * 1000 + (Number(item.chapterId) % 1000)
            : item.chapterId ?? null
        return {
          ...item,
          workId,
          chapterId: mappedChapterId,
          loreIds: [...item.loreIds],
        }
      })
      .sort((a, b) => a.sortOrder - b.sortOrder)
    mockStore.set(key, list)
  }
  return list
}

const findMockEvent = (workId: EntityId, eventId: EntityId): TimelineEvent => {
  const found = mockEventsOf(workId).find((item) => String(item.id) === String(eventId))
  if (!found) {
    throw new ApiError('时间线事件不存在', 404)
  }
  return found
}

/** 获取某作品的全部时间线事件（按故事内顺序） */
export const fetchTimelineEvents = async (workId: EntityId): Promise<TimelineEvent[]> => {
  if (isTimelineMock()) {
    const list = mockEventsOf(workId)
      .slice()
      .sort((a, b) => a.sortOrder - b.sortOrder)
      .map((item) => ({ ...item, loreIds: [...item.loreIds] }))
    return delay(list, 180)
  }

  return get<TimelineEvent[]>(`${BASE}/works/${workId}/timeline`)
}

/** 新建时间线事件（追加到末尾） */
export const createTimelineEvent = async (
  workId: EntityId,
  body: TimelineEventSaveRequest,
): Promise<TimelineEvent> => {
  if (isTimelineMock()) {
    const list = mockEventsOf(workId)
    const maxOrder = list.reduce((max, item) => Math.max(max, item.sortOrder), 0)
    const created: TimelineEvent = {
      id: Date.now(),
      workId,
      timeLabel: body.timeLabel.trim(),
      title: body.title.trim(),
      summary: body.summary?.trim() || null,
      track: body.track,
      chapterId: body.chapterId ?? null,
      loreIds: [...(body.loreIds ?? [])],
      sortOrder: maxOrder + 1000,
      updateTime: new Date().toISOString(),
    }
    list.push(created)
    return delay({ ...created, loreIds: [...created.loreIds] }, 160)
  }

  return post<TimelineEvent>(`${BASE}/works/${workId}/timeline`, body)
}

/** 修改时间线事件 */
export const updateTimelineEvent = async (
  workId: EntityId,
  eventId: EntityId,
  body: TimelineEventSaveRequest,
): Promise<TimelineEvent> => {
  if (isTimelineMock()) {
    const target = findMockEvent(workId, eventId)
    target.timeLabel = body.timeLabel.trim()
    target.title = body.title.trim()
    target.summary = body.summary?.trim() || null
    target.track = body.track
    target.chapterId = body.chapterId ?? null
    target.loreIds = [...(body.loreIds ?? [])]
    target.updateTime = new Date().toISOString()
    return delay({ ...target, loreIds: [...target.loreIds] }, 160)
  }

  return put<TimelineEvent>(`${BASE}/works/${workId}/timeline/${eventId}`, body)
}

/** 删除时间线事件 */
export const deleteTimelineEvent = async (workId: EntityId, eventId: EntityId): Promise<void> => {
  if (isTimelineMock()) {
    const list = mockEventsOf(workId)
    const idx = list.findIndex((item) => String(item.id) === String(eventId))
    if (idx !== -1) list.splice(idx, 1)
    await delay(null, 120)
    return
  }

  await del(`${BASE}/works/${workId}/timeline/${eventId}`)
}

/** 重排时间线事件顺序 */
export const reorderTimelineEvents = async (
  workId: EntityId,
  eventIds: EntityId[],
): Promise<TimelineEvent[]> => {
  if (isTimelineMock()) {
    const list = mockEventsOf(workId)
    const map = new Map(list.map((item) => [String(item.id), item]))
    const ordered: TimelineEvent[] = []
    eventIds.forEach((id, index) => {
      const item = map.get(String(id))
      if (item) {
        item.sortOrder = (index + 1) * 1000
        ordered.push(item)
      }
    })
    list.splice(0, list.length, ...ordered)
    return delay(
      ordered.map((item) => ({ ...item, loreIds: [...item.loreIds] })),
      120,
    )
  }

  return put<TimelineEvent[]>(`${BASE}/works/${workId}/timeline/reorder`, { eventIds })
}
