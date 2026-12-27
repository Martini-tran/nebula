/**
 * 站点级静态文案与导航配置。
 */

export interface NavItem {
  label: string
  href: string
  icon?: string
  /** route=站内路由，external=外链，soon=占位未上线 */
  kind: 'route' | 'external' | 'soon'
}

export const product = {
  name: 'Scribe',
  tagline: '从长篇小说到 AI 短剧分镜：写得稳，拍得像，角色不崩脸。',
  description:
    '在同一张书桌上完成长篇连载、四层小说记忆、人物多图视觉定妆、原文拆镜生首帧与视频提示词编排，把文字顺滑推向可灵、即梦、Seedance、Runway 等 AI 视频生成工作流。',
  author: 'Nebula',
  year: new Date().getFullYear(),
  license: 'Apache-2.0',
  github: 'https://github.com/nebula',
  gitee: 'https://gitee.com/nebula',
} as const

export const navItems: NavItem[] = [
  { label: '首页', href: '/', icon: 'lucide:home', kind: 'route' },
  { label: '我的作品', href: '/works', icon: 'lucide:library', kind: 'route' },
  { label: '人物', href: '/characters', icon: 'lucide:users', kind: 'route' },
  { label: '视觉定妆', href: '/casting', icon: 'lucide:clapperboard', kind: 'route' },
  { label: '分镜台', href: '/storyboard', icon: 'lucide:film', kind: 'route' },
  { label: '剧集发行', href: '/episodes', icon: 'lucide:tv', kind: 'route' },
  { label: '设定库', href: '/lore', icon: 'lucide:book-marked', kind: 'route' },
  { label: '时间线', href: '/timeline', icon: 'lucide:clock-3', kind: 'route' },
  { label: '灵感', href: '/discover', icon: 'lucide:lightbulb', kind: 'route' },
  { label: '接入 MCP', href: '/mcp-guide', icon: 'lucide:plug-zap', kind: 'route' },
]

export const socialLinks = [
  { label: 'GitHub', href: product.github, icon: 'lucide:github' },
  { label: 'Gitee', href: product.gitee, icon: 'lucide:git-branch' },
]

/** 首页「小说到视频」四步制片流水线 */
export const videoPipelineSteps = [
  {
    step: '01',
    tag: '剧本与世界观',
    title: '写小说并沉淀设定记忆',
    desc: '在专注稿纸写卷章正文，同步维护人物关系图谱、故事时间线与四层记忆卡，确保长篇连载与短剧改编前后一致。',
    highlights: ['卷章正文', '人物关系 / 时间线', '伏笔与状态记忆'],
    route: '/works',
    actionLabel: '进入写作台',
    icon: 'lucide:pen-line',
  },
  {
    step: '02',
    tag: '防崩脸锚点',
    title: '生成一组多图视觉定妆',
    desc: '为每个角色、场景与关键道具建立定妆图组（正脸 / 侧脸 / 全身 / 场景全景），搭配全剧画风圣经与音色档案，锁死视觉一致性。',
    highlights: ['角色多视角锚点', '全剧画风圣经', 'AI 图生图延展'],
    route: '/casting',
    actionLabel: '打开视觉定妆',
    icon: 'lucide:clapperboard',
  },
  {
    step: '03',
    tag: '分镜与首帧',
    title: '原文拆镜并直出 9:16 首帧',
    desc: '对照小说段落一键转镜头，标定景别、运镜、对口型台词与音效；自动带入绑定定妆图做图生图首帧，支持多版本 Takes 抽卡入片。',
    highlights: ['小说段落对照拆镜', '绑定定妆 i2i 首帧', '多版 Takes 抽卡'],
    route: '/storyboard',
    actionLabel: '进入分镜台',
    icon: 'lucide:film',
  },
  {
    step: '04',
    tag: '视频生成 & 发行',
    title: '导出视频提示词、预演与发行',
    desc: '按集做有声动态预演校验节奏与张力曲线，一键导出适配可灵、即梦、Seedance、Runway 的分镜提示词包，并管理多平台剧集排期。',
    highlights: ['动态预演 Animatic', '生视频 Prompt 清单', '红果 / 抖音多平台发行'],
    route: '/episodes',
    actionLabel: '查看剧集发行',
    icon: 'lucide:video',
  },
] as const

export const compatibleVideoTools = [
  '可灵 Kling',
  '即梦 Jimeng',
  'Seedance',
  'Runway Gen',
  'Vidu',
  'Claude Code / Codex MCP',
] as const

/** 首页核心能力一览（覆盖长篇写作与 AI 短剧视频辅助全链路）。 */
export const features = [
  {
    icon: 'lucide:clapperboard',
    title: '一组多图定妆，锁定生视频角色不崩脸',
    desc: '围绕人物、场景与核心道具沉淀正脸、全身与特写多张参考图，配合全剧画风圣经和角色音色档案，为下游图生视频提供稳定锚点。',
  },
  {
    icon: 'lucide:film',
    title: '小说原文对照拆镜 & 9:16 首帧生图',
    desc: '在分镜台直接勾选小说段落转为镜头，细化景别、机位、运镜、台词与音效；调用站内 AI 生图自动携带定妆主图，生成风格统一的分镜首帧。',
  },
  {
    icon: 'lucide:video',
    title: '有声动态预演与生视频提示词导出',
    desc: '生成视频前先用动态预演校验每集前 3 秒钩子、张力曲线与字幕时长，再一键打包导出可直接投喂可灵、即梦、Runway、Vidu 的分镜提示词包。',
  },
  {
    icon: 'lucide:tv',
    title: '剧集排期、竖版封面与多平台发行',
    desc: '以单集为单位追踪剧本、分镜、生图到成片进度，内置 9:16 竖版封面工坊与红果、抖音、快手、小程序等多平台排期和商业化卡点管理。',
  },
  {
    icon: 'lucide:brain-circuit',
    title: '专注写作与四层长篇小说记忆',
    desc: '卷章目录、三层防丢稿、设定库速查与人物关系图谱一体联动；自动提炼章节摘要、伏笔台账与实体状态，写到第三百章依然严丝合缝。',
  },
  {
    icon: 'lucide:plug-zap',
    title: '开放 MCP 协议，AI 编导自动接管全流程',
    desc: '提供免登录公开接入规范（/mcp-guide 与 /mcp.md）及 6 组 44 个标准工具，接入 Claude Code、Codex 或 Antigravity 后即可自动写稿、生定妆、拆镜出图。',
  },
]
