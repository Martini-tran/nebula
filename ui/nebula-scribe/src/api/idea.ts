import { del, get, post, put } from '../utils/request'
import { delay, useMockFor } from './mock'
import { pinia } from '../stores'
import { useAuthStore } from '../stores/auth'
import type { EntityId } from '../types/work'
import {
  IDEA_MATURITY_ORDER,
  type IdeaCreateRequest,
  type IdeaItem,
  type IdeaKind,
  type IdeaMaturity,
  type IdeaMergeRequest,
  type IdeaNote,
  type IdeaPromotion,
  type IdeaUpdateRequest,
} from '../types/idea'

/**
 * 灵感池接口（/scribe/ideas）。
 *
 * - 已登录且关闭「无后端 Mock」时，全量直连后端真实接口（MySQL / PostgreSQL 持久化 + 站内大模型 AI 追问）；
 * - 开启「无后端 Mock」或访客未登录时，自动降级为 localStorage 本地持久化体验模式。
 */
const BASE = '/scribe/ideas'
const STORAGE_KEY = 'nebula-scribe:ideas:v1'

export const isIdeasLocalMode = (): boolean => {
  if (useMockFor('ideas')) return true
  const authStore = useAuthStore(pinia)
  return !authStore.isLoggedIn
}

/** 统一规范后端返回的单条灵感（确保 id / mergedFromIds 统一转为 string，避免 Long 比较错位） */
const normalizeIdea = (raw: IdeaItem): IdeaItem => ({
  ...raw,
  id: String(raw.id),
  workId: raw.workId != null ? String(raw.workId) : null,
  tags: Array.isArray(raw.tags) ? raw.tags : [],
  pinned: Boolean(raw.pinned),
  notes: Array.isArray(raw.notes) ? raw.notes : [],
  promotions: Array.isArray(raw.promotions) ? raw.promotions : [],
  mergedFromIds: Array.isArray(raw.mergedFromIds) ? raw.mergedFromIds.map(String) : [],
})

const daysAgoIso = (days: number, hoursOffset = 0): string => {
  const ts = Date.now() - days * 86_400_000 - hoursOffset * 3_600_000
  return new Date(ts).toISOString()
}

const uid = (prefix: string) =>
  `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`

/** 贴合「新手开书前 + 作品中随手记」的本地体验种子数据 */
const buildSeedIdeas = (): IdeaItem[] => [
  {
    id: 'idea-seed-1',
    title: '双主角轻群像：死板菜鸟 × 江湖骗子',
    content:
      '先写两个核心主角，避免一上来铺大群像写崩。一个极度守规矩的落魄小捕快，被迫和一个靠察言观色活命的江湖郎中绑在一起查案——两人前两章就在一场雨夜凶案里互相挟持，不得不搭伙逃命，后面再慢慢收拢两三个怪人伙伴。',
    kind: 'premise',
    maturity: 'ready',
    status: 'active',
    workId: null,
    workTitle: null,
    tags: ['双主角', '轻群像', '古风悬疑'],
    pinned: true,
    notes: [
      {
        id: 'note-101',
        role: 'ai_prompt',
        content: '两个性格截然相反的人，凭什么不在第一章结束后就分道扬镳？需要一个硬性的「绑定理由」。',
        createTime: daysAgoIso(3, 5),
      },
      {
        id: 'note-102',
        role: 'user',
        content: '两人在案发现场同时沾上了同一桩冤案的嫌疑，而且半块证据在捕快手里、解开证据的线索在骗子脑子里，少一个都活不过七天。',
        createTime: daysAgoIso(2, 1),
      },
    ],
    promotions: [],
    createTime: daysAgoIso(4),
    updateTime: daysAgoIso(1, 2),
  },
  {
    id: 'idea-seed-2',
    title: '更夫死在自己家里，一只鞋在手上',
    content:
      '更夫死在自己门廊里，姿势像是正准备出门——左脚穿着鞋，右脚那只鞋还攥在手里。不是逃命，而是听见门外熟悉的人敲门，急着提鞋去迎，结果门一开就死了。',
    kind: 'plot',
    maturity: 'scene',
    status: 'active',
    workId: null,
    workTitle: null,
    tags: ['开篇钩子', '细节推理'],
    pinned: false,
    notes: [
      {
        id: 'note-201',
        role: 'ai_prompt',
        content: '这个画面很有张力，但缺一个「第一目击视角」：是谁先推开这扇门的？这决定读者先信任谁。',
        createTime: daysAgoIso(2, 4),
      },
    ],
    promotions: [],
    createTime: daysAgoIso(3),
    updateTime: daysAgoIso(2, 3),
  },
  {
    id: 'idea-seed-3',
    title: '补鞋摊的老板娘其实不想等他回来',
    content:
      '巷口补鞋摊的柳三娘每天支摊在必经之路上。外人以为她在等失踪的旧友回来，其实她是在等他「永远别回来」——所以重逢那一刻，她的第一反应是深深的疲惫，而不是惊喜。',
    kind: 'character',
    maturity: 'clue',
    status: 'active',
    workId: null,
    workTitle: null,
    tags: ['人物反差', '关系张力'],
    pinned: false,
    notes: [],
    promotions: [],
    createTime: daysAgoIso(7),
    updateTime: daysAgoIso(6),
  },
  {
    id: 'idea-seed-4',
    title: null,
    content: '「你数错了。门外刚才敲的是两声半，不是三声。」',
    kind: 'dialogue',
    maturity: 'seed',
    status: 'active',
    workId: null,
    workTitle: null,
    tags: ['对白', '压迫感'],
    pinned: false,
    notes: [],
    promotions: [],
    createTime: daysAgoIso(22),
    updateTime: daysAgoIso(22),
  },
  {
    id: 'idea-seed-5',
    title: '雨天的更鼓声会传得更远',
    content:
      '城里有一条不成文的旧规：晴夜五更鼓只敲三下，雨夜潮气重、鼓声传得远，必须多停一拍再落槌。如果有人模仿更鼓报信，外乡人一定会露馅。',
    kind: 'world',
    maturity: 'clue',
    status: 'active',
    workId: null,
    workTitle: null,
    tags: ['世界观细节', '伏笔素材'],
    pinned: false,
    notes: [],
    promotions: [],
    createTime: daysAgoIso(1),
    updateTime: daysAgoIso(0, 6),
  },
  {
    id: 'idea-seed-6',
    title: '第一章写作自查提醒',
    content:
      '开头不要写三百字世界观说明书！直接从主角正在面对的一个小麻烦写起，把设定悄悄藏在对话和动作里。每天先保底写 500 字，写完再改。',
    kind: 'memo',
    maturity: 'seed',
    status: 'active',
    workId: null,
    workTitle: null,
    tags: ['写作备忘'],
    pinned: false,
    notes: [],
    promotions: [],
    createTime: daysAgoIso(0, 2),
    updateTime: daysAgoIso(0, 2),
  },
]

let cache: IdeaItem[] | null = null

const persist = (items: IdeaItem[]) => {
  cache = items
  if (typeof window === 'undefined') return
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(items))
  } catch {
    // 忽略隐私模式或配额异常
  }
}

const loadStore = (): IdeaItem[] => {
  if (cache) return cache
  if (typeof window !== 'undefined') {
    try {
      const raw = localStorage.getItem(STORAGE_KEY)
      if (raw) {
        const parsed = JSON.parse(raw) as IdeaItem[]
        if (Array.isArray(parsed)) {
          cache = parsed
          return cache
        }
      }
    } catch {
      // 解析失败时回退种子数据
    }
  }
  const seeded = buildSeedIdeas()
  persist(seeded)
  return seeded
}

const cleanTags = (tags?: string[]) => [
  ...new Set((tags ?? []).map((t) => t.trim().replace(/^#/, '')).filter(Boolean)),
]

/** 根据正文粗略推断灵感类型（零摩擦捕获本地体验时使用） */
export const inferIdeaKind = (content: string): IdeaKind => {
  const text = content.trim()
  if (/^[「“"']/.test(text) || /他说|她说|问道|冷笑/.test(text)) return 'dialogue'
  if (/主角|反派|性格|人设|出场|外貌|反差/.test(text)) return 'character'
  if (/规则|体系|设定|世界观|境界|组织|宗门/.test(text)) return 'world'
  if (/大纲|题材|群像|单主角|双主角|开书|脑洞|故事核心/.test(text)) return 'premise'
  if (/提醒|备忘|字数|写法|节奏/.test(text)) return 'memo'
  return 'plot'
}

const NUDGE_BANK: Record<IdeaKind, Record<IdeaMaturity, string[]>> = {
  premise: {
    seed: [
      '这个点子里，主角最迫切想得到什么？如果失败了，他会失去什么不可挽回的东西？',
      '是什么具体事件打破了主角原本平静的生活，逼得他不得不在第一章就迈出第一步？',
    ],
    clue: [
      '谁（或什么规则）是阻碍主角达成目标的最大阻力？这个反派/阻力有没有站在自己角度看完全合理的理由？',
      '如果把前 3 章压缩成一场“不得不联手/不得不逃离”的危机，开篇第一幕画面会发生在哪里？',
    ],
    scene: ['这个构思已经很完整了！试着用一句话写出“书名候选 + 结局主角的改变”，就能直接转正建书。'],
    ready: ['已经达到可写状态——要直接「创建新作品」把主角和一句话核心落盘吗？'],
  },
  plot: {
    seed: [
      '这个念头发生在什么时间、什么具体空间里？谁是第一个撞见这件事的人？',
      '如果这件事按常理发展会很平淡，加一个什么「意料之外的小阻碍」能让局面立刻紧张起来？',
    ],
    clue: [
      '角色在这场危机里做了什么选择？这个选择有没有埋下后面更大的麻烦？',
      '如果把这一段改成“双方各怀鬼胎的对话”而不是旁白交代，第一句台词会是什么？',
    ],
    scene: ['这一场戏结束时，留给读者的「章末钩子」或情绪落点是什么？确认后就可以建为大纲章。'],
    ready: ['画面和张力都到位了，直接把它「建为大纲章」或「记为伏笔」吧？'],
  },
  character: {
    seed: [
      '这个人物对外展现的样子，和私底下最不愿被人看见的软肋之间，最大的反差是什么？',
      '如果让他陷入两难——救自己珍视的人，还是守住自己的底线——他会怎么选？',
    ],
    clue: [
      '给他设计一个小动作、口头禅或随身物件，让读者不用看名字也能立刻认出是他。',
      '他和主角第一次见面时，是互相试探、互相利用，还是直接结了梁子？',
    ],
    scene: ['这个人物已经立住了！他在故事中后期会有怎样的成长或黑化弧光？'],
    ready: ['人物档案已足够丰满，可以直接「存入设定库」供写作台自动识别引用。'],
  },
  dialogue: {
    seed: [
      '这句台词是谁对谁说的？说话时现场气氛是剑拔弩张、强装镇定，还是临别前的克制？',
      '听完这句话的人，心里真实想法是什么？他嘴上又会怎么顶回去？',
    ],
    clue: ['这句台词背后的潜台词（没说出口的那半句）是什么？它能不能悄悄呼应前面的某个伏笔？'],
    scene: ['把这句话放在哪一章的情绪最高点最炸裂？补充一下上下文即可直接入章。'],
    ready: ['金句已带完整语境，写作时可以直接复制进正文或存为大纲章。'],
  },
  world: {
    seed: [
      '这条世界观规则会给普通人的日常生活带来什么具体不便或奇特习俗？',
      '既然有这条规则，那「打破它的人」会付出什么代价？主角会不会正是那个例外？',
    ],
    clue: ['不要用旁白解释这条设定——主角第一次亲眼见识到它生效，是通过哪一件小事？'],
    scene: ['这条设定已经能直接服务剧情，要不要顺手存入设定库并设为 AI 默认上下文？'],
    ready: ['设定已清晰具体，点击「存入设定库」即可锁定规则防吃书。'],
  },
  memo: {
    seed: ['这条备忘对应的是哪一段剧情或哪一个写作习惯？写一条可执行的小动作让它真正落地。'],
    clue: ['把它和当前正在酝酿的一个场景挂钩，下次开写前看一眼就能直接用上。'],
    scene: ['思路已经很清晰了，要不要把它关联到具体作品，避免开写时忘记？'],
    ready: ['这条经验已经非常明确，可以随时置顶提醒自己。'],
  },
}

/** 查询全部灵感 */
export const fetchIdeas = async (): Promise<IdeaItem[]> => {
  if (isIdeasLocalMode()) {
    return delay(structuredClone(loadStore()), 80)
  }
  const rows = await get<IdeaItem[]>(BASE)
  return (rows ?? []).map(normalizeIdea)
}

/** 快速新建灵感 */
export const createIdea = async (body: IdeaCreateRequest): Promise<IdeaItem> => {
  if (isIdeasLocalMode()) {
    const content = body.content.trim()
    if (!content) {
      throw new Error('想法内容不能为空')
    }
    const now = new Date().toISOString()
    const created: IdeaItem = {
      id: uid('idea'),
      title: body.title?.trim() || null,
      content,
      kind: body.kind ?? inferIdeaKind(content),
      maturity: body.maturity ?? 'seed',
      status: 'active',
      workId: body.workId ?? null,
      workTitle: body.workTitle ?? null,
      tags: cleanTags(body.tags),
      pinned: Boolean(body.pinned),
      notes: [],
      promotions: [],
      createTime: now,
      updateTime: now,
    }
    persist([created, ...loadStore()])
    return delay(structuredClone(created), 70)
  }

  const created = await post<IdeaItem>(BASE, {
    title: body.title?.trim() || undefined,
    content: body.content.trim(),
    kind: body.kind || undefined,
    maturity: body.maturity || undefined,
    workId: body.workId != null && body.workId !== '' ? Number(body.workId) : undefined,
    tags: cleanTags(body.tags),
    pinned: body.pinned,
  })
  return normalizeIdea(created)
}

/** 更新灵感（显式传入 workId: null 时自动下发 clearWorkId=true 解除作品绑定） */
export const updateIdea = async (id: string, patch: IdeaUpdateRequest): Promise<IdeaItem> => {
  if (isIdeasLocalMode()) {
    const list = [...loadStore()]
    const idx = list.findIndex((item) => item.id === id)
    if (idx < 0) {
      throw new Error('灵感条目不存在')
    }
    const current = list[idx]!
    const next: IdeaItem = {
      ...current,
      ...(patch.title !== undefined ? { title: patch.title?.trim() || null } : {}),
      ...(patch.content !== undefined ? { content: patch.content.trim() } : {}),
      ...(patch.kind !== undefined ? { kind: patch.kind } : {}),
      ...(patch.maturity !== undefined ? { maturity: patch.maturity } : {}),
      ...(patch.status !== undefined ? { status: patch.status } : {}),
      ...(patch.workId !== undefined ? { workId: patch.workId } : {}),
      ...(patch.workTitle !== undefined ? { workTitle: patch.workTitle } : {}),
      ...(patch.tags !== undefined ? { tags: cleanTags(patch.tags) } : {}),
      ...(patch.pinned !== undefined ? { pinned: patch.pinned } : {}),
      updateTime: new Date().toISOString(),
    }
    list.splice(idx, 1, next)
    persist(list)
    return delay(structuredClone(next), 60)
  }

  const payload: Record<string, unknown> = {}
  if (patch.title !== undefined) payload.title = patch.title ?? ''
  if (patch.content !== undefined) payload.content = patch.content
  if (patch.kind !== undefined) payload.kind = patch.kind
  if (patch.maturity !== undefined) payload.maturity = patch.maturity
  if (patch.status !== undefined) payload.status = patch.status
  if (patch.tags !== undefined) payload.tags = cleanTags(patch.tags)
  if (patch.pinned !== undefined) payload.pinned = patch.pinned
  if (patch.workId === null || patch.workId === '') {
    payload.clearWorkId = true
  } else if (patch.workId !== undefined) {
    payload.workId = Number(patch.workId)
  }

  const updated = await put<IdeaItem>(`${BASE}/${id}`, payload)
  return normalizeIdea(updated)
}

/** 删除灵感 */
export const deleteIdea = async (id: string): Promise<void> => {
  if (isIdeasLocalMode()) {
    persist(loadStore().filter((item) => item.id !== id))
    await delay(null, 60)
    return
  }
  await del(`${BASE}/${id}`)
}

/** 推进成熟度一级（种子 → 线索 → 场景 → 可写） */
export const advanceIdeaMaturity = async (id: string): Promise<IdeaItem> => {
  if (isIdeasLocalMode()) {
    const current = loadStore().find((item) => item.id === id)
    if (!current) {
      throw new Error('灵感条目不存在')
    }
    const idx = IDEA_MATURITY_ORDER.indexOf(current.maturity)
    const nextMaturity: IdeaMaturity =
      IDEA_MATURITY_ORDER[Math.min(idx + 1, IDEA_MATURITY_ORDER.length - 1)]!
    return updateIdea(id, { maturity: nextMaturity })
  }
  const updated = await post<IdeaItem>(`${BASE}/${id}/advance`)
  return normalizeIdea(updated)
}

/** 追加孵化追记或 AI 追问 */
export const appendIdeaNote = async (
  id: string,
  role: 'user' | 'ai_prompt',
  content: string,
  autoAdvance = false,
): Promise<IdeaItem> => {
  if (isIdeasLocalMode()) {
    const text = content.trim()
    if (!text) {
      throw new Error('记录内容不能为空')
    }
    const list = [...loadStore()]
    const idx = list.findIndex((item) => item.id === id)
    if (idx < 0) {
      throw new Error('灵感条目不存在')
    }
    const current = list[idx]!
    const note: IdeaNote = {
      id: uid('note'),
      role,
      content: text,
      createTime: new Date().toISOString(),
    }
    let nextMaturity = current.maturity
    if (autoAdvance) {
      const mIdx = IDEA_MATURITY_ORDER.indexOf(current.maturity)
      if (mIdx >= 0 && mIdx < IDEA_MATURITY_ORDER.length - 1) {
        nextMaturity = IDEA_MATURITY_ORDER[mIdx + 1]!
      }
    }
    const next: IdeaItem = {
      ...current,
      maturity: nextMaturity,
      notes: [...current.notes, note],
      updateTime: new Date().toISOString(),
    }
    list.splice(idx, 1, next)
    persist(list)
    return delay(structuredClone(next), 70)
  }

  const updated = await post<IdeaItem>(`${BASE}/${id}/notes`, {
    role,
    content: content.trim(),
    autoAdvance,
  })
  return normalizeIdea(updated)
}

/** 删除一条追记 */
export const removeIdeaNote = async (ideaId: string, noteId: string): Promise<IdeaItem> => {
  if (isIdeasLocalMode()) {
    const list = [...loadStore()]
    const idx = list.findIndex((item) => item.id === ideaId)
    if (idx < 0) {
      throw new Error('灵感条目不存在')
    }
    const current = list[idx]!
    const next: IdeaItem = {
      ...current,
      notes: current.notes.filter((n) => n.id !== noteId),
      updateTime: new Date().toISOString(),
    }
    list.splice(idx, 1, next)
    persist(list)
    return delay(structuredClone(next), 50)
  }
  const updated = await del<IdeaItem>(`${BASE}/${ideaId}/notes/${noteId}`)
  return normalizeIdea(updated)
}

/** 触发 AI 追问并直接追加落库，返回更新后的完整灵感条目 */
export const nudgeIdea = async (idea: IdeaItem): Promise<IdeaItem> => {
  if (isIdeasLocalMode()) {
    const pool = NUDGE_BANK[idea.kind]?.[idea.maturity] ?? NUDGE_BANK.plot.seed
    const existing = new Set(idea.notes.filter((n) => n.role === 'ai_prompt').map((n) => n.content))
    const pick = pool.find((q) => !existing.has(q)) ?? pool[idea.notes.length % pool.length]!
    await delay(null, 240)
    return appendIdeaNote(idea.id, 'ai_prompt', pick, false)
  }
  const updated = await post<IdeaItem>(`${BASE}/${idea.id}/nudge`)
  return normalizeIdea(updated)
}

/** 记录一次转正沉淀（并标记为已采用） */
export const recordIdeaPromotion = async (
  ideaId: string,
  promotion: Omit<IdeaPromotion, 'id' | 'promotedAt'>,
): Promise<IdeaItem> => {
  if (isIdeasLocalMode()) {
    const list = [...loadStore()]
    const idx = list.findIndex((item) => item.id === ideaId)
    if (idx < 0) {
      throw new Error('灵感条目不存在')
    }
    const current = list[idx]!
    const record: IdeaPromotion = {
      ...promotion,
      id: uid('promo'),
      promotedAt: new Date().toISOString(),
    }
    const next: IdeaItem = {
      ...current,
      status: 'used',
      maturity: 'ready',
      workId: current.workId ?? promotion.workId ?? null,
      workTitle: current.workTitle ?? promotion.workTitle ?? null,
      promotions: [record, ...current.promotions],
      updateTime: new Date().toISOString(),
    }
    list.splice(idx, 1, next)
    persist(list)
    return delay(structuredClone(next), 60)
  }

  const updated = await post<IdeaItem>(`${BASE}/${ideaId}/promotions`, {
    targetType: promotion.targetType,
    targetId: String(promotion.targetId),
    targetLabel: promotion.targetLabel,
    workId: promotion.workId != null && promotion.workId !== '' ? Number(promotion.workId) : undefined,
    workTitle: promotion.workTitle ?? undefined,
  })
  return normalizeIdea(updated)
}

/** 碰撞合并多条灵感 */
export const mergeIdeas = async (req: IdeaMergeRequest): Promise<IdeaItem> => {
  if (isIdeasLocalMode()) {
    const list = [...loadStore()]
    const sources = list.filter((item) => req.sourceIds.includes(item.id))
    const mergedTags = cleanTags(sources.flatMap((item) => item.tags))
    const now = new Date().toISOString()

    const created: IdeaItem = {
      id: uid('idea'),
      title: req.title?.trim() || '灵感碰撞融合',
      content: req.content.trim(),
      kind: req.kind,
      maturity: req.maturity,
      status: 'active',
      workId: req.workId ?? null,
      workTitle: req.workTitle ?? null,
      tags: mergedTags,
      pinned: false,
      notes: [
        {
          id: uid('note'),
          role: 'user',
          content: `由 ${sources.length} 条灵感碰撞合并：${sources
            .map((s) => `「${s.title || s.content.slice(0, 16)}」`)
            .join(' + ')}`,
          createTime: now,
        },
      ],
      promotions: [],
      mergedFromIds: [...req.sourceIds],
      createTime: now,
      updateTime: now,
    }

    const nextList = list.map((item) =>
      req.archiveSources && req.sourceIds.includes(item.id)
        ? { ...item, status: 'archived' as const, updateTime: now }
        : item,
    )
    persist([created, ...nextList])
    return delay(structuredClone(created), 90)
  }

  const created = await post<IdeaItem>(`${BASE}/merge`, {
    sourceIds: req.sourceIds.map((id) => Number(id)),
    title: req.title?.trim() || undefined,
    content: req.content.trim(),
    kind: req.kind,
    maturity: req.maturity,
    workId: req.workId != null && req.workId !== '' ? Number(req.workId) : undefined,
    archiveSources: req.archiveSources ?? true,
  })
  return normalizeIdea(created)
}

/** 恢复本地演示种子数据（仅本地体验模式有效） */
export const resetDemoIdeas = async (): Promise<IdeaItem[]> => {
  const seeded = buildSeedIdeas()
  persist(seeded)
  return delay(structuredClone(seeded), 120)
}

/** 关联作品名称同步辅助 */
export const resolveWorkTitle = (
  workId: EntityId | null | undefined,
  works: Array<{ id: EntityId; title: string }>,
): string | null => {
  if (workId == null || workId === '') return null
  return works.find((w) => String(w.id) === String(workId))?.title ?? null
}
