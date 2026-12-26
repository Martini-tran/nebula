import { del, get, post, put } from '../utils/request'
import { delay, useMockFor } from './mock'
import type { EntityId } from '../types/work'
import type {
  ChapterMemory,
  ChapterMemorySaveRequest,
  EntityStateSaveRequest,
  EntityStateSnapshot,
  ForeshadowingItem,
  ForeshadowingSaveRequest,
  MemoryRecallHit,
  WritingContextPack,
  WritingStyleMemory,
  WritingStyleSaveRequest,
} from '../types/memory'

/**
 * 长篇小说 4 层记忆管理接口：/scribe/works/{workId}/memory/*。
 * 开启 Mock 时在 localStorage 持久化并提供贴合短剧/小说示例数据，后端就绪后自动走真实接口。
 */
const BASE = '/scribe'
const STORAGE_KEY = 'nebula-scribe:memory-mock:v1'

interface MockWorkMemory {
  style: WritingStyleMemory
  chapters: ChapterMemory[]
  foreshadowings: ForeshadowingItem[]
  entityStates: EntityStateSnapshot[]
}

const isMemoryMock = () => useMockFor('memory')

const store = new Map<string, MockWorkMemory>()
let hydrated = false

const createSeed = (workId: EntityId): MockWorkMemory => ({
  style: {
    workId,
    pov: '第三人称有限视角（紧跟主角沈砚，严禁上帝视角剧透）',
    tenseAndTone: '冷峻克制、古风白描、短句推动节奏，突出雨夜声景与触觉细节',
    pacingRule: '每 600 字至少推进一次信息差或冲突，每章结尾留一个可追看悬念钩子',
    tabooRules: ['禁止现代网络热词', '禁止无铺垫机械降神', '禁止角色说出尚不知晓的情报'],
    promptRules: '人物对话惜字如金，情绪通过动作和器物特写外化，便于后续直接改编为 9:16 竖屏短剧分镜。',
    updateTime: new Date().toISOString(),
  },
  chapters: [
    {
      workId,
      chapterId: 101,
      chapterTitle: '第1章 雨夜来客',
      summary: '霜降夜雨中，城南捕快沈砚在旧当铺拦截潜入的黑衣刺客，交手间断刀刻痕首次发出异响，缴获半枚镇妖令。',
      keyEvents: ['旧当铺遭遇刺客夜袭', '缴获刻有漏更纹路的半枚镇妖令', '发现窗台朝外的半只湿脚印'],
      featuredLoreIds: [1, 2],
      endingHook: '桌上茶尚温、杯沿留浅淡口脂痕，窗却从里面闩着。',
      sourceRevision: 2,
      currentRevision: 2,
      stale: false,
      updateTime: new Date().toISOString(),
    },
  ],
  foreshadowings: [
    {
      id: 'fs-1',
      workId,
      title: '断刀第三道刻痕来源',
      detail: '沈砚断刀背上的第三道刻痕在雨夜靠近镇妖令时会微弱发烫，与十年前灭门旧案现场的残器同源。',
      status: 'open',
      priority: 'high',
      plantedChapterId: 101,
      payoffChapterId: null,
      payoffHint: '计划在第一卷高潮（第 10~12 章）与漏更司掌令对质时揭晓。',
      relatedLoreIds: [1],
      updateTime: new Date().toISOString(),
    },
    {
      id: 'fs-2',
      workId,
      title: '柳三娘的不在场证词破绽',
      detail: '柳三娘声称霜降夜未出医馆，但旧当铺茶杯沿留下了她常用的桂花口脂痕。',
      status: 'open',
      priority: 'medium',
      plantedChapterId: 101,
      payoffChapterId: null,
      payoffHint: '第 6 章当面对质时拆穿，引出她的隐藏立场。',
      relatedLoreIds: [2],
      updateTime: new Date().toISOString(),
    },
  ],
  entityStates: [
    {
      workId,
      loreEntryId: 1,
      loreName: '沈砚',
      loreKind: 'character',
      asOfChapterId: 101,
      currentLocation: '城南旧当铺',
      statusSummary: '左肩划伤已简单包扎；捕快身份仍被暗桩监视',
      possessions: ['断刀（三道刻痕）', '半枚镇妖令'],
      activeGoals: '追查另一半镇妖令下落与当年报官人真实身份',
      secretKnowledge: '已知漏更司存在；尚不知柳三娘当夜来过当铺',
      updateTime: new Date().toISOString(),
    },
  ],
})

const persist = () => {
  if (typeof window === 'undefined') return
  try {
    const out: Record<string, MockWorkMemory> = {}
    store.forEach((v, k) => {
      out[k] = v
    })
    localStorage.setItem(STORAGE_KEY, JSON.stringify(out))
  } catch {
    // ignore quota errors
  }
}

const hydrate = () => {
  if (hydrated || typeof window === 'undefined') return
  hydrated = true
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, MockWorkMemory>
    Object.entries(parsed).forEach(([k, v]) => {
      if (v) store.set(k, v)
    })
  } catch {
    // ignore
  }
}

const bucketOf = (workId: EntityId): MockWorkMemory => {
  hydrate()
  const key = String(workId)
  let bucket = store.get(key)
  if (!bucket) {
    bucket = createSeed(workId)
    store.set(key, bucket)
  }
  return bucket
}

/** 获取 L0 文风与规则 */
export const fetchWritingStyle = async (workId: EntityId): Promise<WritingStyleMemory> => {
  if (isMemoryMock()) {
    return delay(structuredClone(bucketOf(workId).style), 80)
  }
  return get<WritingStyleMemory>(`${BASE}/works/${workId}/memory/style`)
}

/** 保存 L0 文风与规则 */
export const saveWritingStyle = async (
  workId: EntityId,
  body: WritingStyleSaveRequest,
): Promise<WritingStyleMemory> => {
  if (isMemoryMock()) {
    const b = bucketOf(workId)
    b.style = {
      workId,
      pov: body.pov?.trim() || null,
      tenseAndTone: body.tenseAndTone?.trim() || null,
      pacingRule: body.pacingRule?.trim() || null,
      tabooRules: body.tabooRules.map((s) => s.trim()).filter(Boolean),
      promptRules: body.promptRules?.trim() || null,
      updateTime: new Date().toISOString(),
    }
    persist()
    return delay(structuredClone(b.style), 80)
  }
  return put<WritingStyleMemory>(`${BASE}/works/${workId}/memory/style`, body)
}

/** 获取 L1 单章记忆卡列表 */
export const fetchChapterMemories = async (workId: EntityId): Promise<ChapterMemory[]> => {
  if (isMemoryMock()) {
    return delay(structuredClone(bucketOf(workId).chapters), 90)
  }
  return get<ChapterMemory[]>(`${BASE}/works/${workId}/memory/chapters`)
}

/** 保存 L1 单章记忆卡 */
export const saveChapterMemory = async (
  workId: EntityId,
  chapterId: EntityId,
  body: ChapterMemorySaveRequest,
  chapterTitle?: string,
): Promise<ChapterMemory> => {
  if (isMemoryMock()) {
    const b = bucketOf(workId)
    const next: ChapterMemory = {
      workId,
      chapterId,
      chapterTitle: chapterTitle ?? `章节 #${chapterId}`,
      summary: body.summary.trim(),
      keyEvents: body.keyEvents.map((s) => s.trim()).filter(Boolean),
      featuredLoreIds: [...body.featuredLoreIds],
      endingHook: body.endingHook?.trim() || null,
      sourceRevision: 1,
      currentRevision: 1,
      stale: false,
      updateTime: new Date().toISOString(),
    }
    const idx = b.chapters.findIndex((c) => String(c.chapterId) === String(chapterId))
    if (idx === -1) b.chapters.push(next)
    else b.chapters.splice(idx, 1, next)
    persist()
    return delay(structuredClone(next), 90)
  }
  return put<ChapterMemory>(`${BASE}/works/${workId}/memory/chapters/${chapterId}`, body)
}

/** 获取 L2 伏笔账本 */
export const fetchForeshadowings = async (
  workId: EntityId,
  status?: string,
): Promise<ForeshadowingItem[]> => {
  if (isMemoryMock()) {
    const list = bucketOf(workId).foreshadowings.filter((f) => !status || f.status === status)
    return delay(structuredClone(list), 80)
  }
  const q = status ? `?status=${encodeURIComponent(status)}` : ''
  return get<ForeshadowingItem[]>(`${BASE}/works/${workId}/memory/foreshadowings${q}`)
}

/** 新建 L2 伏笔 */
export const createForeshadowing = async (
  workId: EntityId,
  body: ForeshadowingSaveRequest,
): Promise<ForeshadowingItem> => {
  if (isMemoryMock()) {
    const b = bucketOf(workId)
    const created: ForeshadowingItem = {
      id: `fs-${Date.now()}`,
      workId,
      title: body.title.trim(),
      detail: body.detail.trim(),
      status: body.status ?? 'open',
      priority: body.priority ?? 'medium',
      plantedChapterId: body.plantedChapterId ?? null,
      payoffChapterId: body.payoffChapterId ?? null,
      payoffHint: body.payoffHint?.trim() || null,
      relatedLoreIds: body.relatedLoreIds ? [...body.relatedLoreIds] : [],
      updateTime: new Date().toISOString(),
    }
    b.foreshadowings.unshift(created)
    persist()
    return delay(structuredClone(created), 90)
  }
  return post<ForeshadowingItem>(`${BASE}/works/${workId}/memory/foreshadowings`, body)
}

/** 更新 L2 伏笔 */
export const updateForeshadowing = async (
  workId: EntityId,
  id: EntityId,
  body: ForeshadowingSaveRequest,
): Promise<ForeshadowingItem> => {
  if (isMemoryMock()) {
    const b = bucketOf(workId)
    const idx = b.foreshadowings.findIndex((f) => String(f.id) === String(id))
    const next: ForeshadowingItem = {
      id,
      workId,
      title: body.title.trim(),
      detail: body.detail.trim(),
      status: body.status ?? 'open',
      priority: body.priority ?? 'medium',
      plantedChapterId: body.plantedChapterId ?? null,
      payoffChapterId: body.payoffChapterId ?? null,
      payoffHint: body.payoffHint?.trim() || null,
      relatedLoreIds: body.relatedLoreIds ? [...body.relatedLoreIds] : [],
      updateTime: new Date().toISOString(),
    }
    if (idx !== -1) b.foreshadowings.splice(idx, 1, next)
    persist()
    return delay(structuredClone(next), 90)
  }
  return put<ForeshadowingItem>(`${BASE}/works/${workId}/memory/foreshadowings/${id}`, body)
}

/** 删除 L2 伏笔 */
export const deleteForeshadowing = async (workId: EntityId, id: EntityId): Promise<void> => {
  if (isMemoryMock()) {
    const b = bucketOf(workId)
    b.foreshadowings = b.foreshadowings.filter((f) => String(f.id) !== String(id))
    persist()
    await delay(null, 80)
    return
  }
  await del(`${BASE}/works/${workId}/memory/foreshadowings/${id}`)
}

/** 获取 L2 实体状态快照列表 */
export const fetchEntityStates = async (workId: EntityId): Promise<EntityStateSnapshot[]> => {
  if (isMemoryMock()) {
    return delay(structuredClone(bucketOf(workId).entityStates), 80)
  }
  return get<EntityStateSnapshot[]>(`${BASE}/works/${workId}/memory/entity-states`)
}

/** 保存 L2 实体状态快照 */
export const saveEntityState = async (
  workId: EntityId,
  loreEntryId: EntityId,
  body: EntityStateSaveRequest,
  loreMeta?: { name: string; kind: string },
): Promise<EntityStateSnapshot> => {
  if (isMemoryMock()) {
    const b = bucketOf(workId)
    const next: EntityStateSnapshot = {
      workId,
      loreEntryId,
      loreName: loreMeta?.name ?? `设定 #${loreEntryId}`,
      loreKind: loreMeta?.kind ?? 'character',
      asOfChapterId: body.asOfChapterId ?? null,
      currentLocation: body.currentLocation?.trim() || null,
      statusSummary: body.statusSummary.trim(),
      possessions: body.possessions.map((s) => s.trim()).filter(Boolean),
      activeGoals: body.activeGoals?.trim() || null,
      secretKnowledge: body.secretKnowledge?.trim() || null,
      updateTime: new Date().toISOString(),
    }
    const idx = b.entityStates.findIndex((s) => String(s.loreEntryId) === String(loreEntryId))
    if (idx === -1) b.entityStates.unshift(next)
    else b.entityStates.splice(idx, 1, next)
    persist()
    return delay(structuredClone(next), 90)
  }
  return put<EntityStateSnapshot>(`${BASE}/works/${workId}/memory/entity-states/${loreEntryId}`, body)
}

/** 删除 L2 实体状态快照 */
export const deleteEntityState = async (workId: EntityId, loreEntryId: EntityId): Promise<void> => {
  if (isMemoryMock()) {
    const b = bucketOf(workId)
    b.entityStates = b.entityStates.filter((s) => String(s.loreEntryId) !== String(loreEntryId))
    persist()
    await delay(null, 80)
    return
  }
  await del(`${BASE}/works/${workId}/memory/entity-states/${loreEntryId}`)
}

/** 检索 L3 记忆召回 */
export const searchWorkMemory = async (
  workId: EntityId,
  query: string,
  limit = 8,
): Promise<MemoryRecallHit[]> => {
  if (isMemoryMock()) {
    const b = bucketOf(workId)
    const kw = query.trim().toLowerCase()
    if (!kw) return delay([], 60)
    const hits: MemoryRecallHit[] = []
    b.foreshadowings.forEach((f) => {
      if (`${f.title} ${f.detail}`.toLowerCase().includes(kw)) {
        hits.push({
          sourceType: 'foreshadowing',
          sourceId: String(f.id),
          title: `伏笔 · ${f.title}`,
          snippet: f.detail,
          score: f.status === 'open' ? 4.5 : 2.5,
          matchedTerms: [query.trim()],
        })
      }
    })
    b.entityStates.forEach((s) => {
      if (`${s.loreName} ${s.statusSummary} ${s.possessions.join(' ')}`.toLowerCase().includes(kw)) {
        hits.push({
          sourceType: 'entity_state',
          sourceId: String(s.loreEntryId),
          title: `状态快照 · ${s.loreName}`,
          snippet: s.statusSummary,
          score: 4.0,
          matchedTerms: [query.trim()],
        })
      }
    })
    b.chapters.forEach((c) => {
      if (`${c.chapterTitle} ${c.summary} ${c.endingHook ?? ''}`.toLowerCase().includes(kw)) {
        hits.push({
          sourceType: 'chapter_memory',
          sourceId: String(c.chapterId),
          title: `单章记忆 · ${c.chapterTitle}`,
          snippet: c.summary,
          score: 3.6,
          matchedTerms: [query.trim()],
        })
      }
    })
    return delay(hits.slice(0, limit), 100)
  }
  const params = new URLSearchParams()
  if (query.trim()) params.set('query', query.trim())
  params.set('limit', String(limit))
  return get<MemoryRecallHit[]>(`${BASE}/works/${workId}/memory/search?${params.toString()}`)
}

/** 章节正文一键提炼 L1 单章记忆卡与 L2 伏笔/角色状态（未配模型时自动降级本地启发式提炼） */
export const extractChapterMemory = async (
  workId: EntityId,
  chapterId: EntityId,
  chapterTitle?: string,
  applyToLedger = true,
): Promise<{
  mode: 'ai' | 'heuristic'
  chapterMemory: ChapterMemory
  extractedForeshadowings: ForeshadowingItem[]
  updatedEntityStates: EntityStateSnapshot[]
  tokensUsed: number
}> => {
  if (isMemoryMock()) {
    const saved = await saveChapterMemory(
      workId,
      chapterId,
      {
        summary: `已从《${chapterTitle ?? `章节 #${chapterId}`}》正文自动提炼核心事件脉络与角色冲突进展。`,
        keyEvents: ['推进主线悬念', '人物关系出现微妙张力'],
        featuredLoreIds: [1],
        endingHook: '章尾留下关键线索，衔接下一章冲突升级。',
      },
      chapterTitle,
    )
    return delay(
      {
        mode: 'heuristic',
        chapterMemory: saved,
        extractedForeshadowings: [],
        updatedEntityStates: [],
        tokensUsed: 0,
      },
      260,
    )
  }
  return post(
    `${BASE}/ai/works/${workId}/chapters/${chapterId}/extract-memory?applyToLedger=${applyToLedger}`,
  )
}

/** 装配并预览 L0+L1+L2+L3 写作上下文包 */
export const fetchWritingContextPack = async (
  workId: EntityId,
  opts: { chapterId?: EntityId | null; sceneHint?: string; maxRecallHits?: number } = {},
  workTitle = '当前作品',
): Promise<WritingContextPack> => {
  if (isMemoryMock()) {
    const b = bucketOf(workId)
    const openFs = b.foreshadowings.filter((f) => f.status === 'open')
    const hits = opts.sceneHint ? await searchWorkMemory(workId, opts.sceneHint, opts.maxRecallHits ?? 6) : []
    const lines: string[] = [
      `# 《${workTitle}》写作记忆上下文`,
      '',
      '## [L0] 文风与常驻硬规则',
      b.style.pov ? `- 叙事视角：${b.style.pov}` : '',
      b.style.tenseAndTone ? `- 语言基调：${b.style.tenseAndTone}` : '',
      b.style.pacingRule ? `- 节奏规范：${b.style.pacingRule}` : '',
      b.style.tabooRules.length ? `- 忌讳红线：${b.style.tabooRules.join('；')}` : '',
      '',
      '## [L2] 角色与关键实体当前状态（防吃书真相）',
      ...b.entityStates.map(
        (s) =>
          `- **${s.loreName}**：${s.statusSummary}${s.currentLocation ? `｜位置：${s.currentLocation}` : ''}${s.possessions.length ? `｜持有：${s.possessions.join('、')}` : ''}`,
      ),
      '',
      '## [L2] 待回收伏笔账本',
      ...openFs.map(
        (f) => `- [${f.priority.toUpperCase()}] **${f.title}**：${f.detail}${f.payoffHint ? `（计划回收：${f.payoffHint}）` : ''}`,
      ),
      '',
      '## [L1] 近期剧情摘要',
      ...b.chapters.map(
        (c) => `- **${c.chapterTitle ?? `#${c.chapterId}`}**：${c.summary}${c.endingHook ? `（章尾钩子：${c.endingHook}）` : ''}`,
      ),
    ].filter((line) => line !== undefined)
    if (hits.length > 0) {
      lines.push('', '## [L3] 相关前文细节召回', ...hits.map((h) => `- **${h.title}**：${h.snippet}`))
    }
    const renderedPrompt = lines.filter((l, i, arr) => l !== '' || arr[i - 1] !== '').join('\n').trim()
    return delay(
      {
        workId,
        workTitle,
        retrieverType: 'keyword',
        estimatedTokens: Math.max(1, Math.ceil(renderedPrompt.length / 1.4)),
        l0Style: structuredClone(b.style),
        l0PinnedLore: [],
        l1RecentMemories: structuredClone(b.chapters),
        l1PreviousChapterTail: null,
        l1CurrentChapterTitle: null,
        l2OpenForeshadowings: structuredClone(openFs),
        l2EntityStates: structuredClone(b.entityStates),
        l3RecallHits: hits,
        renderedPrompt,
      },
      110,
    )
  }
  const params = new URLSearchParams()
  if (opts.chapterId) params.set('chapterId', String(opts.chapterId))
  if (opts.sceneHint?.trim()) params.set('sceneHint', opts.sceneHint.trim())
  if (opts.maxRecallHits) params.set('maxRecallHits', String(opts.maxRecallHits))
  const qs = params.toString()
  return get<WritingContextPack>(`${BASE}/works/${workId}/memory/context${qs ? `?${qs}` : ''}`)
}
