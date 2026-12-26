import { del, get, post, put, ApiError } from '../utils/request'
import { delay, useMockFor } from './mock'
import {
  mockCastingGroups,
  mockCharacterVoices,
  mockStyleBibleDefault,
} from '../data/casting'
import type { EntityId } from '../types/work'
import type {
  CharacterImageAddItem,
  CharacterImageGroup,
  CharacterImageGroupSaveRequest,
  CharacterImageItem,
  CharacterImageUpdateRequest,
  CharacterVoiceProfile,
  WorkStyleBible,
} from '../types/casting'

/**
 * 视觉定妆图集、全剧画风圣经与角色音色档案接口（短剧视频生成专用）：
 * - /scribe/works/{workId}/character-image-groups
 * - /scribe/works/{workId}/style-bible
 * - /scribe/works/{workId}/character-voices
 *
 * 现阶段前端默认走 Mock（useMockFor('casting')），并在本地 localStorage 做持久化兜底。
 */
const BASE = '/scribe'
const STORAGE_KEY = 'nebula-scribe:casting-mock:v2'
const BIBLE_STORAGE_KEY = 'nebula-scribe:style-bible-mock:v1'
const VOICE_STORAGE_KEY = 'nebula-scribe:voice-mock:v1'

const isCastingMock = () => useMockFor('casting')

const mockStore = new Map<string, CharacterImageGroup[]>()
const bibleStore = new Map<string, WorkStyleBible>()
const voiceStore = new Map<string, CharacterVoiceProfile[]>()

let hydratedGroups = false
let hydratedBible = false
let hydratedVoices = false

const cloneGroup = (group: CharacterImageGroup): CharacterImageGroup => ({
  ...group,
  images: group.images.map((img) => ({ ...img })).sort((a, b) => a.sortOrder - b.sortOrder),
})

const persistMockStore = () => {
  if (typeof window === 'undefined') return
  try {
    const payload: Record<string, CharacterImageGroup[]> = {}
    mockStore.forEach((groups, key) => {
      payload[key] = groups
    })
    localStorage.setItem(STORAGE_KEY, JSON.stringify(payload))
  } catch {
    // 超出 localStorage 配额时保持内存态可用
  }
}

const hydrateMockStore = () => {
  if (hydratedGroups || typeof window === 'undefined') return
  hydratedGroups = true
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, CharacterImageGroup[]>
    Object.entries(parsed).forEach(([key, groups]) => {
      if (Array.isArray(groups)) {
        mockStore.set(key, groups.map(cloneGroup))
      }
    })
  } catch {
    // ignore
  }
}

const mockGroupsOf = (workId: EntityId): CharacterImageGroup[] => {
  hydrateMockStore()
  const key = String(workId)
  let list = mockStore.get(key)
  if (!list) {
    const exact = mockCastingGroups.filter((item) => String(item.workId) === key)
    const source = exact.length > 0 ? exact : mockCastingGroups
    list = source.map((item) => cloneGroup({ ...item, workId }))
    mockStore.set(key, list)
  }
  return list
}

const findMockGroup = (workId: EntityId, groupId: string): CharacterImageGroup => {
  const found = mockGroupsOf(workId).find((item) => item.id === groupId)
  if (!found) {
    throw new ApiError('定妆图集组不存在', 404)
  }
  return found
}

const persistBibleStore = () => {
  if (typeof window === 'undefined') return
  try {
    const payload: Record<string, WorkStyleBible> = {}
    bibleStore.forEach((item, key) => {
      payload[key] = item
    })
    localStorage.setItem(BIBLE_STORAGE_KEY, JSON.stringify(payload))
  } catch {
    // ignore
  }
}

const hydrateBibleStore = () => {
  if (hydratedBible || typeof window === 'undefined') return
  hydratedBible = true
  try {
    const raw = localStorage.getItem(BIBLE_STORAGE_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, WorkStyleBible>
    Object.entries(parsed).forEach(([key, bible]) => {
      if (bible) bibleStore.set(key, { ...bible })
    })
  } catch {
    // ignore
  }
}

const persistVoiceStore = () => {
  if (typeof window === 'undefined') return
  try {
    const payload: Record<string, CharacterVoiceProfile[]> = {}
    voiceStore.forEach((items, key) => {
      payload[key] = items
    })
    localStorage.setItem(VOICE_STORAGE_KEY, JSON.stringify(payload))
  } catch {
    // ignore
  }
}

const hydrateVoiceStore = () => {
  if (hydratedVoices || typeof window === 'undefined') return
  hydratedVoices = true
  try {
    const raw = localStorage.getItem(VOICE_STORAGE_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, CharacterVoiceProfile[]>
    Object.entries(parsed).forEach(([key, list]) => {
      if (Array.isArray(list)) voiceStore.set(key, list.map((item) => ({ ...item })))
    })
  } catch {
    // ignore
  }
}

const mockVoicesOf = (workId: EntityId): CharacterVoiceProfile[] => {
  hydrateVoiceStore()
  const key = String(workId)
  let list = voiceStore.get(key)
  if (!list) {
    list = mockCharacterVoices.map((v) => ({ ...v, workId }))
    voiceStore.set(key, list)
  }
  return list
}

/**
 * 将本地 File 转为适配预览与本地持久化的 DataURL（大图等比压缩至 1440px 以内）。
 */
export const fileToImageAsset = (
  file: File,
): Promise<{ url: string; width?: number; height?: number; fileName: string }> =>
  new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onerror = () => reject(new Error(`读取文件 ${file.name} 失败`))
    reader.onload = () => {
      const rawUrl = typeof reader.result === 'string' ? reader.result : ''
      if (!rawUrl) {
        reject(new Error(`无法解析图片 ${file.name}`))
        return
      }
      const img = new Image()
      img.onload = () => {
        const maxEdge = 1440
        let { width, height } = img
        if (width <= maxEdge && height <= maxEdge && file.size <= 450 * 1024) {
          resolve({ url: rawUrl, width, height, fileName: file.name })
          return
        }
        const scale = Math.min(1, maxEdge / Math.max(width, height))
        width = Math.max(1, Math.round(width * scale))
        height = Math.max(1, Math.round(height * scale))
        const canvas = document.createElement('canvas')
        canvas.width = width
        canvas.height = height
        const ctx = canvas.getContext('2d')
        if (!ctx) {
          resolve({ url: rawUrl, width: img.width, height: img.height, fileName: file.name })
          return
        }
        ctx.drawImage(img, 0, 0, width, height)
        const mime = file.type === 'image/png' ? 'image/webp' : 'image/jpeg'
        const compressed = canvas.toDataURL(mime, 0.86)
        resolve({ url: compressed, width, height, fileName: file.name })
      }
      img.onerror = () => resolve({ url: rawUrl, fileName: file.name })
      img.src = rawUrl
    }
    reader.readAsDataURL(file)
  })

/** 获取某作品下的全部视觉定妆图集组（可按条目筛选） */
export const fetchCharacterImageGroups = async (
  workId: EntityId,
  characterId?: EntityId,
): Promise<CharacterImageGroup[]> => {
  if (isCastingMock()) {
    const groups = mockGroupsOf(workId)
      .filter((item) => !characterId || String(item.characterId) === String(characterId))
      .map(cloneGroup)
      .sort(
        (a, b) =>
          Number(Boolean(b.isDefault)) - Number(Boolean(a.isDefault)) ||
          (b.updateTime ?? '').localeCompare(a.updateTime ?? ''),
      )
    return delay(groups, 120)
  }

  return get<CharacterImageGroup[]>(`${BASE}/works/${workId}/character-image-groups`, {
    params: { characterId },
  })
}

/** 新建视觉定妆图集组 */
export const createCharacterImageGroup = async (
  workId: EntityId,
  body: CharacterImageGroupSaveRequest,
): Promise<CharacterImageGroup> => {
  if (isCastingMock()) {
    const list = mockGroupsOf(workId)
    const siblings = list.filter((g) => String(g.characterId) === String(body.characterId))
    const shouldBeDefault = body.isDefault || siblings.length === 0
    if (shouldBeDefault) {
      siblings.forEach((g) => {
        g.isDefault = false
      })
    }
    const created: CharacterImageGroup = {
      id: `grp-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      workId,
      characterId: body.characterId,
      name: body.name.trim(),
      description: body.description?.trim() || null,
      episodeScope: body.episodeScope?.trim() || null,
      style: body.style,
      aspectRatio: body.aspectRatio,
      visualPrompt: body.visualPrompt?.trim() || null,
      negativePrompt: body.negativePrompt?.trim() || null,
      isDefault: shouldBeDefault,
      status: body.status,
      images: [],
      updateTime: new Date().toISOString(),
    }
    list.unshift(created)
    persistMockStore()
    return delay(cloneGroup(created), 120)
  }

  return post<CharacterImageGroup>(`${BASE}/works/${workId}/character-image-groups`, body)
}

/** 更新定妆图集组信息 */
export const updateCharacterImageGroup = async (
  workId: EntityId,
  groupId: string,
  body: Partial<CharacterImageGroupSaveRequest>,
): Promise<CharacterImageGroup> => {
  if (isCastingMock()) {
    const list = mockGroupsOf(workId)
    const target = findMockGroup(workId, groupId)
    if (body.isDefault) {
      list
        .filter((g) => String(g.characterId) === String(target.characterId) && g.id !== groupId)
        .forEach((g) => {
          g.isDefault = false
        })
    }
    if (body.name !== undefined) target.name = body.name.trim()
    if (body.description !== undefined) target.description = body.description.trim() || null
    if (body.episodeScope !== undefined) target.episodeScope = body.episodeScope.trim() || null
    if (body.style !== undefined) target.style = body.style
    if (body.aspectRatio !== undefined) target.aspectRatio = body.aspectRatio
    if (body.visualPrompt !== undefined) target.visualPrompt = body.visualPrompt.trim() || null
    if (body.negativePrompt !== undefined) target.negativePrompt = body.negativePrompt.trim() || null
    if (body.isDefault !== undefined) target.isDefault = body.isDefault
    if (body.status !== undefined) target.status = body.status
    target.updateTime = new Date().toISOString()
    persistMockStore()
    return delay(cloneGroup(target), 100)
  }

  return put<CharacterImageGroup>(`${BASE}/works/${workId}/character-image-groups/${groupId}`, body)
}

/** 删除定妆图集组 */
export const deleteCharacterImageGroup = async (workId: EntityId, groupId: string): Promise<void> => {
  if (isCastingMock()) {
    const list = mockGroupsOf(workId)
    const idx = list.findIndex((g) => g.id === groupId)
    if (idx !== -1) {
      const removed = list[idx]!
      list.splice(idx, 1)
      if (removed.isDefault) {
        const next = list.find((g) => String(g.characterId) === String(removed.characterId))
        if (next) next.isDefault = true
      }
      persistMockStore()
    }
    await delay(null, 100)
    return
  }

  await del(`${BASE}/works/${workId}/character-image-groups/${groupId}`)
}

/** 向指定定妆组批量添加参考图（一组多张） */
export const addImagesToGroup = async (
  workId: EntityId,
  groupId: string,
  items: CharacterImageAddItem[],
): Promise<CharacterImageGroup> => {
  if (isCastingMock()) {
    const group = findMockGroup(workId, groupId)
    let maxOrder = group.images.reduce((max, img) => Math.max(max, img.sortOrder), 0)
    const hasPrimary = group.images.some((img) => img.isPrimary)
    const now = new Date().toISOString()

    items.forEach((item, index) => {
      maxOrder += 1000
      const makePrimary = Boolean(item.isPrimary) || (!hasPrimary && index === 0)
      if (makePrimary) {
        group.images.forEach((img) => {
          img.isPrimary = false
        })
      }
      const nextImg: CharacterImageItem = {
        id: `img-${Date.now()}-${index}-${Math.random().toString(36).slice(2, 6)}`,
        url: item.url,
        role: item.role,
        label: item.label?.trim() || null,
        note: item.note?.trim() || null,
        isPrimary: makePrimary,
        sortOrder: maxOrder,
        fileName: item.fileName ?? null,
        width: item.width ?? null,
        height: item.height ?? null,
        createTime: now,
      }
      group.images.push(nextImg)
    })

    group.updateTime = now
    persistMockStore()
    return delay(cloneGroup(group), 120)
  }

  return post<CharacterImageGroup>(
    `${BASE}/works/${workId}/character-image-groups/${groupId}/images`,
    { items },
  )
}

/** 更新组内单张图片元信息 */
export const updateGroupImage = async (
  workId: EntityId,
  groupId: string,
  imageId: string,
  body: CharacterImageUpdateRequest,
): Promise<CharacterImageGroup> => {
  if (isCastingMock()) {
    const group = findMockGroup(workId, groupId)
    const target = group.images.find((img) => img.id === imageId)
    if (!target) {
      throw new ApiError('参考图不存在', 404)
    }
    if (body.isPrimary) {
      group.images.forEach((img) => {
        img.isPrimary = img.id === imageId
      })
    } else if (body.isPrimary === false) {
      target.isPrimary = false
    }
    if (body.role !== undefined) target.role = body.role
    if (body.label !== undefined) target.label = body.label.trim() || null
    if (body.note !== undefined) target.note = body.note.trim() || null
    group.updateTime = new Date().toISOString()
    persistMockStore()
    return delay(cloneGroup(group), 90)
  }

  return put<CharacterImageGroup>(
    `${BASE}/works/${workId}/character-image-groups/${groupId}/images/${imageId}`,
    body,
  )
}

/** 删除组内单张参考图 */
export const deleteGroupImage = async (
  workId: EntityId,
  groupId: string,
  imageId: string,
): Promise<CharacterImageGroup> => {
  if (isCastingMock()) {
    const group = findMockGroup(workId, groupId)
    const idx = group.images.findIndex((img) => img.id === imageId)
    if (idx !== -1) {
      const removed = group.images[idx]!
      group.images.splice(idx, 1)
      if (removed.isPrimary && group.images[0]) {
        group.images[0].isPrimary = true
      }
      group.updateTime = new Date().toISOString()
      persistMockStore()
    }
    return delay(cloneGroup(group), 90)
  }

  return del<CharacterImageGroup>(
    `${BASE}/works/${workId}/character-image-groups/${groupId}/images/${imageId}`,
  )
}

/** 重排组内图片顺序 */
export const reorderGroupImages = async (
  workId: EntityId,
  groupId: string,
  imageIds: string[],
): Promise<CharacterImageGroup> => {
  if (isCastingMock()) {
    const group = findMockGroup(workId, groupId)
    const map = new Map(group.images.map((img) => [img.id, img]))
    const ordered: CharacterImageItem[] = []
    imageIds.forEach((id, index) => {
      const img = map.get(id)
      if (img) {
        img.sortOrder = (index + 1) * 1000
        ordered.push(img)
      }
    })
    group.images.forEach((img) => {
      if (!ordered.some((o) => o.id === img.id)) {
        img.sortOrder = (ordered.length + 1) * 1000
        ordered.push(img)
      }
    })
    group.images = ordered
    group.updateTime = new Date().toISOString()
    persistMockStore()
    return delay(cloneGroup(group), 90)
  }

  return put<CharacterImageGroup>(
    `${BASE}/works/${workId}/character-image-groups/${groupId}/images/reorder`,
    { imageIds },
  )
}

/** 获取某作品的全剧画风圣经 */
export const fetchWorkStyleBible = async (workId: EntityId): Promise<WorkStyleBible> => {
  if (isCastingMock()) {
    hydrateBibleStore()
    const key = String(workId)
    let bible = bibleStore.get(key)
    if (!bible) {
      bible = { ...mockStyleBibleDefault, workId }
      bibleStore.set(key, bible)
    }
    return delay({ ...bible }, 80)
  }

  return get<WorkStyleBible>(`${BASE}/works/${workId}/style-bible`)
}

/** 保存某作品的全剧画风圣经 */
export const saveWorkStyleBible = async (
  workId: EntityId,
  body: Omit<WorkStyleBible, 'workId' | 'updateTime'>,
): Promise<WorkStyleBible> => {
  if (isCastingMock()) {
    hydrateBibleStore()
    const next: WorkStyleBible = {
      workId,
      style: body.style,
      aspectRatio: body.aspectRatio,
      paletteNote: body.paletteNote?.trim() || null,
      cameraLanguage: body.cameraLanguage?.trim() || null,
      stylePrompt: body.stylePrompt?.trim() || null,
      negativePrompt: body.negativePrompt?.trim() || null,
      updateTime: new Date().toISOString(),
    }
    bibleStore.set(String(workId), next)
    persistBibleStore()
    return delay({ ...next }, 90)
  }

  return put<WorkStyleBible>(`${BASE}/works/${workId}/style-bible`, body)
}

/** 获取某作品的全部角色音色档案 */
export const fetchCharacterVoices = async (workId: EntityId): Promise<CharacterVoiceProfile[]> => {
  if (isCastingMock()) {
    return delay(
      mockVoicesOf(workId).map((v) => ({ ...v })),
      80,
    )
  }

  return get<CharacterVoiceProfile[]>(`${BASE}/works/${workId}/character-voices`)
}

/** 保存单个角色的音色档案 */
export const saveCharacterVoice = async (
  workId: EntityId,
  characterId: EntityId,
  body: Omit<CharacterVoiceProfile, 'workId' | 'characterId' | 'updateTime'>,
): Promise<CharacterVoiceProfile> => {
  if (isCastingMock()) {
    const list = mockVoicesOf(workId)
    const next: CharacterVoiceProfile = {
      workId,
      characterId,
      voiceTone: body.voiceTone.trim(),
      speakingRate: Number(body.speakingRate) || 4.5,
      emotionStyle: body.emotionStyle?.trim() || null,
      ttsVoiceId: body.ttsVoiceId?.trim() || null,
      sampleNote: body.sampleNote?.trim() || null,
      updateTime: new Date().toISOString(),
    }
    const idx = list.findIndex((item) => String(item.characterId) === String(characterId))
    if (idx === -1) list.push(next)
    else list.splice(idx, 1, next)
    persistVoiceStore()
    return delay({ ...next }, 90)
  }

  return put<CharacterVoiceProfile>(`${BASE}/works/${workId}/character-voices/${characterId}`, body)
}

/** 获取某个资产（人物/场景/道具）的主参考图 URL（优先默认组主图，其次任意组首图） */
export const getCharacterPrimaryImageUrl = (
  groups: CharacterImageGroup[],
  characterId: EntityId,
): string | null => {
  const charGroups = groups.filter((g) => String(g.characterId) === String(characterId))
  if (!charGroups.length) return null
  const ordered = charGroups
    .slice()
    .sort((a, b) => Number(Boolean(b.isDefault)) - Number(Boolean(a.isDefault)))
  for (const group of ordered) {
    const primary = group.images.find((img) => img.isPrimary) ?? group.images[0]
    if (primary?.url) return primary.url
  }
  return null
}
