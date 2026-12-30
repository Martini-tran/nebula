import { del, get, post, put, ApiError } from '../utils/request'
import { delay, useMockFor } from './mock'
import { mockStoryboardEpisodes } from '../data/storyboard'
import type { EntityId } from '../types/work'
import type { LoreEntry } from '../types/lore'
import type {
  CharacterImageGroup,
  CharacterVoiceProfile,
  WorkStyleBible,
} from '../types/casting'
import {
  CAMERA_ANGLE_LABEL,
  DEFAULT_SHOT_VIDEO_CONFIG,
  SHOT_SIZE_LABEL,
  type CameraMove,
  type EpisodeSaveRequest,
  type MotionSpeed,
  type PacingCheckItem,
  type ShotTake,
  type ShotVideoConfig,
  type StoryboardEpisode,
  type StoryboardShot,
} from '../types/storyboard'

/**
 * 短剧分镜台接口：/scribe/works/{workId}/storyboard/episodes。
 * 现阶段走 Mock（useMockFor('storyboard')）并在 localStorage 持久化，后端落表后可直接切换。
 */
const BASE = '/scribe'
const STORAGE_KEY = 'nebula-scribe:storyboard-mock:v2'

const isStoryboardMock = () => useMockFor('storyboard')

const mockStore = new Map<string, StoryboardEpisode[]>()
let hydrated = false

const cloneShot = (shot: StoryboardShot): StoryboardShot => ({
  ...shot,
  sourceParagraphs: [...shot.sourceParagraphs],
  characterBindings: shot.characterBindings.map((b) => ({ ...b })),
  itemIds: [...shot.itemIds],
  videoConfig: shot.videoConfig ? { ...shot.videoConfig } : null,
  takes: shot.takes.map((t) => ({ ...t })),
})

const cloneEpisode = (ep: StoryboardEpisode): StoryboardEpisode => ({
  ...ep,
  chapterIds: [...ep.chapterIds],
  timelineEventIds: [...ep.timelineEventIds],
  shots: ep.shots.map(cloneShot).sort((a, b) => a.sortOrder - b.sortOrder),
})

const persistStore = () => {
  if (typeof window === 'undefined') return
  try {
    const payload: Record<string, StoryboardEpisode[]> = {}
    mockStore.forEach((episodes, key) => {
      payload[key] = episodes
    })
    localStorage.setItem(STORAGE_KEY, JSON.stringify(payload))
  } catch {
    // 超出 localStorage 配额时保持内存态可用
  }
}

const hydrateStore = () => {
  if (hydrated || typeof window === 'undefined') return
  hydrated = true
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, StoryboardEpisode[]>
    Object.entries(parsed).forEach(([key, list]) => {
      if (Array.isArray(list)) {
        mockStore.set(key, list.map(cloneEpisode))
      }
    })
  } catch {
    // ignore
  }
}

const mockEpisodesOf = (workId: EntityId): StoryboardEpisode[] => {
  hydrateStore()
  const key = String(workId)
  let list = mockStore.get(key)
  if (!list) {
    const numId = Number(workId)
    const exact = mockStoryboardEpisodes.filter((ep) => String(ep.workId) === key)
    const source = exact.length > 0 ? exact : mockStoryboardEpisodes
    list = source.map((ep) => {
      const cloned = cloneEpisode(ep)
      cloned.workId = workId
      if (Number.isFinite(numId) && numId !== 1) {
        cloned.chapterIds = cloned.chapterIds.map((cid) => numId * 1000 + (Number(cid) % 1000))
        cloned.shots.forEach((s) => {
          if (s.sourceChapterId) {
            s.sourceChapterId = numId * 1000 + (Number(s.sourceChapterId) % 1000)
          }
        })
      }
      return cloned
    })
    mockStore.set(key, list)
  }
  return list
}

const findMockEpisode = (workId: EntityId, episodeId: string): StoryboardEpisode => {
  const ep = mockEpisodesOf(workId).find((item) => item.id === episodeId)
  if (!ep) throw new ApiError('分镜集不存在', 404)
  return ep
}

/** 获取某作品的全部短剧分镜集 */
export const fetchStoryboardEpisodes = async (workId: EntityId): Promise<StoryboardEpisode[]> => {
  if (isStoryboardMock()) {
    const list = mockEpisodesOf(workId)
      .slice()
      .sort((a, b) => a.episodeNo - b.episodeNo)
      .map((ep) => {
        const cloned = cloneEpisode(ep)
        cloned.shotCount = cloned.shots.length
        cloned.totalDurationSec = cloned.shots.reduce((s, i) => s + i.durationSec, 0)
        cloned.shotsLoaded = true
        return cloned
      })
    return delay(list, 130)
  }
  return get<StoryboardEpisode[]>(`${BASE}/works/${workId}/storyboard/episodes`)
}

/**
 * 精简首屏获取某作品的分镜集列表：
 * 所有分镜集均带回镜头数与累计时长统计，仅展开当前活跃单集的镜头明细，显著降低首屏传输体积。
 */
export const fetchStoryboardEpisodesLite = async (
  workId: EntityId,
  activeEpisodeId?: string,
): Promise<StoryboardEpisode[]> => {
  if (isStoryboardMock()) {
    const list = mockEpisodesOf(workId)
      .slice()
      .sort((a, b) => a.episodeNo - b.episodeNo)
    const targetId =
      activeEpisodeId && list.some((ep) => ep.id === activeEpisodeId)
        ? activeEpisodeId
        : list[0]?.id
    const mapped = list.map((ep) => {
      const cloned = cloneEpisode(ep)
      const shotCount = cloned.shots.length
      const totalDurationSec = cloned.shots.reduce((s, i) => s + i.durationSec, 0)
      if (cloned.id === targetId) {
        return { ...cloned, shotCount, totalDurationSec, shotsLoaded: true }
      }
      return { ...cloned, shots: [], shotCount, totalDurationSec, shotsLoaded: false }
    })
    return delay(mapped, 90)
  }
  const params: Record<string, string | boolean> = { lite: true }
  if (activeEpisodeId && /^\d+$/.test(activeEpisodeId)) {
    params.activeEpisodeId = activeEpisodeId
  }
  return get<StoryboardEpisode[]>(`${BASE}/works/${workId}/storyboard/episodes`, { params })
}

/** 按需获取单个分镜集及其完整有序镜头明细（切换剧集标签时调用） */
export const fetchStoryboardEpisodeDetail = async (
  workId: EntityId,
  episodeId: string,
): Promise<StoryboardEpisode> => {
  if (isStoryboardMock()) {
    const cloned = cloneEpisode(findMockEpisode(workId, episodeId))
    cloned.shotCount = cloned.shots.length
    cloned.totalDurationSec = cloned.shots.reduce((s, i) => s + i.durationSec, 0)
    cloned.shotsLoaded = true
    return delay(cloned, 80)
  }
  return get<StoryboardEpisode>(`${BASE}/works/${workId}/storyboard/episodes/${episodeId}`)
}

/** 新建分镜集 */
export const createStoryboardEpisode = async (
  workId: EntityId,
  body: EpisodeSaveRequest,
): Promise<StoryboardEpisode> => {
  if (isStoryboardMock()) {
    const list = mockEpisodesOf(workId)
    const created: StoryboardEpisode = {
      id: `ep-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
      workId,
      episodeNo: body.episodeNo,
      title: body.title.trim(),
      chapterIds: [...body.chapterIds],
      timelineEventIds: [...body.timelineEventIds],
      aspectRatio: body.aspectRatio,
      targetDurationSec: body.targetDurationSec,
      hook: body.hook?.trim() || null,
      climax: body.climax?.trim() || null,
      cliffhanger: body.cliffhanger?.trim() || null,
      shots: [],
      updateTime: new Date().toISOString(),
    }
    list.push(created)
    persistStore()
    return delay(cloneEpisode(created), 120)
  }
  return post<StoryboardEpisode>(`${BASE}/works/${workId}/storyboard/episodes`, body)
}

/** 更新分镜集基本信息 */
export const updateStoryboardEpisode = async (
  workId: EntityId,
  episodeId: string,
  body: Partial<EpisodeSaveRequest>,
): Promise<StoryboardEpisode> => {
  if (isStoryboardMock()) {
    const ep = findMockEpisode(workId, episodeId)
    if (body.episodeNo !== undefined) ep.episodeNo = body.episodeNo
    if (body.title !== undefined) ep.title = body.title.trim()
    if (body.chapterIds !== undefined) ep.chapterIds = [...body.chapterIds]
    if (body.timelineEventIds !== undefined) ep.timelineEventIds = [...body.timelineEventIds]
    if (body.aspectRatio !== undefined) ep.aspectRatio = body.aspectRatio
    if (body.targetDurationSec !== undefined) ep.targetDurationSec = body.targetDurationSec
    if (body.hook !== undefined) ep.hook = body.hook.trim() || null
    if (body.climax !== undefined) ep.climax = body.climax.trim() || null
    if (body.cliffhanger !== undefined) ep.cliffhanger = body.cliffhanger.trim() || null
    ep.updateTime = new Date().toISOString()
    persistStore()
    return delay(cloneEpisode(ep), 100)
  }
  return put<StoryboardEpisode>(`${BASE}/works/${workId}/storyboard/episodes/${episodeId}`, body)
}

/** 删除分镜集 */
export const deleteStoryboardEpisode = async (workId: EntityId, episodeId: string): Promise<void> => {
  if (isStoryboardMock()) {
    const list = mockEpisodesOf(workId)
    const idx = list.findIndex((item) => item.id === episodeId)
    if (idx !== -1) {
      list.splice(idx, 1)
      persistStore()
    }
    await delay(null, 100)
    return
  }
  await del(`${BASE}/works/${workId}/storyboard/episodes/${episodeId}`)
}

/** 整集保存镜头列表（增删改、重排、抽卡版本变更均复用此原子更新，保持顺序稳定） */
export const saveEpisodeShots = async (
  workId: EntityId,
  episodeId: string,
  shots: StoryboardShot[],
): Promise<StoryboardEpisode> => {
  if (isStoryboardMock()) {
    const ep = findMockEpisode(workId, episodeId)
    ep.shots = shots.map((s, idx) => ({
      ...cloneShot(s),
      sortOrder: (idx + 1) * 1000,
      updateTime: s.updateTime ?? new Date().toISOString(),
    }))
    ep.updateTime = new Date().toISOString()
    persistStore()
    return delay(cloneEpisode(ep), 90)
  }
  return put<StoryboardEpisode>(`${BASE}/works/${workId}/storyboard/episodes/${episodeId}/shots`, {
    shots,
  })
}

/** 绑定或清除单集整集成片 MP4 直链 */
export const saveEpisodeFinalVideo = async (
  workId: EntityId,
  episodeId: string,
  finalVideoUrl: string | null,
  durationSec?: number,
): Promise<StoryboardEpisode> => {
  if (isStoryboardMock()) {
    const ep = findMockEpisode(workId, episodeId)
    ep.finalVideoUrl = finalVideoUrl
    ep.finalVideoDurationSec = finalVideoUrl ? (durationSec ?? null) : null
    ep.finalVideoUpdatedAt = finalVideoUrl ? new Date().toISOString() : null
    ep.updateTime = new Date().toISOString()
    persistStore()
    return delay(cloneEpisode(ep), 80)
  }
  return put<StoryboardEpisode>(`${BASE}/works/${workId}/storyboard/episodes/${episodeId}/final-video`, {
    finalVideoUrl,
    durationSec,
  })
}

// ----------------------------------------------------------------- 资深 AI 编导纯函数工具集

/** 镜头序号格式化：0 -> S01 */
export const formatShotCode = (index: number) => `S${String(index + 1).padStart(2, '0')}`

/** 取单镜当前选定入片的 Take（兜底首张） */
export const getSelectedTake = (shot: StoryboardShot): ShotTake | null =>
  shot.takes.find((t) => t.selected) ?? shot.takes[0] ?? null

/** 计算台词有效字符数（剔除空白与纯标点） */
export const countDialogueChars = (dialogue?: string | null): number => {
  if (!dialogue) return 0
  return dialogue.replace(/[\s，。！？、；：“”‘’"'—….,!?;:()（）]/g, '').length
}

/**
 * 估算台词朗读所需秒数：
 * 优先采用说话人在「视觉定妆 -> 角色音色卡」里配置的基准语速，缺省按短剧常见 4.5 字/秒。
 */
export const estimateDialogueSeconds = (
  shot: StoryboardShot,
  voices: CharacterVoiceProfile[],
): { chars: number; rate: number; estimatedSec: number; isOverrun: boolean } => {
  if (shot.voiceMode === 'silent' || !shot.dialogue?.trim()) {
    return { chars: 0, rate: 4.5, estimatedSec: 0, isOverrun: false }
  }
  const chars = countDialogueChars(shot.dialogue)
  const speakerVoice = shot.speakerId
    ? voices.find((v) => String(v.characterId) === String(shot.speakerId))
    : null
  const rate = speakerVoice?.speakingRate || 4.5
  const estimatedSec = Number((chars / rate).toFixed(1))
  // 留 0.4s 呼吸余量，超出设定镜长则预警
  const isOverrun = estimatedSec > shot.durationSec + 0.3
  return { chars, rate, estimatedSec, isOverrun }
}

/** 资深 AI 编导「短剧节奏体检」 */
export const runPacingDiagnostics = (
  episode: StoryboardEpisode,
  voices: CharacterVoiceProfile[],
): PacingCheckItem[] => {
  const shots = episode.shots
  const items: PacingCheckItem[] = []

  if (shots.length === 0) {
    return [
      {
        id: 'empty',
        level: 'warn',
        title: '尚未拆镜',
        detail: '可从左侧「小说原文」勾选段落一键转镜头，或手动新建镜头。',
      },
    ]
  }

  // 1. 黄金 3~5 秒钩子检查
  const firstShot = shots[0]!
  const hasOpeningHook = firstShot.beatType === 'hook' || firstShot.tension >= 4
  items.push({
    id: 'hook',
    level: hasOpeningHook && firstShot.durationSec <= 5 ? 'ok' : 'warn',
    title: hasOpeningHook ? '黄金开篇钩子就位' : '开篇缺少强钩子',
    detail: hasOpeningHook
      ? `S01（${firstShot.durationSec}s · 张力 ${firstShot.tension}）在前 5 秒内即切入悬念/情绪。`
      : '建议将 S01 设为「黄金钩子」且张力 ≥ 4、时长 ≤ 5s，避免观众划走。',
  })

  // 2. 连续平淡预警（连续 3 镜张力 ≤ 2）
  let flatStreak = 0
  let maxFlatStart = -1
  shots.forEach((s, idx) => {
    if (s.tension <= 2) {
      flatStreak += 1
      if (flatStreak === 3 && maxFlatStart === -1) maxFlatStart = idx - 2
    } else {
      flatStreak = 0
    }
  })
  items.push({
    id: 'flat',
    level: maxFlatStart === -1 ? 'ok' : 'warn',
    title: maxFlatStart === -1 ? '中段张力起伏健康' : '存在连续平淡段',
    detail:
      maxFlatStart === -1
        ? '未发现连续 3 镜以上低张力铺垫，节奏紧凑。'
        : `从 ${formatShotCode(maxFlatStart)} 起连续 3 镜张力 ≤ 2，建议压缩铺垫或提前抛冲突。`,
  })

  // 3. 集尾卡点检查
  const lastShot = shots[shots.length - 1]!
  const hasCliff = lastShot.beatType === 'cliffhanger' || lastShot.tension >= 4
  items.push({
    id: 'cliffhanger',
    level: hasCliff ? 'ok' : 'warn',
    title: hasCliff ? '集尾卡点明确' : '集尾悬念偏弱',
    detail: hasCliff
      ? `尾镜 ${formatShotCode(shots.length - 1)} 落在「张力 ${lastShot.tension}」，利于引导追看下集。`
      : '建议最后一镜落在反转/悬念（节拍选「集尾卡点」、张力 ≥ 4）。',
  })

  // 4. 语速与台词超时检查
  const overrunCodes: string[] = []
  shots.forEach((s, idx) => {
    if (estimateDialogueSeconds(s, voices).isOverrun) {
      overrunCodes.push(formatShotCode(idx))
    }
  })
  items.push({
    id: 'speech',
    level: overrunCodes.length === 0 ? 'ok' : 'error',
    title: overrunCodes.length === 0 ? '台词语速全部匹配镜长' : `${overrunCodes.length} 镜台词超速预警`,
    detail:
      overrunCodes.length === 0
        ? '所有镜头对白字数均在设定秒数内可从容念完。'
        : `${overrunCodes.join('、')} 的台词估算时长超过镜长，建议加长秒数、拆镜或精简台词。`,
  })

  // 5. 总时长区间
  const totalSec = shots.reduce((sum, s) => sum + s.durationSec, 0)
  const diff = Math.abs(totalSec - episode.targetDurationSec)
  items.push({
    id: 'duration',
    level: diff <= Math.max(8, episode.targetDurationSec * 0.25) ? 'ok' : 'warn',
    title: `本集总时长 ${totalSec}s`,
    detail: `目标集长 ${episode.targetDurationSec}s（共 ${shots.length} 镜，均镜 ${(totalSec / shots.length).toFixed(1)}s）。`,
  })

  return items
}

/** 规范化单镜生视频控速与防漂移配置 */
export const normalizeShotVideoConfig = (
  cfg?: Partial<ShotVideoConfig> | null,
): ShotVideoConfig => ({
  mode: cfg?.mode ?? DEFAULT_SHOT_VIDEO_CONFIG.mode,
  speed: cfg?.speed ?? DEFAULT_SHOT_VIDEO_CONFIG.speed,
  motionStrength:
    typeof cfg?.motionStrength === 'number'
      ? Math.max(0.1, Math.min(1, Number(cfg.motionStrength.toFixed(2))))
      : DEFAULT_SHOT_VIDEO_CONFIG.motionStrength,
  imageFidelity:
    typeof cfg?.imageFidelity === 'number'
      ? Math.max(0.1, Math.min(1, Number(cfg.imageFidelity.toFixed(2))))
      : DEFAULT_SHOT_VIDEO_CONFIG.imageFidelity,
  promptLang: cfg?.promptLang ?? DEFAULT_SHOT_VIDEO_CONFIG.promptLang,
  stabilityAnchor: cfg?.stabilityAnchor?.trim() || null,
  attachCastingRefs: cfg?.attachCastingRefs ?? DEFAULT_SHOT_VIDEO_CONFIG.attachCastingRefs,
})

const NON_EAST_ASIAN_PATTERN =
  /(european|caucasian|western|british|french|german|italian|american|russian|nordic|blonde|blue eyes|green eyes|欧洲|欧美|西方|白人|金发|碧眼|蓝眼|混血|斯拉夫|维多利亚)/i

/** 检测本镜头绑定角色或描述是否包含欧美/非东亚特征（用于 auto 语言路由防“欧变亚”） */
export const detectNonEastAsianCharacter = (
  shot: StoryboardShot,
  loreMap: Map<string, LoreEntry>,
  groupMap: Map<string, CharacterImageGroup>,
): boolean => {
  const texts: string[] = [shot.visualAction || '', shot.videoConfig?.stabilityAnchor || '']
  shot.characterBindings.forEach((b) => {
    const entry = loreMap.get(String(b.characterId))
    if (entry) {
      texts.push(
        entry.name || '',
        entry.summary || '',
        entry.detail || '',
        ...(entry.aliases ?? []),
        ...(entry.tags ?? []),
      )
    }
    if (b.groupId) {
      const grp = groupMap.get(b.groupId)
      if (grp) {
        texts.push(grp.name || '', grp.visualPrompt || '')
      }
    }
  })
  return NON_EAST_ASIAN_PATTERN.test(texts.join(' '))
}

const CAMERA_MOVE_EN: Record<CameraMove, Record<MotionSpeed, string>> = {
  static: {
    very_slow: 'locked-off static tripod camera with ultra-subtle breathing stillness',
    slow: 'locked-off static tripod camera with subtle natural stillness',
    normal: 'locked-off static tripod camera',
  },
  push_in: {
    very_slow: 'ultra-slow, barely perceptible smooth dolly push-in',
    slow: 'slow, smooth dolly push-in',
    normal: 'steady dolly push-in',
  },
  pull_out: {
    very_slow: 'ultra-slow, steady dolly pull-out',
    slow: 'slow, smooth dolly pull-out',
    normal: 'steady dolly pull-out',
  },
  pan: {
    very_slow: 'ultra-slow, gentle horizontal pan',
    slow: 'slow, smooth horizontal pan',
    normal: 'steady horizontal pan',
  },
  follow: {
    very_slow: 'ultra-slow, stabilized smooth tracking shot',
    slow: 'slow, steady horizontal tracking shot',
    normal: 'smooth stabilized tracking shot',
  },
  orbit: {
    very_slow: 'ultra-slow, minimal arc orbit (within 10 degrees)',
    slow: 'slow, subtle arc orbit (within 15 degrees)',
    normal: 'gentle smooth arc orbit',
  },
  handheld: {
    very_slow: 'stabilized subtle handheld camera with minimal organic micro-sway',
    slow: 'gentle cinematic handheld camera with subtle organic sway',
    normal: 'controlled cinematic handheld camera movement',
  },
}

const CAMERA_MOVE_ZH: Record<CameraMove, Record<MotionSpeed, string>> = {
  static: {
    very_slow: '固定三脚架机位，极微弱呼吸感',
    slow: '固定三脚架机位，画面稳态自然',
    normal: '固定三脚架机位',
  },
  push_in: {
    very_slow: '极缓慢平滑推镜',
    slow: '缓慢平滑推镜',
    normal: '匀速平稳推镜',
  },
  pull_out: {
    very_slow: '极缓慢平稳拉远',
    slow: '缓慢平滑拉远',
    normal: '匀速平稳拉远',
  },
  pan: {
    very_slow: '极缓慢轻微横摇',
    slow: '缓慢平滑横摇',
    normal: '匀速平稳横摇',
  },
  follow: {
    very_slow: '极缓慢稳定水平跟拍',
    slow: '缓慢平稳水平跟拍',
    normal: '平稳匀速跟拍',
  },
  orbit: {
    very_slow: '极微幅缓慢弧线环绕（转幅不超过10°）',
    slow: '缓慢克制小幅环绕（转幅不超过15°）',
    normal: '平缓可控弧线环绕',
  },
  handheld: {
    very_slow: '克制稳态手持，极轻微自然呼吸晃动',
    slow: '轻度电影感手持微晃',
    normal: '可控电影感手持跟拍',
  },
}

/**
 * 一键拼装单镜「首帧生图 Prompt」（T2I / I2I 专用）：
 * 完整融合「景别与机位 + 画面构图与动作起势 + 绑定角色定妆外貌词 + 绑定场景定妆词 + 全剧画风圣经」。
 * 注意：此提示词仅用于生成/精修首帧图片，禁止直接照搬给图生视频（I2V）模型，以免触发面部与背景重绘。
 */
export const assembleShotImagePrompt = (params: {
  shot: StoryboardShot
  styleBible: WorkStyleBible | null
  loreMap: Map<string, LoreEntry>
  groupMap: Map<string, CharacterImageGroup>
}): string => {
  const { shot, styleBible, loreMap, groupMap } = params
  const parts: string[] = []

  parts.push(`[${SHOT_SIZE_LABEL[shot.shotSize]} / ${CAMERA_ANGLE_LABEL[shot.cameraAngle]} / 静态首帧构图]`)

  if (shot.visualAction.trim()) {
    parts.push(shot.visualAction.trim())
  }

  // 角色定妆提示词（锁外貌、服装、族群特征）
  shot.characterBindings.forEach((binding) => {
    const charName = loreMap.get(String(binding.characterId))?.name
    const grp = binding.groupId ? groupMap.get(binding.groupId) : undefined
    if (grp?.visualPrompt) {
      parts.push(`Character(${charName ?? binding.characterId} - ${grp.name}): ${grp.visualPrompt}`)
    } else if (charName) {
      parts.push(`Character: ${charName}`)
    }
  })

  // 场景定妆提示词（锁背景空间拓扑与光影材质）
  if (shot.locationGroupId) {
    const locGrp = groupMap.get(shot.locationGroupId)
    if (locGrp?.visualPrompt) {
      parts.push(`Location(${locGrp.name}): ${locGrp.visualPrompt}`)
    }
  } else if (shot.locationId) {
    const locName = loreMap.get(String(shot.locationId))?.name
    if (locName) parts.push(`Location: ${locName}`)
  }

  // 全剧画风圣经
  if (styleBible?.stylePrompt) {
    parts.push(`Style: ${styleBible.stylePrompt}`)
  }

  return parts.join('\n')
}

/**
 * 一键拼装单镜「图生视频 Prompt」（M1 动静分离 + 控速防漂移）：
 * 1. 严禁重抄角色外貌、服装、场景陈设与画风圣经（已由首帧图片锁定）；
 * 2. 严格按 [身份/空间锚点 + 单一动作] + [自然物理微动] + [单一运镜与速度] + [防变形稳定护栏] 拼装；
 * 3. 当 promptLang='en' 或 promptLang='auto' 且命中欧美/非东亚角色时，自动路由英文 Prompt 防止“欧变亚”；
 * 4. 对口型镜头（lipsync）自动收紧运镜并限制转头幅度在 15° 以内。
 */
export const assembleShotVideoPrompt = (params: {
  shot: StoryboardShot
  styleBible?: WorkStyleBible | null
  loreMap: Map<string, LoreEntry>
  groupMap: Map<string, CharacterImageGroup>
}): string => {
  const { shot, loreMap, groupMap } = params
  const cfg = normalizeShotVideoConfig(shot.videoConfig)
  const useEnglish =
    cfg.promptLang === 'en' ||
    (cfg.promptLang === 'auto' && detectNonEastAsianCharacter(shot, loreMap, groupMap))

  // 对口型镜头强制安全运镜（禁止大范围环绕/跟拍/剧烈手持）
  const safeMove: CameraMove =
    shot.voiceMode === 'lipsync' && shot.cameraMove !== 'static' && shot.cameraMove !== 'push_in'
      ? 'static'
      : shot.cameraMove

  const action = shot.visualAction.trim()
  const anchor = cfg.stabilityAnchor?.trim() || ''

  if (useEnglish) {
    const speedWord =
      cfg.speed === 'very_slow' ? 'Ultra-slow, restrained' : cfg.speed === 'slow' ? 'Slow, steady' : 'Natural, controlled'
    const modePrefix =
      cfg.mode === 'first_last_frame'
        ? 'Smoothly transition from the first frame to the end frame: '
        : cfg.mode === 'v2v_depth_control'
          ? 'Follow the 3D depth structure strictly: '
          : ''
    const anchorClause = anchor
      ? `Anchor(${anchor}). `
      : detectNonEastAsianCharacter(shot, loreMap, groupMap)
        ? 'Keeping the exact same European/Western subject from the first frame: '
        : ''
    const actionClause = action
      ? `${action}`
      : 'subtle natural breathing, gentle eye blink, and slight realistic micro-movement'
    const lipsyncClause =
      shot.voiceMode === 'lipsync'
        ? ' Natural restrained lip movement while speaking, head rotation strictly under 15 degrees.'
        : ''
    const microPhysics =
      'Subtle natural micro-dynamics (soft hair/cloth movement, ambient light stability).'
    const cameraClause = `Camera: ${CAMERA_MOVE_EN[safeMove][cfg.speed]}.`
    const guardrail = `${speedWord} cinematic 24fps motion. Strictly preserve the subject's exact facial identity, ethnicity, clothing, and background spatial geometry from the first frame with zero distortion, morphing, or flickering.`

    return `${modePrefix}${anchorClause}${actionClause}.${lipsyncClause} ${microPhysics} ${cameraClause} ${guardrail}`.replace(
      /\.\./g,
      '.',
    )
  }

  // 中文稳态 I2V 4 段式
  const speedZh =
    cfg.speed === 'very_slow' ? '极慢速、高度克制' : cfg.speed === 'slow' ? '慢速、克制平滑' : '自然平稳'
  const modeZh =
    cfg.mode === 'first_last_frame'
      ? '从首帧平滑过渡至尾帧：'
      : cfg.mode === 'v2v_depth_control'
        ? '严格遵循 3D 深度空间轨迹：'
        : ''
  const anchorZh = anchor ? `【结构与身份锁：${anchor}】` : ''
  const actionZh = action || '主体保持自然呼吸、轻微眨眼与克制微动作'
  const lipsyncZh =
    shot.voiceMode === 'lipsync' ? '说话口型自然克制，头部转动严格控制在15°以内，避免大幅度转身挥手。' : ''
  const microPhysicsZh = '伴随细微自然物理动态（发丝或衣料微动、环境光影柔和稳定）。'
  const cameraZh = `运镜：${CAMERA_MOVE_ZH[safeMove][cfg.speed]}。`
  const guardrailZh = `${speedZh}，电影级 24fps 自然运动，严格保持首帧人物五官、人种特征、服装与背景空间相对位置全程稳定不变形，无闪烁、无突兀剪辑。`

  return `${modeZh}${anchorZh}${actionZh}。${lipsyncZh}${microPhysicsZh}${cameraZh}${guardrailZh}`.replace(/。。/g, '。')
}

const formatSrtTimestamp = (totalSeconds: number): string => {
  const ms = Math.round(totalSeconds * 1000)
  const hours = Math.floor(ms / 3_600_000)
  const minutes = Math.floor((ms % 3_600_000) / 60_000)
  const seconds = Math.floor((ms % 60_000) / 1000)
  const millis = ms % 1000
  const pad = (n: number, len = 2) => String(n).padStart(len, '0')
  return `${pad(hours)}:${pad(minutes)}:${pad(seconds)},${pad(millis, 3)}`
}

/** 导出标准 SRT 字幕文本（可直接拖入剪映 / Premiere / CapCut） */
export const buildEpisodeSrt = (
  episode: StoryboardEpisode,
  loreMap: Map<string, LoreEntry>,
): string => {
  let cursor = 0
  let seq = 0
  const blocks: string[] = []

  episode.shots.forEach((shot) => {
    const start = cursor
    const end = cursor + shot.durationSec
    cursor = end

    if (shot.voiceMode === 'silent' || !shot.dialogue?.trim()) return
    seq += 1
    const speaker = shot.speakerId ? loreMap.get(String(shot.speakerId))?.name : ''
    const prefix = speaker && shot.voiceMode !== 'lipsync' ? `（${speaker}）` : ''
    blocks.push(
      `${seq}\n${formatSrtTimestamp(start)} --> ${formatSrtTimestamp(end)}\n${prefix}${shot.dialogue.trim()}`,
    )
  })

  return blocks.join('\n\n')
}
