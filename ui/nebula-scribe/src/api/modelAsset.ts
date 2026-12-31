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
  DEFAULT_MODEL_SCHEMA,
  detectModelFileFormat,
  type ModelAsset,
  type ModelAssetFile,
  type ModelAssetFileDraft,
  type ModelAssetQuery,
  type ModelAssetSavePayload,
  type ModelAssetUsage,
  type ModelAssetUsageCreatePayload,
  type ModelCategorySavePayload,
  type ModelFacetSavePayload,
  type ModelSchema,
} from '../types/modelAsset'

/**
 * 全局 3D 模型资产库接口契约（PostgreSQL 独立建模后端）：
 * - GET    /scribe/models/schema
 * - POST   /scribe/models/schema/categories
 * - DELETE /scribe/models/schema/categories/{id}
 * - POST   /scribe/models/schema/facets
 * - DELETE /scribe/models/schema/facets/{id}
 * - GET    /scribe/models
 * - GET    /scribe/models/{id}
 * - POST   /scribe/models
 * - PUT    /scribe/models/{id}
 * - DELETE /scribe/models/{id}
 * - POST   /scribe/models/{id}/cover
 * - POST   /scribe/models/{id}/files
 * - PUT    /scribe/models/{id}/files/{fileId}/preview
 * - DELETE /scribe/models/{id}/files/{fileId}
 * - POST   /scribe/models/{id}/usages
 * - DELETE /scribe/models/{id}/usages/{usageId}
 */
const BASE = '/scribe/models'
const STORAGE_KEY = 'nebula-scribe:model-assets:v2'
const LEGACY_STORAGE_KEY = 'nebula-scribe:model-assets:v1'
const SCHEMA_STORAGE_KEY = 'nebula-scribe:model-schema:v1'

const isModelMock = () => useMockFor('models')

let hydrated = false
let memoryStore: ModelAsset[] = []
let schemaHydrated = false
let memorySchema: ModelSchema = cloneSchema(DEFAULT_MODEL_SCHEMA)

function cloneSchema(schema: ModelSchema): ModelSchema {
  return {
    categories: schema.categories.map((c) => ({ ...c })),
    facets: schema.facets.map((f) => ({
      ...f,
      categories: [...f.categories],
      options: f.options.map((o) => ({ ...o })),
    })),
  }
}

const cloneAsset = (asset: ModelAsset): ModelAsset => ({
  ...asset,
  facets: asset.facets ? { ...asset.facets } : undefined,
  tags: [...asset.tags],
  files: asset.files.map((f) => ({ ...f })),
  usages: asset.usages.map((u) => ({ ...u })),
})

const persistSchema = () => {
  if (typeof window === 'undefined') return
  try {
    localStorage.setItem(SCHEMA_STORAGE_KEY, JSON.stringify(memorySchema))
  } catch {
    // ignore
  }
}

const hydrateSchema = () => {
  if (schemaHydrated) return
  schemaHydrated = true
  if (typeof window !== 'undefined') {
    try {
      const raw = localStorage.getItem(SCHEMA_STORAGE_KEY)
      if (raw) {
        const parsed = JSON.parse(raw) as ModelSchema
        if (parsed && Array.isArray(parsed.categories) && Array.isArray(parsed.facets)) {
          memorySchema = cloneSchema(parsed)
          return
        }
      }
    } catch {
      // ignore
    }
  }
  memorySchema = cloneSchema(DEFAULT_MODEL_SCHEMA)
  persistSchema()
}

const persistStore = () => {
  if (typeof window === 'undefined') return
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(memoryStore))
  } catch {
    // ignore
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
      const legacyRaw = localStorage.getItem(LEGACY_STORAGE_KEY)
      if (legacyRaw) {
        const legacyParsed = JSON.parse(legacyRaw) as ModelAsset[]
        if (Array.isArray(legacyParsed)) {
          const defaultIds = new Set(mockModelAssets.map((m) => m.id))
          const userUploaded = legacyParsed.filter((item) => !defaultIds.has(item.id))
          memoryStore = [...userUploaded.map(cloneAsset), ...mockModelAssets.map(cloneAsset)]
          persistStore()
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

// =========================================================================
// 动态分类与筛选维度 Schema 接口
// =========================================================================

export const fetchModelSchema = async (includeDisabled = false): Promise<ModelSchema> => {
  if (isModelMock()) {
    hydrateSchema()
    const copy = cloneSchema(memorySchema)
    if (!includeDisabled) {
      copy.categories = copy.categories.filter((c) => c.enabled !== false)
      copy.facets = copy.facets.filter((f) => f.enabled !== false)
    }
    copy.categories.sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
    copy.facets.sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
    return delay(copy, 60)
  }

  return get<ModelSchema>(`${BASE}/schema`, {
    params: { includeDisabled },
  })
}

export const saveModelCategory = async (
  payload: ModelCategorySavePayload,
): Promise<ModelSchema> => {
  if (isModelMock()) {
    hydrateSchema()
    const code = payload.code.trim()
    const duplicate = memorySchema.categories.find(
      (c) => c.value === code && c.id !== payload.id,
    )
    if (duplicate) throw new Error(`分类编码已存在：${code}`)
    if (payload.id) {
      const target = memorySchema.categories.find((c) => c.id === payload.id)
      if (!target) throw new Error('分类不存在')
      target.value = code
      target.label = payload.label.trim()
      target.icon = payload.icon?.trim() || 'lucide:box'
      target.sortOrder = payload.sortOrder ?? 100
      target.enabled = payload.enabled ?? true
    } else {
      const nextId = Math.max(0, ...memorySchema.categories.map((c) => c.id ?? 0)) + 1
      memorySchema.categories.push({
        id: nextId,
        value: code,
        label: payload.label.trim(),
        icon: payload.icon?.trim() || 'lucide:box',
        sortOrder: payload.sortOrder ?? 100,
        enabled: payload.enabled ?? true,
      })
    }
    persistSchema()
    return fetchModelSchema(true)
  }

  return post<ModelSchema>(`${BASE}/schema/categories`, payload)
}

export const deleteModelCategory = async (id: number): Promise<ModelSchema> => {
  if (isModelMock()) {
    hydrateSchema()
    memorySchema.categories = memorySchema.categories.filter((c) => c.id !== id)
    persistSchema()
    return fetchModelSchema(true)
  }

  return del<ModelSchema>(`${BASE}/schema/categories/${id}`)
}

export const saveModelFacet = async (payload: ModelFacetSavePayload): Promise<ModelSchema> => {
  if (isModelMock()) {
    hydrateSchema()
    const key = payload.key.trim()
    const duplicate = memorySchema.facets.find((f) => f.key === key && f.id !== payload.id)
    if (duplicate) throw new Error(`维度编码已存在：${key}`)
    const cleanOptions = payload.options
      .filter((o) => o.value.trim() && o.label.trim())
      .map((o) => ({ value: o.value.trim(), label: o.label.trim() }))
    if (payload.id) {
      const target = memorySchema.facets.find((f) => f.id === payload.id)
      if (!target) throw new Error('筛选维度不存在')
      target.key = key
      target.label = payload.label.trim()
      target.categories = [...payload.categories]
      target.options = cleanOptions
      target.sortOrder = payload.sortOrder ?? 100
      target.enabled = payload.enabled ?? true
    } else {
      const nextId = Math.max(0, ...memorySchema.facets.map((f) => f.id ?? 0)) + 1
      memorySchema.facets.push({
        id: nextId,
        key,
        label: payload.label.trim(),
        categories: [...payload.categories],
        options: cleanOptions,
        sortOrder: payload.sortOrder ?? 100,
        enabled: payload.enabled ?? true,
      })
    }
    persistSchema()
    return fetchModelSchema(true)
  }

  return post<ModelSchema>(`${BASE}/schema/facets`, payload)
}

export const deleteModelFacet = async (id: number): Promise<ModelSchema> => {
  if (isModelMock()) {
    hydrateSchema()
    memorySchema.facets = memorySchema.facets.filter((f) => f.id !== id)
    persistSchema()
    return fetchModelSchema(true)
  }

  return del<ModelSchema>(`${BASE}/schema/facets/${id}`)
}

// =========================================================================
// 3D 模型资产 CRUD 与多格式文件管理
// =========================================================================

/** 查询全局 3D 模型资产列表 */
export const fetchModelAssets = async (query: ModelAssetQuery = {}): Promise<ModelAsset[]> => {
  if (isModelMock()) {
    hydrateStore()
    let list = memoryStore.map(cloneAsset)
    if (query.category && query.category !== 'all') {
      list = list.filter((item) => item.category === query.category)
    }
    if (query.facets) {
      for (const [facetKey, allowedValues] of Object.entries(query.facets)) {
        if (!allowedValues || allowedValues.length === 0) continue
        list = list.filter((item) => {
          const val = item.facets?.[facetKey]
          return Boolean(val && allowedValues.includes(val))
        })
      }
    }
    if (query.formats && query.formats.length > 0) {
      list = list.filter((item) =>
        item.files.some((f) => query.formats!.includes(f.format)),
      )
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

  const params: Record<string, unknown> = {}
  if (query.category && query.category !== 'all') params.category = query.category
  if (query.facets && Object.keys(query.facets).length > 0) {
    params.facetsJson = JSON.stringify(query.facets)
  }
  if (query.formats && query.formats.length > 0) {
    params.formats = query.formats.join(',')
  }
  if (query.keyword?.trim()) params.keyword = query.keyword.trim()
  if (query.workId) params.workId = query.workId
  if (query.onlyPreviewable) params.onlyPreviewable = true

  return get<ModelAsset[]>(BASE, { params })
}

/** 获取单个模型资产详情 */
export const fetchModelAssetDetail = async (id: string): Promise<ModelAsset> => {
  if (isModelMock()) {
    return delay(cloneAsset(findMockAsset(id)), 80)
  }
  return get<ModelAsset>(`${BASE}/${id}`)
}

/** 上传/更新封面图 */
export const uploadModelAssetCover = async (
  assetId: string,
  coverFile: File,
): Promise<ModelAsset> => {
  if (isModelMock()) {
    const target = findMockAsset(assetId)
    await deleteModelBlob(target.coverUrl)
    target.coverUrl = await saveModelBlob(`${assetId}-cover-${Date.now()}`, coverFile)
    target.updatedAt = new Date().toISOString()
    persistStore()
    return delay(cloneAsset(target), 100)
  }
  const form = new FormData()
  form.append('file', coverFile)
  return post<ModelAsset>(`${BASE}/${assetId}/cover`, form)
}

/** 新建 3D 模型资产（支持同时挂载封面与多格式文件） */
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

    const cleanFacets: Record<string, string> = {}
    if (payload.facets) {
      for (const [k, v] of Object.entries(payload.facets)) {
        if (v && v.trim()) cleanFacets[k] = v.trim()
      }
    }

    const created: ModelAsset = {
      id: assetId,
      name: payload.name.trim(),
      category: payload.category,
      facets: Object.keys(cleanFacets).length > 0 ? cleanFacets : undefined,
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

  let created = await post<ModelAsset>(BASE, {
    name: payload.name,
    category: payload.category,
    facets: payload.facets,
    tags: payload.tags,
    description: payload.description,
    source: payload.source,
    coverUrl: payload.coverUrl,
  })
  if (payload.coverFile) {
    created = await uploadModelAssetCover(created.id, payload.coverFile)
  }
  if (payload.files?.length) {
    created = await addModelAssetFiles(created.id, payload.files)
  }
  return created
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
    if (payload.facets !== undefined) {
      const cleanFacets: Record<string, string> = {}
      for (const [k, v] of Object.entries(payload.facets)) {
        if (v && v.trim()) cleanFacets[k] = v.trim()
      }
      target.facets = Object.keys(cleanFacets).length > 0 ? cleanFacets : undefined
    }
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

  let updated: ModelAsset | null = null
  const hasMetaUpdate =
    payload.name !== undefined ||
    payload.category !== undefined ||
    payload.facets !== undefined ||
    payload.tags !== undefined ||
    payload.description !== undefined ||
    payload.source !== undefined ||
    payload.coverUrl !== undefined

  if (hasMetaUpdate) {
    updated = await put<ModelAsset>(`${BASE}/${id}`, {
      name: payload.name,
      category: payload.category,
      facets: payload.facets,
      tags: payload.tags,
      description: payload.description,
      source: payload.source,
      coverUrl: payload.coverUrl,
    })
  }
  if (payload.coverFile) {
    updated = await uploadModelAssetCover(id, payload.coverFile)
  }
  return updated ?? fetchModelAssetDetail(id)
}

/** 删除模型资产 */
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
  drafts.forEach((d) => {
    form.append('files', d.file)
    form.append('remarks', d.remark?.trim() ?? '')
  })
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
    target.previewGlbUrl = file.fileUrl
    target.updatedAt = new Date().toISOString()
    persistStore()
    return delay(cloneAsset(target), 80)
  }

  return put<ModelAsset>(`${BASE}/${assetId}/files/${fileId}/preview`)
}

/** 删除某个模型文件 */
export const deleteModelAssetFile = async (assetId: string, fileId: string): Promise<ModelAsset> => {
  if (isModelMock()) {
    const target = findMockAsset(assetId)
    const file = target.files.find((f) => f.id === fileId)
    if (file) {
      await deleteModelBlob(file.fileUrl)
      target.files = target.files.filter((f) => f.id !== fileId)
      syncPreviewUrl(target)
      target.updatedAt = new Date().toISOString()
      persistStore()
    }
    return delay(cloneAsset(target), 80)
  }

  return del<ModelAsset>(`${BASE}/${assetId}/files/${fileId}`)
}

/** 添加作品引用记录（例如 3D 视角截图发送到定妆/分镜，或手动关联作品） */
export const addModelAssetUsage = async (
  assetId: string,
  payload: ModelAssetUsageCreatePayload,
): Promise<ModelAsset> => {
  if (isModelMock()) {
    const target = findMockAsset(assetId)
    const usage: ModelAssetUsage = {
      id: `mu-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
      workId: payload.workId,
      workTitle: payload.workTitle,
      usageType: payload.usageType,
      targetName: payload.targetName?.trim() || undefined,
      snapshotUrl: payload.snapshotUrl,
      remark: payload.remark?.trim() || undefined,
      createdAt: new Date().toISOString(),
    }
    target.usages.unshift(usage)
    target.updatedAt = usage.createdAt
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

/** 触发单个模型文件下载（兼容 IndexedDB 本地文件与 HTTP 远程直链） */
export const downloadModelAssetFile = async (file: ModelAssetFile): Promise<boolean> => {
  if (!file.fileUrl) {
    return false
  }
  if (isIdbUrl(file.fileUrl)) {
    const blob = await getModelBlob(file.fileUrl)
    if (!blob) return false
    const url = URL.createObjectURL(blob)
    triggerAnchorDownload(url, file.fileName)
    setTimeout(() => URL.revokeObjectURL(url), 5000)
    return true
  }
  triggerAnchorDownload(file.fileUrl, file.fileName)
  return true
}

/** 解析资产中可能存储在 IndexedDB 的封面与预览 .glb URL */
export const resolveAssetUrls = async (
  asset: ModelAsset,
): Promise<{ coverUrl?: string; previewGlbUrl?: string }> => {
  const [coverUrl, previewGlbUrl] = await Promise.all([
    resolveStoredBlobUrl(asset.coverUrl),
    resolveStoredBlobUrl(asset.previewGlbUrl),
  ])
  return { coverUrl, previewGlbUrl }
}

function triggerAnchorDownload(href: string, fileName: string) {
  const a = document.createElement('a')
  a.href = href
  a.download = fileName
  a.target = '_blank'
  a.rel = 'noopener noreferrer'
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
}
