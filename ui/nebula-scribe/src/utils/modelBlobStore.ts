/**
 * 第一期纯前端 3D 模型二进制文件本地持久化（IndexedDB）：
 * 避免 .glb / .fbx / .blend 等大文件撑爆 localStorage 5MB 配额，刷新页面后仍可正常 3D 预览与下载。
 * URL 约定：idb://<key>
 */

const DB_NAME = 'nebula-scribe-model-blobs'
const STORE_NAME = 'files'
const DB_VERSION = 1
const IDB_PREFIX = 'idb://'

const objectUrlCache = new Map<string, string>()

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error('IndexedDB unavailable'))
      return
    }
    const req = indexedDB.open(DB_NAME, DB_VERSION)
    req.onupgradeneeded = () => {
      const db = req.result
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME)
      }
    }
    req.onsuccess = () => resolve(req.result)
    req.onerror = () => reject(req.error ?? new Error('Failed to open IndexedDB'))
  })
}

export function isIdbUrl(url?: string | null): url is string {
  return Boolean(url && url.startsWith(IDB_PREFIX))
}

export async function saveModelBlob(key: string, blob: Blob): Promise<string> {
  const db = await openDb()
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite')
    tx.objectStore(STORE_NAME).put(blob, key)
    tx.oncomplete = () => resolve()
    tx.onerror = () => reject(tx.error ?? new Error('Failed to save blob'))
  })
  const prev = objectUrlCache.get(key)
  if (prev) {
    URL.revokeObjectURL(prev)
    objectUrlCache.delete(key)
  }
  return `${IDB_PREFIX}${key}`
}

export async function getModelBlob(urlOrKey: string): Promise<Blob | null> {
  const key = urlOrKey.startsWith(IDB_PREFIX) ? urlOrKey.slice(IDB_PREFIX.length) : urlOrKey
  try {
    const db = await openDb()
    return await new Promise<Blob | null>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readonly')
      const req = tx.objectStore(STORE_NAME).get(key)
      req.onsuccess = () => resolve((req.result as Blob | undefined) ?? null)
      req.onerror = () => reject(req.error ?? new Error('Failed to read blob'))
    })
  } catch {
    return null
  }
}

export async function resolveStoredBlobUrl(url?: string | null): Promise<string | undefined> {
  if (!url) return undefined
  if (!isIdbUrl(url)) return url
  const key = url.slice(IDB_PREFIX.length)
  const cached = objectUrlCache.get(key)
  if (cached) return cached
  const blob = await getModelBlob(key)
  if (!blob) return undefined
  const objectUrl = URL.createObjectURL(blob)
  objectUrlCache.set(key, objectUrl)
  return objectUrl
}

export async function deleteModelBlob(urlOrKey?: string | null): Promise<void> {
  if (!urlOrKey || !isIdbUrl(urlOrKey)) return
  const key = urlOrKey.slice(IDB_PREFIX.length)
  const cached = objectUrlCache.get(key)
  if (cached) {
    URL.revokeObjectURL(cached)
    objectUrlCache.delete(key)
  }
  try {
    const db = await openDb()
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readwrite')
      tx.objectStore(STORE_NAME).delete(key)
      tx.oncomplete = () => resolve()
      tx.onerror = () => reject(tx.error ?? new Error('Failed to delete blob'))
    })
  } catch {
    // ignore
  }
}

export function dataUrlToBlob(dataUrl: string): Blob {
  const [header, base64 = ''] = dataUrl.split(',')
  const mimeMatch = header?.match(/:(.*?);/)
  const mime = mimeMatch?.[1] || 'image/png'
  const binary = atob(base64)
  const len = binary.length
  const bytes = new Uint8Array(len)
  for (let i = 0; i < len; i += 1) {
    bytes[i] = binary.charCodeAt(i)
  }
  return new Blob([bytes], { type: mime })
}
