import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useWebMcpTools } from '../composables/useWebMcpTool'
import { useAuthStore } from '../stores/auth'
import { useThemeStore } from '../stores/theme'
import {
  createChapter,
  createWork,
  fetchChapter,
  fetchToc,
  fetchWorkDetail,
  fetchWorks,
} from '../api/work'
import { createLoreEntry, fetchLoreEntries } from '../api/lore'
import { fetchWritingContextPack, searchWorkMemory } from '../api/memory'
import {
  fetchCharacterImageGroups,
  fetchCharacterVoices,
  fetchWorkStyleBible,
} from '../api/casting'
import {
  fetchStoryboardEpisodeDetail,
  fetchStoryboardEpisodesLite,
  runPacingDiagnostics,
} from '../api/storyboard'
import type { ThemeMode } from '../utils/theme'
import type { LoreKind } from '../types/lore'
import type { WorkAudience, WorkStatus } from '../types/work'
import type { WebMcpToolDefinition } from '../types/webmcp'
import { useWebMcpState, webMcpErr, webMcpOk } from './registry'

const PAGE_ROUTES: Record<string, string> = {
  home: '/',
  works: '/works',
  characters: '/characters',
  casting: '/casting',
  storyboard: '/storyboard',
  canvas: '/canvas',
  episodes: '/episodes',
  lore: '/lore',
  timeline: '/timeline',
  memory: '/memory',
  prompts: '/prompts',
  skills: '/skills',
  discover: '/discover',
  mcp: '/mcp',
  'mcp-guide': '/mcp-guide',
  settings: '/settings',
  chat: '/chat',
  login: '/login',
}

const VALID_LORE_KINDS: readonly LoreKind[] = ['character', 'location', 'faction', 'item', 'rule']
const VALID_WORK_STATUSES: readonly WorkStatus[] = ['draft', 'serializing', 'paused', 'finished']
const VALID_AUDIENCES: readonly WorkAudience[] = ['male', 'female', 'general']
const VALID_THEMES: readonly ThemeMode[] = ['light', 'paper', 'dark']

const asTrimmedString = (val: unknown): string => (typeof val === 'string' ? val.trim() : '')

const asStringArray = (val: unknown): string[] | undefined => {
  if (!Array.isArray(val)) return undefined
  return val.map((item) => String(item).trim()).filter(Boolean)
}

const asPositiveInt = (val: unknown, fallback: number, max = 100): number => {
  const n = Number(val)
  if (!Number.isFinite(n) || n < 1) return fallback
  return Math.min(max, Math.floor(n))
}

/**
 * 在根组件 App.vue 中调用，统一挂载：
 * 1. 全局常驻工具（页面上下文、工作区导航、主题切换）；
 * 2. 登录后自动生效的核心业务工具（作品、章节、设定库、四层记忆、定妆与短剧分镜查询/创建）。
 *
 * 所有工具严格遵循「零删除」安全策略，写操作均在当前登录作者隔离域内执行。
 */
export const useGlobalScribeWebMcp = () => {
  const router = useRouter()
  const route = useRoute()
  const authStore = useAuthStore()
  const themeStore = useThemeStore()
  const webMcpState = useWebMcpState()

  const isLoggedIn = computed(() => authStore.isLoggedIn)

  const globalTools: WebMcpToolDefinition[] = [
    {
      name: 'scribe_get_page_context',
      title: '获取当前页面上下文',
      description:
        '返回 Nebula Scribe 当前打开的页面路径、路由参数、主题模式、登录用户信息，以及当前页面已挂载的全部 WebMCP 工具列表。',
      inputSchema: {
        type: 'object',
        properties: {},
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: () =>
        webMcpOk({
          path: route.fullPath,
          routeName: route.name ? String(route.name) : null,
          params: route.params,
          query: route.query,
          theme: themeStore.currentTheme,
          loggedIn: authStore.isLoggedIn,
          user: authStore.isLoggedIn
            ? {
                userId: authStore.user?.userId ?? null,
                displayName: authStore.displayName,
              }
            : null,
          webMcpSurface: webMcpState.surface.value,
          registeredTools: webMcpState.tools.value.map((t) => ({
            name: t.name,
            title: t.title,
            scope: t.scopeLabel,
            readOnly: Boolean(t.annotations.readOnlyHint),
          })),
        }),
    },
    {
      name: 'scribe_navigate',
      title: '导航到指定工作区页面',
      description:
        '在 Nebula Scribe 单页应用中切换到指定页面。支持普通工作区页面，也支持传 workId 打开作品详情（work-detail）或写作台（editor，可附带 chapterId）。',
      inputSchema: {
        type: 'object',
        properties: {
          page: {
            type: 'string',
            description: '目标页面标识',
            enum: [
              'home',
              'works',
              'work-detail',
              'editor',
              'characters',
              'casting',
              'storyboard',
              'canvas',
              'episodes',
              'lore',
              'timeline',
              'memory',
              'prompts',
              'skills',
              'discover',
              'mcp',
              'mcp-guide',
              'settings',
              'chat',
              'login',
            ],
          },
          workId: {
            type: 'string',
            description: '作品 ID（当 page 为 work-detail 或 editor 时必填）',
          },
          chapterId: {
            type: 'string',
            description: '章节 ID（当 page 为 editor 时可选）',
          },
        },
        required: ['page'],
      },
      annotations: { idempotentHint: true },
      execute: async (args) => {
        const page = asTrimmedString(args.page)
        const workId = asTrimmedString(args.workId)
        const chapterId = asTrimmedString(args.chapterId)

        let targetPath = ''
        if (page === 'work-detail') {
          if (!workId) return webMcpErr('跳转到作品详情页时必须提供 workId')
          targetPath = `/works/${encodeURIComponent(workId)}`
        } else if (page === 'editor') {
          if (!workId) return webMcpErr('跳转到写作台时必须提供 workId')
          targetPath = chapterId
            ? `/editor/${encodeURIComponent(workId)}/${encodeURIComponent(chapterId)}`
            : `/editor/${encodeURIComponent(workId)}`
        } else if (PAGE_ROUTES[page]) {
          targetPath = PAGE_ROUTES[page]!
        } else {
          return webMcpErr(`不支持的页面标识：${page}`)
        }

        await router.push(targetPath)
        return webMcpOk({ navigatedTo: router.currentRoute.value.fullPath }, `已导航到 ${targetPath}`)
      },
    },
    {
      name: 'scribe_set_theme',
      title: '切换写作台视觉主题',
      description: '切换 Nebula Scribe 的界面主题：light（浅色）、paper（纸张护眼）、dark（深色）。',
      inputSchema: {
        type: 'object',
        properties: {
          theme: {
            type: 'string',
            description: '目标主题',
            enum: ['light', 'paper', 'dark'],
          },
        },
        required: ['theme'],
      },
      annotations: { idempotentHint: true },
      execute: (args) => {
        const theme = asTrimmedString(args.theme) as ThemeMode
        if (!VALID_THEMES.includes(theme)) {
          return webMcpErr(`无效的主题模式：${theme}，可选值为 light / paper / dark`)
        }
        themeStore.apply(theme)
        return webMcpOk({ theme }, `已切换为 ${theme} 主题`)
      },
    },
  ]

  const authBusinessTools: WebMcpToolDefinition[] = [
    {
      name: 'scribe_list_works',
      title: '查询我的作品列表',
      description: '分页查询当前登录作者的小说/短剧作品列表，支持关键词、状态和排序筛选。',
      inputSchema: {
        type: 'object',
        properties: {
          keyword: { type: 'string', description: '标题、简介或标签搜索关键词' },
          status: {
            type: 'string',
            description: '按作品状态筛选',
            enum: ['draft', 'serializing', 'paused', 'finished'],
          },
          sort: {
            type: 'string',
            description: '排序方式',
            enum: ['recent', 'created', 'words', 'title'],
          },
          pageNum: { type: 'integer', description: '页码，默认 1', minimum: 1 },
          pageSize: { type: 'integer', description: '每页数量，默认 20，最大 50', minimum: 1, maximum: 50 },
        },
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: async (args) => {
        const rawStatus = asTrimmedString(args.status) as WorkStatus
        const status = VALID_WORK_STATUSES.includes(rawStatus) ? rawStatus : undefined
        const page = await fetchWorks({
          keyword: asTrimmedString(args.keyword) || undefined,
          status,
          sort: asTrimmedString(args.sort) || 'recent',
          pageNum: asPositiveInt(args.pageNum, 1, 1000),
          pageSize: asPositiveInt(args.pageSize, 20, 50),
        })
        return webMcpOk({
          total: page.total,
          current: page.current,
          size: page.size,
          works: page.records.map((w) => ({
            id: String(w.id),
            title: w.title,
            genre: w.genre ?? null,
            status: w.status,
            wordCount: w.wordCount,
            chapterCount: w.chapterCount,
            summary: w.summary ?? null,
            updateTime: w.updateTime ?? null,
          })),
        })
      },
    },
    {
      name: 'scribe_get_work_detail',
      title: '获取作品详情与目录',
      description: '读取指定作品的完整元信息以及分卷、章节目录结构（不含各章正文）。',
      inputSchema: {
        type: 'object',
        properties: {
          workId: { type: 'string', description: '作品 ID' },
        },
        required: ['workId'],
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: async (args) => {
        const workId = asTrimmedString(args.workId)
        if (!workId) return webMcpErr('缺少必填参数 workId')
        const [work, toc] = await Promise.all([fetchWorkDetail(workId), fetchToc(workId)])
        return webMcpOk({
          work: {
            id: String(work.id),
            title: work.title,
            genre: work.genre ?? null,
            audience: work.audience ?? null,
            status: work.status,
            summary: work.summary ?? null,
            logline: work.logline ?? null,
            intro: work.intro ?? null,
            protagonists: work.protagonists ?? [],
            tags: work.tags ?? [],
            wordCount: work.wordCount,
            chapterCount: work.chapterCount,
            targetWordCount: work.targetWordCount ?? null,
          },
          volumes: toc.volumes.map((v) => ({
            id: String(v.id),
            title: v.title,
            synopsis: v.synopsis ?? null,
            sortOrder: v.sortOrder,
          })),
          chapters: toc.chapters.map((c) => ({
            id: String(c.id),
            volumeId: c.volumeId != null ? String(c.volumeId) : null,
            title: c.title,
            status: c.status,
            wordCount: c.wordCount,
            synopsis: c.synopsis ?? null,
          })),
        })
      },
    },
    {
      name: 'scribe_create_work',
      title: '新建小说/短剧作品',
      description: '创建一部新作品，可选自动跳转到新作品详情页。',
      inputSchema: {
        type: 'object',
        properties: {
          title: { type: 'string', description: '作品书名（必填）' },
          genre: { type: 'string', description: '题材，例如 古风悬疑 / 都市逆袭 / 科幻' },
          audience: { type: 'string', description: '目标读者', enum: ['male', 'female', 'general'] },
          summary: { type: 'string', description: '一句话简介' },
          logline: { type: 'string', description: '核心冲突 / 立意' },
          protagonists: {
            type: 'array',
            items: { type: 'string' },
            description: '主角名字列表',
          },
          tags: {
            type: 'array',
            items: { type: 'string' },
            description: '作品标签列表',
          },
          targetWordCount: { type: 'integer', description: '目标总字数', minimum: 1000 },
          openAfterCreate: { type: 'boolean', description: '创建后是否立即跳转到作品详情页，默认 false' },
        },
        required: ['title'],
      },
      execute: async (args) => {
        const title = asTrimmedString(args.title)
        if (!title) return webMcpErr('作品书名 title 不能为空')
        const rawAudience = asTrimmedString(args.audience) as WorkAudience
        const audience = VALID_AUDIENCES.includes(rawAudience) ? rawAudience : undefined
        const targetWordCount =
          args.targetWordCount !== undefined ? asPositiveInt(args.targetWordCount, 100000, 10_000_000) : undefined

        const created = await createWork({
          title,
          genre: asTrimmedString(args.genre) || undefined,
          audience,
          summary: asTrimmedString(args.summary) || undefined,
          logline: asTrimmedString(args.logline) || undefined,
          protagonists: asStringArray(args.protagonists),
          tags: asStringArray(args.tags),
          targetWordCount,
        })

        if (args.openAfterCreate === true) {
          await router.push(`/works/${encodeURIComponent(String(created.id))}`)
        }

        return webMcpOk(
          {
            id: String(created.id),
            title: created.title,
            detailPath: `/works/${created.id}`,
          },
          `已创建作品《${created.title}》`,
        )
      },
    },
    {
      name: 'scribe_get_chapter',
      title: '读取章节正文与元信息',
      description: '读取指定作品中某一章的标题、梗概、状态、修订号（revision）和完整正文。',
      inputSchema: {
        type: 'object',
        properties: {
          workId: { type: 'string', description: '作品 ID' },
          chapterId: { type: 'string', description: '章节 ID' },
        },
        required: ['workId', 'chapterId'],
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: async (args) => {
        const workId = asTrimmedString(args.workId)
        const chapterId = asTrimmedString(args.chapterId)
        if (!workId || !chapterId) return webMcpErr('缺少必填参数 workId 或 chapterId')
        const detail = await fetchChapter(workId, chapterId)
        return webMcpOk({
          id: String(detail.id),
          workId: String(detail.workId),
          volumeId: detail.volumeId != null ? String(detail.volumeId) : null,
          title: detail.title,
          status: detail.status,
          wordCount: detail.wordCount,
          revision: detail.revision,
          synopsis: detail.synopsis ?? null,
          content: detail.content,
          updateTime: detail.updateTime ?? null,
        })
      },
    },
    {
      name: 'scribe_create_chapter',
      title: '新建章节',
      description: '在指定作品下新建一个章节，可选指定分卷并在创建后直接打开写作台。',
      inputSchema: {
        type: 'object',
        properties: {
          workId: { type: 'string', description: '作品 ID' },
          title: { type: 'string', description: '章节标题（不传则自动命名「第 N 章」）' },
          volumeId: { type: 'string', description: '所属卷 ID（可选）' },
          openInEditor: { type: 'boolean', description: '创建后是否立即在写作台打开该章，默认 false' },
        },
        required: ['workId'],
      },
      execute: async (args) => {
        const workId = asTrimmedString(args.workId)
        if (!workId) return webMcpErr('缺少必填参数 workId')
        const created = await createChapter(workId, {
          title: asTrimmedString(args.title) || undefined,
          volumeId: asTrimmedString(args.volumeId) || undefined,
        })
        const editorPath = `/editor/${workId}/${created.id}`
        if (args.openInEditor === true) {
          await router.push(editorPath)
        }
        return webMcpOk(
          {
            id: String(created.id),
            workId: String(created.workId),
            title: created.title,
            revision: created.revision,
            editorPath,
          },
          `已新建章节「${created.title}」`,
        )
      },
    },
    {
      name: 'scribe_list_lore',
      title: '查询作品设定库',
      description: '列出指定作品下的设定条目（人物、地点、势力、道具、世界观规则），支持按分类过滤。',
      inputSchema: {
        type: 'object',
        properties: {
          workId: { type: 'string', description: '作品 ID' },
          kind: {
            type: 'string',
            description: '设定类型过滤',
            enum: ['character', 'location', 'faction', 'item', 'rule'],
          },
        },
        required: ['workId'],
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: async (args) => {
        const workId = asTrimmedString(args.workId)
        if (!workId) return webMcpErr('缺少必填参数 workId')
        const rawKind = asTrimmedString(args.kind) as LoreKind
        const kind = VALID_LORE_KINDS.includes(rawKind) ? rawKind : undefined
        const entries = await fetchLoreEntries(workId, kind)
        return webMcpOk({
          count: entries.length,
          entries: entries.map((item) => ({
            id: String(item.id),
            kind: item.kind,
            name: item.name,
            aliases: item.aliases ?? [],
            summary: item.summary ?? null,
            tags: item.tags ?? [],
            pinned: Boolean(item.pinned),
          })),
        })
      },
    },
    {
      name: 'scribe_create_lore',
      title: '新建设定库条目',
      description: '为指定作品新增人物、地点、势力、道具或规则设定。同一作品内名称不可重复。',
      inputSchema: {
        type: 'object',
        properties: {
          workId: { type: 'string', description: '作品 ID' },
          kind: {
            type: 'string',
            description: '设定分类',
            enum: ['character', 'location', 'faction', 'item', 'rule'],
          },
          name: { type: 'string', description: '设定名称' },
          summary: { type: 'string', description: '一句话摘要' },
          detail: { type: 'string', description: '详细设定（支持 Markdown）' },
          aliases: { type: 'array', items: { type: 'string' }, description: '别名列表' },
          tags: { type: 'array', items: { type: 'string' }, description: '标签列表' },
          pinned: { type: 'boolean', description: '是否常驻注入 AI 写作上下文' },
        },
        required: ['workId', 'kind', 'name'],
      },
      execute: async (args) => {
        const workId = asTrimmedString(args.workId)
        const kind = asTrimmedString(args.kind) as LoreKind
        const name = asTrimmedString(args.name)
        if (!workId || !name) return webMcpErr('缺少必填参数 workId 或 name')
        if (!VALID_LORE_KINDS.includes(kind)) {
          return webMcpErr(`无效的设定分类 kind：${kind}`)
        }
        const created = await createLoreEntry(workId, {
          kind,
          name,
          summary: asTrimmedString(args.summary) || undefined,
          detail: asTrimmedString(args.detail) || undefined,
          aliases: asStringArray(args.aliases),
          tags: asStringArray(args.tags),
          pinned: Boolean(args.pinned),
        })
        return webMcpOk(
          {
            id: String(created.id),
            kind: created.kind,
            name: created.name,
          },
          `已新增设定「${created.name}」`,
        )
      },
    },
    {
      name: 'scribe_search_memory',
      title: '检索作品四层记忆',
      description: '按关键词召回指定作品中的单章记忆卡、未回收伏笔账本与角色状态快照，防止长篇续写吃书。',
      inputSchema: {
        type: 'object',
        properties: {
          workId: { type: 'string', description: '作品 ID' },
          query: { type: 'string', description: '检索关键词或场景描述' },
          limit: { type: 'integer', description: '最多返回条数，默认 8', minimum: 1, maximum: 20 },
        },
        required: ['workId', 'query'],
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: async (args) => {
        const workId = asTrimmedString(args.workId)
        const query = asTrimmedString(args.query)
        if (!workId || !query) return webMcpErr('缺少必填参数 workId 或 query')
        const hits = await searchWorkMemory(workId, query, asPositiveInt(args.limit, 8, 20))
        return webMcpOk({ count: hits.length, hits })
      },
    },
    {
      name: 'scribe_get_writing_context',
      title: '装配写作记忆上下文包',
      description: '一键装配指定作品的 L0 文风规范 + L1 近期章摘要 + L2 实体状态与待回收伏笔 + L3 场景召回，返回可直接用于续写的 renderedPrompt。',
      inputSchema: {
        type: 'object',
        properties: {
          workId: { type: 'string', description: '作品 ID' },
          chapterId: { type: 'string', description: '当前准备续写的章节 ID（可选）' },
          sceneHint: { type: 'string', description: '下一场戏的关键元素提示，用于触发 L3 记忆召回（可选）' },
        },
        required: ['workId'],
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: async (args) => {
        const workId = asTrimmedString(args.workId)
        if (!workId) return webMcpErr('缺少必填参数 workId')
        const pack = await fetchWritingContextPack(workId, {
          chapterId: asTrimmedString(args.chapterId) || undefined,
          sceneHint: asTrimmedString(args.sceneHint) || undefined,
        })
        return webMcpOk({
          workTitle: pack.workTitle,
          estimatedTokens: pack.estimatedTokens,
          openForeshadowingCount: pack.l2OpenForeshadowings.length,
          entityStateCount: pack.l2EntityStates.length,
          recallHitCount: pack.l3RecallHits.length,
          renderedPrompt: pack.renderedPrompt,
        })
      },
    },
    {
      name: 'scribe_list_casting_groups',
      title: '查看视觉定妆与画风圣经',
      description: '查询指定作品的全剧画风圣经（Style Bible）及角色/场景/道具的视觉定妆图集组。',
      inputSchema: {
        type: 'object',
        properties: {
          workId: { type: 'string', description: '作品 ID' },
          characterId: { type: 'string', description: '按设定条目 ID 过滤（可选）' },
        },
        required: ['workId'],
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: async (args) => {
        const workId = asTrimmedString(args.workId)
        if (!workId) return webMcpErr('缺少必填参数 workId')
        const characterId = asTrimmedString(args.characterId) || undefined
        const [styleBible, groups] = await Promise.all([
          fetchWorkStyleBible(workId).catch(() => null),
          fetchCharacterImageGroups(workId, characterId),
        ])
        return webMcpOk({
          styleBible,
          groupCount: groups.length,
          groups: groups.map((g) => ({
            id: g.id,
            characterId: String(g.characterId),
            name: g.name,
            style: g.style,
            aspectRatio: g.aspectRatio,
            status: g.status,
            isDefault: g.isDefault,
            imageCount: g.images.length,
            visualPrompt: g.visualPrompt ?? null,
          })),
        })
      },
    },
    {
      name: 'scribe_list_storyboard_episodes',
      title: '查看短剧分镜集与节奏体检',
      description:
        '查询指定作品的短剧分镜集列表；当传入 episodeId 时，额外返回该集完整镜头列表和 AI 编导节奏体检报告。',
      inputSchema: {
        type: 'object',
        properties: {
          workId: { type: 'string', description: '作品 ID' },
          episodeId: { type: 'string', description: '分镜集 ID（可选，传入后返回该集明细与节奏体检）' },
        },
        required: ['workId'],
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: async (args) => {
        const workId = asTrimmedString(args.workId)
        if (!workId) return webMcpErr('缺少必填参数 workId')
        const episodeId = asTrimmedString(args.episodeId)

        if (episodeId) {
          const [detail, voices] = await Promise.all([
            fetchStoryboardEpisodeDetail(workId, episodeId),
            fetchCharacterVoices(workId).catch(() => []),
          ])
          const diagnostics = runPacingDiagnostics(detail, voices)
          return webMcpOk({
            episode: {
              id: detail.id,
              episodeNo: detail.episodeNo,
              title: detail.title,
              aspectRatio: detail.aspectRatio,
              targetDurationSec: detail.targetDurationSec,
              hook: detail.hook ?? null,
              climax: detail.climax ?? null,
              cliffhanger: detail.cliffhanger ?? null,
              shotCount: detail.shots.length,
            },
            pacingDiagnostics: diagnostics,
            shots: detail.shots.map((s, idx) => ({
              code: `S${String(idx + 1).padStart(2, '0')}`,
              id: s.id,
              durationSec: s.durationSec,
              shotSize: s.shotSize,
              cameraMove: s.cameraMove,
              beatType: s.beatType,
              tension: s.tension,
              visualAction: s.visualAction,
              dialogue: s.dialogue ?? null,
              takeCount: s.takes.length,
            })),
          })
        }

        const episodes = await fetchStoryboardEpisodesLite(workId)
        return webMcpOk({
          count: episodes.length,
          episodes: episodes.map((ep) => ({
            id: ep.id,
            episodeNo: ep.episodeNo,
            title: ep.title,
            aspectRatio: ep.aspectRatio,
            targetDurationSec: ep.targetDurationSec,
            shotCount: ep.shotCount ?? ep.shots.length,
            totalDurationSec: ep.totalDurationSec ?? ep.shots.reduce((sum, s) => sum + s.durationSec, 0),
          })),
        })
      },
    },
  ]

  useWebMcpTools(globalTools, {
    scope: 'global',
    scopeLabel: '全局可用',
  })

  useWebMcpTools(authBusinessTools, {
    scope: 'auth',
    scopeLabel: '登录后核心业务',
    enabled: isLoggedIn,
  })
}
