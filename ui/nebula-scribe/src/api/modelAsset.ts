import { del, get, post, put } from '../utils/request'
import { delay, useMockFor } from './mock'
import { mockModelAssets } from '../data/modelAssets'
import {
  deleteModelBlob,
  getModelBlob,
  isIdbUrl,
  resolveStoredBlobUrl,
  saveModelBlob,
} from '../utils/modelBlobStore'
import {
  detectModelFileFormat,
  type ModelAsset,
  type ModelAssetFile,
  type ModelAssetFileDraft,
  type ModelAssetQuery,
  type ModelAssetSavePayload,
  type ModelAssetUsage,
  type ModelAssetUsageCreatePayload,
} from '../types/modelAsset'

/**
 * 全局 3D 模型资产库接口契约：
 * - GET    /scribe/models
 * - GET    /scribe/models/{id}
 * - POST   /scribe/models
 * - PUT    /scribe/models/{id}
 * - DELETE /scribe/models/{id}
 * - POST   /scribe/models/{id}/files
 * - DELETE /scribe/models/{id}/files/{fileId}
 * - POST   /scribe/models/{id}/usages
 * - DELETE /scribe/models/{id}/usages/{usageId}
 *
 * 第一期前端优先：后端接口尚未部署前，默认走本地持久化（localStorage + IndexedDB）；
 * 后端就绪后将 FRONTEND_ONLY_MOCK 置为 false 即可受 useMockFor('models') 统一控制。
 */
const BASE = '/scribe/models'
const STORAGE_KEY = 'nebula-scribe:model-assets:v1'
const FRONTEND_ONLY_MOCK = true

const isModelMock = () => FRONTEND_ONLY_MOCK || useMockFor('models')

let hydrated = false
let memoryStore: ModelAsset[] = []

const cloneAsset = (asset: ModelAsset): ModelAsset => ({
  ...asset,
  tags: [...asset.tags],
  files: asset.files.map((f) => ({ ...f })),
  usages: asset.usages.map((u) => ({ ...u })),
})

const persistStore = () => {
  if (typeof window === 'undefined') return
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(memoryStore))
  } catch {
    // 忽略配额异常，保持内存态可用
  }
}

const hydrateStore = () => {
  if (hydrated) return
  hydrated = true
  if (typeof window !== 'undefined') {
    try {
      const raw = localStorage.getItem(STORAGE_KEY)
      if (raw) {
        const parsed = JSON.parse(raw) as ModelAsset[]
        if (Array.isArray(parsed)) {
          memoryStore = parsed.map(cloneAsset)
          return
        }
      }
    } catch {
      // ignore
    }
  }
  memoryStore = mockModelAssets.map(cloneAsset)
  persistStore()
}

const syncPreviewUrl = (asset: ModelAsset) => {
  const glbFiles = asset.files.filter((f) => f.format === 'glb')
  if (glbFiles.length === 0) {
    asset.previewGlbUrl = undefined
    return
  }
  let active = glbFiles.find((f) => f.isPreview)
  if (!active) {
    active = glbFiles[0]!
    active.isPreview = true
  }
  asset.files.forEach((f) => {
    if (f.id !== active!.id) f.isPreview = false
  })
  asset.previewGlbUrl = active.fileUrl
}

const findMockAsset = (id: string): ModelAsset => {
  hydrateStore()
  const target = memoryStore.find((item) => item.id === id)
  if (!target) {
    throw new Error('模型资产不存在或已被删除')
  }
  return target
}

/** 查询全局 3D 模型资产列表 */
export const fetchModelAssets = async (query: ModelAssetQuery = {}): Promise<ModelAsset[]> => {
  if (isModelMock()) {
    hydrateStore()
    let list = memoryStore.map(cloneAsset)
    if (query.category && query.category !== 'all') {
      list = list.filter((item) => item.category === query.category)
    }
    if (query.onlyPreviewable) {
      list = list.filter((item) => Boolean(item.previewGlbUrl))
    }
    if (query.workId) {
      list = list.filter((item) =>
        item.usages.some((u) => String(u.workId) === String(query.workId)),
      )
    }
    const kw = query.keyword?.trim().toLowerCase()
    if (kw) {
      list = list.filter(
        (item) =>
          item.name.toLowerCase().includes(kw) ||
          item.description.toLowerCase().includes(kw) ||
          item.tags.some((t) => t.toLowerCase().includes(kw)) ||
          item.files.some((f) => f.fileName.toLowerCase().includes(kw)),
      )
    }
    list.sort((a, b) => new Date(b.updatedAt).getTime() - new Date(a.updatedAt).getTime())
    return delay(list, 120)
  }

  return get<ModelAsset[]>(BASE, { params: query })
}

/** 获取单个模型资产详情 */
export const fetchModelAssetDetail = async (id: string): Promise<ModelAsset> => {
  if (isModelMock()) {
    return delay(cloneAsset(findMockAsset(id)), 80)
  }
  return get<ModelAsset>(`${BASE}/${id}`)
}

/** 新建 3D 模型资产（支持同时挂载多格式文件） */
export const createModelAsset = async (payload: ModelAssetSavePayload): Promise<ModelAsset> => {
  if (isModelMock()) {
    hydrateStore()
    const now = new Date().toISOString()
    const assetId = `mdl-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`

    let coverUrl = payload.coverUrl
    if (payload.coverFile) {
      const coverKey = `${assetId}-cover-${Date.now()}`
      coverUrl = await saveModelBlob(coverKey, payload.coverFile)
    }

    const uploadedFiles: ModelAssetFile[] = []
    if (payload.files?.length) {
      for (let i = 0; i < payload.files.length; i += 1) {
        const draft = payload.files[i]!
        const fileId = `mf-${Date.now()}-${i}-${Math.random().toString(36).slice(2, 5)}`
        const format = draft.format || detectModelFileFormat(draft.file.name)
        const fileUrl = await saveModelBlob(fileId, draft.file)
        uploadedFiles.push({
          id: fileId,
          format,
          fileName: draft.file.name,
          fileUrl,
          fileSize: draft.file.size,
          isPreview: false,
          remark: draft.remark?.trim() || undefined,
          createdAt: now,
        })
      }
    }

    const created: ModelAsset = {
      id: assetId,
      name: payload.name.trim(),
      category: payload.category,
      tags: payload.tags.map((t) => t.trim()).filter(Boolean),
      description: payload.description.trim(),
      source: payload.source?.trim() || undefined,
      coverUrl,
      files: uploadedFiles,
      usages: [],
      createdAt: now,
      updatedAt: now,
    }
    syncPreviewUrl(created)
    memoryStore.unshift(created)
    persistStore()
    return delay(cloneAsset(created), 140)
  }

  return post<ModelAsset>(BASE, payload)
}

/** 更新模型基础信息 */
export const updateModelAsset = async (
  id: string,
  payload: Partial<ModelAssetSavePayload>,
): Promise<ModelAsset> => {
  if (isModelMock()) {
    const target = findMockAsset(id)
    if (payload.name !== undefined) target.name = payload.name.trim()
    if (payload.category !== undefined) target.category = payload.category
    if (payload.tags !== undefined) {
      target.tags = payload.tags.map((t) => t.trim()).filter(Boolean)
    }
    if (payload.description !== undefined) target.description = payload.description.trim()
    if (payload.source !== undefined) target.source = payload.source?.trim() || undefined
    if (payload.coverFile) {
      await deleteModelBlob(target.coverUrl)
      target.coverUrl = await saveModelBlob(`${id}-cover-${Date.now()}`, payload.coverFile)
    } else if (payload.coverUrl !== undefined) {
      if (target.coverUrl !== payload.coverUrl) {
        await deleteModelBlob(target.coverUrl)
      }
      target.coverUrl = payload.coverUrl || undefined
    }
    target.updatedAt = new Date().toISOString()
    persistStore()
    return delay(cloneAsset(target), 100)
  }

  return put<ModelAsset>(`${BASE}/${id}`, payload)
}

/** 删除模型资产并清理本地存储的文件 */
export const deleteModelAsset = async (id: string): Promise<void> => {
  if (isModelMock()) {
    hydrateStore()
    const idx = memoryStore.findIndex((item) => item.id === id)
    if (idx !== -1) {
      const target = memoryStore[idx]!
      await deleteModelBlob(target.coverUrl)
      for (const f of target.files) {
        await deleteModelBlob(f.fileUrl)
      }
      memoryStore.splice(idx, 1)
      persistStore()
    }
    await delay(null, 100)
    return
  }

  await del(`${BASE}/${id}`)
}

/** 向已有模型资产补充上传多个格式文件 */
export const addModelAssetFiles = async (
  assetId: string,
  drafts: ModelAssetFileDraft[],
): Promise<ModelAsset> => {
  if (isModelMock()) {
    const target = findMockAsset(assetId)
    const now = new Date().toISOString()
    for (let i = 0; i < drafts.length; i += 1) {
      const draft = drafts[i]!
      const fileId = `mf-${Date.now()}-${i}-${Math.random().toString(36).slice(2, 5)}`
      const format = draft.format || detectModelFileFormat(draft.file.name)
      const fileUrl = await saveModelBlob(fileId, draft.file)
      target.files.push({
        id: fileId,
        format,
        fileName: draft.file.name,
        fileUrl,
        fileSize: draft.file.size,
        isPreview: false,
        remark: draft.remark?.trim() || undefined,
        createdAt: now,
      })
    }
    syncPreviewUrl(target)
    target.updatedAt = now
    persistStore()
    return delay(cloneAsset(target), 140)
  }

  const form = new FormData()
  drafts.forEach((d) => form.append('files', d.file))
  return post<ModelAsset>(`${BASE}/${assetId}/files`, form)
}

/** 切换默认用于网页 3D 预览的 .glb 文件 */
export const setModelPreviewFile = async (assetId: string, fileId: string): Promise<ModelAsset> => {
  if (isModelMock()) {
    const target = findMockAsset(assetId)
    const file = target.files.find((f) => f.id === fileId && f.format === 'glb')
    if (!file) throw new Error('仅支持将 .glb 文件设为网页 3D 预览')
    target.files.forEach((f) => {
      f.isPreview = f.id === fileId
    })
    syncPreviewUrl(target)
    target.updatedAt = new Date().toISOString()
    persistStore()
    return delay(cloneAsset(target), 80)
  }

  return put<ModelAsset>(`${BASE}/${assetId}/files/${fileId}/preview`, {})
}

/** 删除资产下的某个格式文件 */
export const deleteModelAssetFile = async (assetId: string, fileId: string): Promise<ModelAsset> => {
  if (isModelMock()) {
    const target = findMockAsset(assetId)
    const idx = target.files.findIndex((f) => f.id === fileId)
    if (idx !== -1) {
      const removed = target.files[idx]!
      await deleteModelBlob(removed.fileUrl)
      target.files.splice(idx, 1)
      syncPreviewUrl(target)
      target.updatedAt = new Date().toISOString()
      persistStore()
    }
    return delay(cloneAsset(target), 100)
  }

  return del<ModelAsset>(`${BASE}/${assetId}/files/${fileId}`)
}

/** 添加作品引用记录（例如：发送 3D 截图至定妆、或手动关联作品） */
export const addModelAssetUsage = async (
  assetId: string,
  payload: ModelAssetUsageCreatePayload,
): Promise<ModelAsset> => {
  if (isModelMock()) {
    const target = findMockAsset(assetId)
    const now = new Date().toISOString()
    const usage: ModelAssetUsage = {
      id: `mu-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      workId: payload.workId,
      workTitle: payload.workTitle,
      usageType: payload.usageType,
      targetName: payload.targetName?.trim() || undefined,
      snapshotUrl: payload.snapshotUrl,
      remark: payload.remark?.trim() || undefined,
      createdAt: now,
    }
    target.usages.unshift(usage)
    target.updatedAt = now
    persistStore()
    return delay(cloneAsset(target), 100)
  }

  return post<ModelAsset>(`${BASE}/${assetId}/usages`, payload)
}

/** 移除一条作品引用记录 */
export const removeModelAssetUsage = async (
  assetId: string,
  usageId: string,
): Promise<ModelAsset> => {
  if (isModelMock()) {
    const target = findMockAsset(assetId)
    target.usages = target.usages.filter((u) => u.id !== usageId)
    target.updatedAt = new Date().toISOString()
    persistStore()
    return delay(cloneAsset(target), 80)
  }

  return del<ModelAsset>(`${BASE}/${assetId}/usages/${usageId}`)
}

/** 触发下载某个格式文件（兼容 IndexedDB 本地文件与远程 URL） */
export const downloadModelAssetFile = async (file: ModelAssetFile): Promise<boolean> => {
  if (!file.fileUrl) {
    return false
  }
  let href = file.fileUrl
  let shouldRevoke = false
  if (isIdbUrl(file.fileUrl)) {
    const blob = await getModelBlob(file.fileUrl)
    if (!blob) return false
    href = URL.createObjectURL(blob)
    shouldRevoke = true
  }
  const link = document.createElement('a')
  link.href = href
  link.download = file.fileName
  link.target = '_blank'
  link.rel = 'noopener noreferrer'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  if (shouldRevoke) {
    setTimeout(() => URL.revokeObjectURL(href), 5_000)
  }
  return true
}

/** 将资产中的 idb:// 封面与预览地址解析为浏览器可直接渲染的 URL */
export const resolveAssetUrls = async (asset: ModelAsset) => {
  const [coverUrl, previewGlbUrl] = await Promise.all([
    resolveStoredBlobUrl(asset.coverUrl),
    resolveStoredBlobUrl(asset.previewGlbUrl),
  ])
  return { coverUrl, previewGlbUrl }
}
