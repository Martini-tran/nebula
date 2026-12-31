import { get } from '../utils/request'
import { delay, useMockFor } from './mock'
import type { McpCatalog, McpProfile, McpToolGroup } from '../types/mcp'

/**
 * 写作台 MCP 实时目录接口：GET /scribe/mcp/catalog。
 * 后端未启动或开启 Mock 时自动回退内置完整目录，保证说明页随时可浏览。
 */
const BASE = '/scribe'

const FALLBACK_GROUPS: McpToolGroup[] = [
  {
    groupId: 'writing',
    groupName: '作品与章节写作',
    description: '读取作品圣经与目录正文，支持新建/修改作品、分卷与带乐观锁校验的章节正文保存。',
    tools: [
      {
        name: 'get_work_bible',
        title: '获取作品写作与编导开场包',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '一次拉取作品详情、卷章目录（不含正文）、全剧画风圣经、已固定设定条目及角色音色档案。',
        safetyNote: '只读聚合接口，单次调用替代多次基础查询。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: { workId: { type: 'string', description: '作品ID' } },
        },
      },
      {
        name: 'list_works',
        title: '列出我的作品',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '分页查询当前作者名下作品列表，支持按关键词、连载状态与排序方式筛选。',
        inputSchema: {
          type: 'object',
          properties: {
            keyword: { type: 'string', description: '书名或简介关键词' },
            status: { type: 'string', description: '连载状态', enum: ['draft', 'serializing', 'paused', 'finished'] },
            sort: { type: 'string', description: '排序方式', enum: ['recent', 'created', 'words', 'title'] },
          },
        },
      },
      {
        name: 'get_toc',
        title: '获取作品卷章目录',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '获取全部分卷与章节目录（不含正文以节省上下文）。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: { workId: { type: 'string', description: '作品ID' } },
        },
      },
      {
        name: 'get_chapter',
        title: '读取单章正文与修订号',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '读取指定章节完整纯文本正文、梗概、状态与当前 revision（乐观锁修订号）。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'chapterId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            chapterId: { type: 'string', description: '章节ID' },
          },
        },
      },
      {
        name: 'create_work',
        title: '新建作品',
        kind: 'add',
        kindLabel: '新增',
        plannedScope: 'scribe:chapter:write',
        description: '在当前作者名下新建一部长篇小说/短剧底本作品。',
        inputSchema: {
          type: 'object',
          required: ['title'],
          properties: {
            title: { type: 'string', description: '作品标题' },
            genre: { type: 'string', description: '题材类型' },
            summary: { type: 'string', description: '一句话简介' },
            protagonists: { type: 'array', description: '主角名列表' },
            tags: { type: 'array', description: '标签列表' },
          },
        },
      },
      {
        name: 'update_work',
        title: '更新作品信息',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:chapter:write',
        description: '局部合并更新作品标题、简介、题材、标签或连载状态，未传字段沿用原值。',
        safetyNote: '自动以原作品详情补齐未传字段，避免误清空已有数据。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            title: { type: 'string', description: '作品标题' },
            status: { type: 'string', description: '作品状态' },
          },
        },
      },
      {
        name: 'save_volume',
        title: '新建或修改分卷',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:chapter:write',
        description: '不传 volumeId 新建一卷（首卷自动收编无卷章节）；传 volumeId 更新卷名与卷梗概。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            volumeId: { type: 'string', description: '分卷ID（可选）' },
            title: { type: 'string', description: '分卷标题' },
            synopsis: { type: 'string', description: '本卷梗概' },
          },
        },
      },
      {
        name: 'create_chapter',
        title: '新建章节',
        kind: 'add',
        kindLabel: '新增',
        plannedScope: 'scribe:chapter:write',
        description: '在作品或指定分卷末尾新建空白章节，返回章节详情及初始 revision。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            volumeId: { type: 'string', description: '所属分卷ID（可选）' },
            title: { type: 'string', description: '章节标题' },
          },
        },
      },
      {
        name: 'save_chapter',
        title: '保存章节内容',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:chapter:write',
        description: '局部更新章节标题、梗概、状态或纯文本正文，必须携带最新 revision 修订号。',
        safetyNote: '强制 revision 乐观锁校验，避免并发覆盖网页端手稿。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'chapterId', 'revision'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            chapterId: { type: 'string', description: '章节ID' },
            revision: { type: 'integer', description: '最新修订号' },
            content: { type: 'string', description: '章节正文' },
          },
        },
      },
    ],
  },
  {
    groupId: 'plot_upload',
    groupName: '本地 AI 剧情上传',
    description: '将本地 AI 生成的完整故事大纲、分卷章节、设定库、人物关系网、时间线与画风音色一键上传到平台进行可视化审阅。',
    tools: [
      {
        name: 'upload_plot_package',
        title: '一键上传完整剧情包',
        kind: 'add',
        kindLabel: '新增',
        plannedScope: 'scribe:chapter:write',
        description: '单次调用即可上传作品、分卷、章节正文、设定库、关系网、时间线、画风圣经与角色音色；支持全中文名称与章节标题自动解析 ID。',
        safetyNote: '单数据库事务落库；向已有作品增量导入时，同名设定默认复用不覆盖（需显式 overwriteExisting=true 才覆盖）。',
        inputSchema: {
          type: 'object',
          properties: {
            workId: { type: 'string', description: '已有作品ID（不传则按 work 新建作品）' },
            work: { type: 'object', description: '新建作品元数据' },
            volumes: { type: 'array', description: '按分卷组织的章节结构' },
            chapters: { type: 'array', description: '平铺章节列表' },
            lore: { type: 'array', description: '人物/地点/势力/物品/规则设定' },
            relations: { type: 'array', description: '关系网（sourceName/targetName 自动解析）' },
            timeline: { type: 'array', description: '时间线（chapterTitle/loreNames 自动解析）' },
            styleBible: { type: 'object', description: '全剧画风圣经' },
            voices: { type: 'array', description: '角色音色（characterName 自动匹配）' },
          },
        },
      },
      {
        name: 'batch_upload_chapters',
        title: '批量上传多章正文',
        kind: 'add',
        kindLabel: '新增',
        plannedScope: 'scribe:chapter:write',
        description: '将本地 AI 批量生成的多个章节一次性推送到指定作品或分卷；支持 updateByTitle=true 按标题增量更新。',
        safetyNote: '默认仅追加新章节；开启 updateByTitle=true 时仅更新标题精确命中的既有章节。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'chapters'],
          properties: {
            workId: { type: 'string', description: '目标作品ID' },
            volumeId: { type: 'string', description: '目标分卷ID（可选）' },
            updateByTitle: { type: 'boolean', description: '是否按标题覆盖更新既有章节' },
            chapters: { type: 'array', description: '待上传章节列表' },
          },
        },
      },
    ],
  },
  {
    groupId: 'memory',
    groupName: '长篇小说记忆系统',
    description: '维护 L0 文风硬规则、L1 单章记忆卡、L2 伏笔账本与角色状态快照，以及可插拔升级 RAG 的 L3 细节召回。',
    tools: [
      {
        name: 'get_writing_context',
        title: '获取 4 层写作记忆上下文包',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '写新章或续写前调一次即可自动拼装 L0 文风规则 + L1 近期单章记忆卡与上章尾段 + L2 未回收伏笔与角色状态 + L3 细节召回。',
        safetyNote: '底层 L3 默认零向量库关键词匹配，后续无缝升级向量 RAG。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            chapterId: { type: 'string', description: '聚焦章节ID（防剧透截断）' },
            sceneHint: { type: 'string', description: '本场剧情意图或关键词' },
          },
        },
      },
      {
        name: 'search_work_memory',
        title: '检索全书长期记忆与前文细节',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '在单章记忆卡、伏笔、角色状态、设定详情与历史正文中按相关度检索片段。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            query: { type: 'string', description: '检索关键词或问题' },
            limit: { type: 'integer', description: '最多返回条数' },
          },
        },
      },
      {
        name: 'save_writing_style',
        title: '保存 L0 文风与硬规则记忆',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:lore:write',
        description: '配置叙事视角、语言基调、断章节奏与忌讳词红线。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            pov: { type: 'string', description: '叙事视角' },
            tenseAndTone: { type: 'string', description: '语言基调' },
            tabooRules: { type: 'array', description: '忌讳红线列表' },
          },
        },
      },
      {
        name: 'save_chapter_memory',
        title: '保存 L1 单章记忆卡',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:chapter:write',
        description: '写完或上传章节后沉淀本章核心摘要、关键转折、出场角色与章尾钩子。',
        safetyNote: '自动记录当前章节修订号，便于正文修改后识别过期记忆卡。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'chapterId', 'summary'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            chapterId: { type: 'string', description: '章节ID' },
            summary: { type: 'string', description: '本章剧情摘要' },
            endingHook: { type: 'string', description: '章尾悬念钩子' },
          },
        },
      },
      {
        name: 'save_foreshadowing',
        title: '登记或更新 L2 伏笔账本',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:lore:write',
        description: '登记新埋伏笔或更新状态为已回收（paid_off）。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'title', 'detail'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            foreshadowingId: { type: 'string', description: '伏笔ID（不传为新建）' },
            title: { type: 'string', description: '伏笔标题' },
            status: { type: 'string', description: '状态', enum: ['open', 'paid_off', 'abandoned'] },
          },
        },
      },
      {
        name: 'save_entity_state',
        title: '更新 L2 角色或实体最新状态快照',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:lore:write',
        description: '更新角色或关键道具的位置、伤势/完好度、持有物品与秘密知情边界。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'loreEntryId', 'statusSummary'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            loreEntryId: { type: 'string', description: '设定条目ID' },
            statusSummary: { type: 'string', description: '当前最新核心状态' },
            possessions: { type: 'array', description: '持有物品列表' },
          },
        },
      },
    ],
  },
  {
    groupId: 'world',
    groupName: '设定、关系与时间线',
    description: '维护小说世界观设定（人物/地点/势力/物品/规则）、人物关系图谱与多轨故事时间线。',
    tools: [
      {
        name: 'list_lore',
        title: '列出作品设定条目',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '按类型列出作品下设定条目摘要。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            kind: { type: 'string', description: '设定类型', enum: ['character', 'location', 'faction', 'item', 'rule'] },
          },
        },
      },
      {
        name: 'get_lore',
        title: '读取单条设定详情',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '读取指定设定条目的完整信息（含 Markdown 详细设定 detail）。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'entryId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            entryId: { type: 'string', description: '设定条目ID' },
          },
        },
      },
      {
        name: 'list_relations',
        title: '列出设定关系网',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '获取作品下人物与设定之间的有向关系边列表。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: { workId: { type: 'string', description: '作品ID' } },
        },
      },
      {
        name: 'list_timeline',
        title: '列出剧情时间线',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '按故事内顺序获取作品时间线事件列表，可按故事线过滤。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            track: { type: 'string', description: '故事线', enum: ['main', 'sub', 'hidden', 'flashback'] },
          },
        },
      },
      {
        name: 'save_lore',
        title: '新建或更新设定条目',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:lore:write',
        description: '不传 entryId 新建设定；传 entryId 覆盖更新设定。作品内名称唯一。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'kind', 'name'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            entryId: { type: 'string', description: '设定ID（可选）' },
            kind: { type: 'string', description: '设定类型' },
            name: { type: 'string', description: '设定名称' },
          },
        },
      },
      {
        name: 'create_relation',
        title: '新建设定关系边',
        kind: 'add',
        kindLabel: '新增',
        plannedScope: 'scribe:lore:write',
        description: '在两个同作品设定条目之间新建有向关系边。',
        safetyNote: '自动校验两端节点归属同一作品且不为同一节点。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'sourceId', 'targetId', 'label', 'category'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            sourceId: { type: 'string', description: '源设定ID' },
            targetId: { type: 'string', description: '目标设定ID' },
            label: { type: 'string', description: '关系标签' },
            category: { type: 'string', description: '语义类别', enum: ['ally', 'rival', 'secret', 'belong', 'other'] },
          },
        },
      },
      {
        name: 'save_timeline_event',
        title: '新建或更新剧情时间线事件',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:lore:write',
        description: '不传 eventId 新增时间线事件；传 eventId 更新对应事件。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'timeLabel', 'title', 'track'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            eventId: { type: 'string', description: '事件ID（可选）' },
            timeLabel: { type: 'string', description: '故事内时间' },
            title: { type: 'string', description: '事件标题' },
            track: { type: 'string', description: '故事线' },
          },
        },
      },
    ],
  },
  {
    groupId: 'drama',
    groupName: '短剧定妆、分镜与发行',
    description: '打通视觉定妆图集组、全剧画风圣经、角色音色、分镜拆解、AI 生图/生视频单镜回写与多平台短剧发行矩阵。',
    tools: [
      {
        name: 'get_episode_pack',
        title: '获取单集制片聚合包',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '一次拉取单集分镜、关联章节原文、时间线事件、引用定妆参考图组、画风圣经与角色音色。',
        safetyNote: '只读聚合接口，供 AI 编导评审或生视频 Agent 直接消费。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'episodeId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            episodeId: { type: 'string', description: '分镜集ID' },
          },
        },
      },
      {
        name: 'list_casting_groups',
        title: '列出视觉定妆图集组',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '获取作品下人物/场景/道具的多图定妆组及组内参考图。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            characterId: { type: 'string', description: '资产设定ID（可选）' },
          },
        },
      },
      {
        name: 'list_episodes',
        title: '列出全部分镜集',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '获取作品下全部分镜集概览（集号、标题、镜头数、总时长与三段骨架）。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            includeShots: { type: 'boolean', description: '是否附带完整镜头列表' },
          },
        },
      },
      {
        name: 'get_distribution',
        title: '获取作品与各集发行状态',
        kind: 'read',
        kindLabel: '只读',
        plannedScope: 'scribe:read',
        description: '一次返回作品级发行总配置及全部单集的制片阶段与多平台排期复盘状态。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: { workId: { type: 'string', description: '作品ID' } },
        },
      },
      {
        name: 'save_style_bible',
        title: '保存全剧画风圣经',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:drama:write',
        description: '保存全剧默认画风、目标画幅、光影色彩基调与全局正/负向画风提示词。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'style', 'aspectRatio'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            style: { type: 'string', description: '画风编码' },
            aspectRatio: { type: 'string', description: '目标画幅，如 9:16' },
            stylePrompt: { type: 'string', description: '全局画风提示词' },
          },
        },
      },
      {
        name: 'save_character_voice',
        title: '保存角色音色档案',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:drama:write',
        description: '配置角色声线人设、基准语速（字/秒）、情绪基调与 TTS 音色ID。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'characterId', 'voiceTone'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            characterId: { type: 'string', description: '角色设定ID' },
            voiceTone: { type: 'string', description: '声线人设定位' },
            speakingRate: { type: 'number', description: '基准语速（字/秒）' },
          },
        },
      },
      {
        name: 'save_casting_group',
        title: '新建或更新视觉定妆组',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:drama:write',
        description: '新建或更新人物/场景/道具的多图定妆组与一致性提示词。',
        safetyNote: '锁定为 locked 前须确保组内至少有 1 张参考图。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            groupId: { type: 'string', description: '图集组ID（不传为新建）' },
            characterId: { type: 'string', description: '关联资产设定ID' },
            name: { type: 'string', description: '图集组名称' },
          },
        },
      },
      {
        name: 'add_casting_images',
        title: '批量回写定妆参考图',
        kind: 'add',
        kindLabel: '新增',
        plannedScope: 'scribe:drama:write',
        description: '向定妆组批量追加一张或多张参考图 URL，适配生图 Agent 自动回写三视图与表情图。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'groupId', 'items'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            groupId: { type: 'string', description: '定妆组ID' },
            items: { type: 'array', description: '待追加图片列表' },
          },
        },
      },
      {
        name: 'save_episode',
        title: '新建或更新分镜集骨架',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:drama:write',
        description: '新建或更新短剧分镜集（集号、标题、来源章节、时间线、钩子/爆点/卡点）。',
        inputSchema: {
          type: 'object',
          required: ['workId'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            episodeId: { type: 'string', description: '分镜集ID（不传为新建）' },
            episodeNo: { type: 'integer', description: '剧集编号' },
            title: { type: 'string', description: '单集标题' },
          },
        },
      },
      {
        name: 'save_episode_shots',
        title: '整集保存分镜镜头列表',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:drama:write',
        description: '整集保存有序镜头列表；已有镜头时默认拒绝静默覆盖，需合并后传 overwrite=true。',
        safetyNote: '防误覆盖保护：已有镜头时须传 overwrite=true；单镜回写请用 append_shot_take。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'episodeId', 'shots'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            episodeId: { type: 'string', description: '分镜集ID' },
            overwrite: { type: 'boolean', description: '已有镜头时是否确认覆盖' },
            shots: { type: 'array', description: '完整有序镜头列表' },
          },
        },
      },
      {
        name: 'append_shot_take',
        title: '单镜回写首帧或视频 Take',
        kind: 'add',
        kindLabel: '新增',
        plannedScope: 'scribe:drama:write',
        description: '向单个镜头精准追加一条首帧或视频版本（Take），可选设为入片并自动推进状态，无需重写整集。',
        safetyNote: '非破坏性追加，保留历史抽卡版本供导演对比切换。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'episodeId', 'shotId', 'imageUrl'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            episodeId: { type: 'string', description: '分镜集ID' },
            shotId: { type: 'string', description: '目标镜头ID' },
            kind: { type: 'string', description: '素材类型', enum: ['keyframe', 'video'] },
            imageUrl: { type: 'string', description: '首帧/封面图URL' },
            videoUrl: { type: 'string', description: '视频URL（可选）' },
            select: { type: 'boolean', description: '是否立即设为入片版' },
          },
        },
      },
      {
        name: 'save_distribution_config',
        title: '保存作品发行总配置',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:drama:write',
        description: '保存全剧启用平台矩阵、变现模式、免费集数上限、计划总集数与备案宣发信息。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'enabledPlatforms', 'monetizationModel', 'freeEpisodeLimit', 'plannedTotalEpisodes'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            enabledPlatforms: { type: 'array', description: '启用平台列表' },
            monetizationModel: { type: 'string', description: '变现模式' },
          },
        },
      },
      {
        name: 'save_episode_distribution',
        title: '保存单集制片进度与多平台排期',
        kind: 'change',
        kindLabel: '修改',
        plannedScope: 'scribe:drama:write',
        description: '更新单集制片阶段、付费属性、9:16 封面文案及各平台发布状态、标题与标签。',
        inputSchema: {
          type: 'object',
          required: ['workId', 'episodeId', 'stage', 'accessType', 'releases'],
          properties: {
            workId: { type: 'string', description: '作品ID' },
            episodeId: { type: 'string', description: '分镜集ID' },
            stage: { type: 'string', description: '制片阶段' },
            accessType: { type: 'string', description: '解锁策略' },
            releases: { type: 'array', description: '各平台发布记录' },
          },
        },
      },
    ],
  },
]

const FALLBACK_CATALOG: McpCatalog = {
  serverName: 'nebula-scribe',
  serverVersion: '1.0.0',
  endpointPath: '/scribe/mcp',
  transport: 'Streamable HTTP（无状态 POST JSON-RPC 2.0）',
  scopeEnforced: false,
  authSummary:
    '当前暂不区分细粒度权限：凭有效 API Key（apikey 请求头）或登录态即可调用全部工具，数据按作者账号严格隔离；各工具已预留 Scope 标识以便后续扩展。',
  instructions:
    '支持本地 AI 读取写作台圣经与章节、一键上传完整剧情包（upload_plot_package）、以及短剧分镜拆解与生视频单镜回写（append_shot_take）。',
  totalTools: FALLBACK_GROUPS.reduce((sum, g) => sum + g.tools.length, 0),
  groups: FALLBACK_GROUPS,
}

/**
 * 拉取写作台 MCP 实时目录（支持按 profile=full|writing|drama 裁剪；失败或 Mock 模式下回退本地目录）。
 */
export const fetchMcpCatalog = async (
  profile: McpProfile = 'full',
): Promise<{ catalog: McpCatalog; live: boolean }> => {
  if (useMockFor('mcp')) {
    return delay({ catalog: { ...FALLBACK_CATALOG, profile }, live: false }, 120)
  }
  try {
    const params = profile && profile !== 'full' ? { profile } : undefined
    const catalog = await get<McpCatalog>(`${BASE}/mcp/catalog`, { params })
    return { catalog, live: true }
  } catch {
    return { catalog: { ...FALLBACK_CATALOG, profile }, live: false }
  }
}
