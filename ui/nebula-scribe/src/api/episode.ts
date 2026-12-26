import { get, put } from '../utils/request'
import { delay, useMockFor } from './mock'
import {
  mockEpisodeMetaList,
  mockWorkDistributionDefault,
} from '../data/episode'
import type { EntityId } from '../types/work'
import type {
  EpisodeDistributionMeta,
  EpisodePlatformRelease,
  PublishPlatform,
  WorkDistributionConfig,
} from '../types/episode'

/**
 * 剧集生命周期与多平台发行管理接口：
 * - /scribe/works/{workId}/distribution-config
 * - /scribe/works/{workId}/episodes/{episodeId}/distribution
 *
 * 与分镜台共用 StoryboardEpisode，Mock 模式下持久化于 localStorage。
 */
const BASE = '/scribe'
const CONFIG_STORAGE_KEY = 'nebula-scribe:dist-config-mock:v1'
const META_STORAGE_KEY = 'nebula-scribe:episode-meta-mock:v2'

const isEpisodeMock = () => useMockFor('episode')

const configStore = new Map<string, WorkDistributionConfig>()
const metaStore = new Map<string, EpisodeDistributionMeta[]>()

let hydratedConfig = false
let hydratedMeta = false

const cloneConfig = (c: WorkDistributionConfig): WorkDistributionConfig => ({
  ...c,
  enabledPlatforms: [...c.enabledPlatforms],
  defaultHashtags: [...c.defaultHashtags],
})

const cloneMeta = (m: EpisodeDistributionMeta): EpisodeDistributionMeta => ({
  ...m,
  releases: m.releases.map((r) => ({
    ...r,
    hashtags: r.hashtags ? [...r.hashtags] : [],
  })),
})

const persistConfig = () => {
  if (typeof window === 'undefined') return
  try {
    const payload: Record<string, WorkDistributionConfig> = {}
    configStore.forEach((v, k) => {
      payload[k] = v
    })
    localStorage.setItem(CONFIG_STORAGE_KEY, JSON.stringify(payload))
  } catch {
    // ignore
  }
}

const hydrateConfig = () => {
  if (hydratedConfig || typeof window === 'undefined') return
  hydratedConfig = true
  try {
    const raw = localStorage.getItem(CONFIG_STORAGE_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, WorkDistributionConfig>
    Object.entries(parsed).forEach(([k, v]) => {
      if (v) configStore.set(k, cloneConfig(v))
    })
  } catch {
    // ignore
  }
}

const persistMeta = () => {
  if (typeof window === 'undefined') return
  try {
    const payload: Record<string, EpisodeDistributionMeta[]> = {}
    metaStore.forEach((v, k) => {
      payload[k] = v
    })
    localStorage.setItem(META_STORAGE_KEY, JSON.stringify(payload))
  } catch {
    // ignore
  }
}

const hydrateMeta = () => {
  if (hydratedMeta || typeof window === 'undefined') return
  hydratedMeta = true
  try {
    const raw = localStorage.getItem(META_STORAGE_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, EpisodeDistributionMeta[]>
    Object.entries(parsed).forEach(([k, list]) => {
      if (Array.isArray(list)) metaStore.set(k, list.map(cloneMeta))
    })
  } catch {
    // ignore
  }
}

const mockMetaListOf = (workId: EntityId): EpisodeDistributionMeta[] => {
  hydrateMeta()
  const key = String(workId)
  let list = metaStore.get(key)
  if (!list) {
    list = mockEpisodeMetaList.map((m) => cloneMeta({ ...m, workId }))
    metaStore.set(key, list)
  }
  return list
}

/** 获取作品级发行配置 */
export const fetchWorkDistributionConfig = async (
  workId: EntityId,
): Promise<WorkDistributionConfig> => {
  if (isEpisodeMock()) {
    hydrateConfig()
    const key = String(workId)
    let cfg = configStore.get(key)
    if (!cfg) {
      cfg = cloneConfig({ ...mockWorkDistributionDefault, workId })
      configStore.set(key, cfg)
    }
    return delay(cloneConfig(cfg), 90)
  }
  return get<WorkDistributionConfig>(`${BASE}/works/${workId}/distribution-config`)
}

/** 保存作品级发行配置 */
export const saveWorkDistributionConfig = async (
  workId: EntityId,
  body: Omit<WorkDistributionConfig, 'workId' | 'updateTime'>,
): Promise<WorkDistributionConfig> => {
  if (isEpisodeMock()) {
    hydrateConfig()
    const next: WorkDistributionConfig = {
      workId,
      enabledPlatforms: [...body.enabledPlatforms],
      monetizationModel: body.monetizationModel,
      freeEpisodeLimit: body.freeEpisodeLimit,
      filingNumber: body.filingNumber?.trim() || null,
      promoTagline: body.promoTagline?.trim() || null,
      defaultHashtags: [...body.defaultHashtags],
      plannedTotalEpisodes: body.plannedTotalEpisodes,
      updateTime: new Date().toISOString(),
    }
    configStore.set(String(workId), next)
    persistConfig()
    return delay(cloneConfig(next), 90)
  }
  return put<WorkDistributionConfig>(`${BASE}/works/${workId}/distribution-config`, body)
}

/** 获取作品下全部剧集的制片与发行元数据 */
export const fetchEpisodeMetaList = async (
  workId: EntityId,
): Promise<EpisodeDistributionMeta[]> => {
  if (isEpisodeMock()) {
    return delay(mockMetaListOf(workId).map(cloneMeta), 100)
  }
  return get<EpisodeDistributionMeta[]>(`${BASE}/works/${workId}/episodes/distribution`)
}

/** 更新单集的制片阶段、付费属性、排期与各平台发布记录 */
export const saveEpisodeDistributionMeta = async (
  workId: EntityId,
  episodeId: string,
  body: Omit<EpisodeDistributionMeta, 'workId' | 'episodeId' | 'updateTime'>,
): Promise<EpisodeDistributionMeta> => {
  if (isEpisodeMock()) {
    const list = mockMetaListOf(workId)
    const next: EpisodeDistributionMeta = {
      workId,
      episodeId,
      stage: body.stage,
      accessType: body.accessType,
      plannedReleaseDate: body.plannedReleaseDate?.trim() || null,
      coverUrl: body.coverUrl ?? null,
      coverTitle: body.coverTitle?.trim() || null,
      producerNote: body.producerNote?.trim() || null,
      releases: body.releases.map((r) => ({
        ...r,
        hashtags: r.hashtags ? [...r.hashtags] : [],
      })),
      updateTime: new Date().toISOString(),
    }
    const idx = list.findIndex((item) => item.episodeId === episodeId)
    if (idx === -1) list.push(next)
    else list.splice(idx, 1, next)
    persistMeta()
    return delay(cloneMeta(next), 90)
  }
  return put<EpisodeDistributionMeta>(
    `${BASE}/works/${workId}/episodes/${episodeId}/distribution`,
    body,
  )
}

/** 构造缺失剧集元数据的默认兜底对象（保证新建分镜集时自动拥有发行状态） */
export const createDefaultEpisodeMeta = (
  workId: EntityId,
  episodeId: string,
  episodeNo: number,
  config: WorkDistributionConfig | null,
): EpisodeDistributionMeta => {
  const platforms: PublishPlatform[] = config?.enabledPlatforms ?? ['hongguo', 'douyin']
  const freeLimit = config?.freeEpisodeLimit ?? 10
  return {
    episodeId,
    workId,
    stage: 'planning',
    accessType: episodeNo <= freeLimit ? 'free' : 'paid',
    plannedReleaseDate: null,
    coverUrl: null,
    coverTitle: null,
    producerNote: null,
    releases: platforms.map((platform) => ({
      platform,
      status: 'unscheduled',
      hashtags: config?.defaultHashtags ? [...config.defaultHashtags] : [],
    })),
    updateTime: new Date().toISOString(),
  }
}

/** 获取单集在指定平台的发布记录（不存在则回退未排期） */
export const getReleaseOfPlatform = (
  meta: EpisodeDistributionMeta,
  platform: PublishPlatform,
): EpisodePlatformRelease => {
  const found = meta.releases.find((r) => r.platform === platform)
  if (found) return found
  return {
    platform,
    status: 'unscheduled',
    hashtags: [],
  }
}
