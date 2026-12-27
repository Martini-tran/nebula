/**
 * 前端受控并发执行器（用于 AI 多图多线程并发生成，加速定妆与分镜出图）。
 */

const IMAGE_CONCURRENCY_STORAGE_KEY = 'nebula-scribe:image-concurrency'

export const IMAGE_CONCURRENCY_OPTIONS = [
  { label: '单线程 (1)', value: 1 },
  { label: '2 路并发', value: 2 },
  { label: '3 路并发（推荐）', value: 3 },
  { label: '4 路并发', value: 4 },
  { label: '5 路并发', value: 5 },
]

export const loadImageConcurrencyPref = (fallback = 3): number => {
  if (typeof window === 'undefined') return fallback
  try {
    const raw = Number(localStorage.getItem(IMAGE_CONCURRENCY_STORAGE_KEY))
    if (Number.isInteger(raw) && raw >= 1 && raw <= 6) {
      return raw
    }
  } catch {
    // ignore
  }
  return fallback
}

export const saveImageConcurrencyPref = (val: number) => {
  if (typeof window === 'undefined') return
  try {
    const clamped = Math.min(6, Math.max(1, Math.round(val)))
    localStorage.setItem(IMAGE_CONCURRENCY_STORAGE_KEY, String(clamped))
  } catch {
    // ignore
  }
}

export interface ConcurrencyRunOptions<T, R> {
  /** 取消信号（置为 true 后不再启动未开始的新任务） */
  isCancelled?: () => boolean
  onStart?: (item: T, index: number) => void
  onSuccess?: (item: T, result: R, index: number) => void | Promise<void>
  onError?: (item: T, error: unknown, index: number) => void
}

export interface ConcurrencyRunSummary {
  total: number
  succeeded: number
  failed: number
  skipped: number
}

/**
 * 按指定并发度并行消费任务列表，单条失败不中断其他线程。
 */
export async function runWithConcurrency<T, R>(
  items: readonly T[],
  concurrency: number,
  worker: (item: T, index: number) => Promise<R>,
  options: ConcurrencyRunOptions<T, R> = {},
): Promise<ConcurrencyRunSummary> {
  const total = items.length
  const limit = Math.max(1, Math.min(total || 1, Math.round(concurrency || 1)))
  let cursor = 0
  let succeeded = 0
  let failed = 0
  let skipped = 0

  const runWorker = async () => {
    while (true) {
      if (options.isCancelled?.()) {
        return
      }
      const idx = cursor
      cursor += 1
      if (idx >= total) {
        return
      }
      const item = items[idx]!
      options.onStart?.(item, idx)
      try {
        const res = await worker(item, idx)
        succeeded += 1
        await options.onSuccess?.(item, res, idx)
      } catch (err) {
        failed += 1
        options.onError?.(item, err, idx)
      }
    }
  }

  await Promise.all(Array.from({ length: limit }, () => runWorker()))
  skipped = Math.max(0, total - succeeded - failed)
  return { total, succeeded, failed, skipped }
}
