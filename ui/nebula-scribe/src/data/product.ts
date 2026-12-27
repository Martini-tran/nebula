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
  tagline: '安静、克制的长篇小说写作台：卷章有序，设定不散。',
  description:
    '把卷章目录、专注稿纸与人物设定收拢在同一张书桌，让长篇连载脉络清晰，不再前写后忘。',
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

/** 首页核心能力一览（只写真实已落地的写作功能）。 */
export const features = [
  {
    icon: 'lucide:list-tree',
    title: '卷章目录与重排',
    desc: '支持分卷与平铺两种结构，拖拽或快捷调整卷章顺序，每章梗概与字数一目了然。',
  },
  {
    icon: 'lucide:pen-line',
    title: '专注写作与排版',
    desc: '一键隐去侧栏进入专注模式，自由调节字号、行距与稿纸宽度，支持一键段落排版与章内查找替换。',
  },
  {
    icon: 'lucide:book-marked',
    title: '随手可查的设定库',
    desc: '按人物、地点、势力、道具与规则沉淀世界观；写作时右侧自动标出本章提及的设定，不必来回切页。',
  },
  {
    icon: 'lucide:shield-check',
    title: '三层防丢稿与节奏统计',
    desc: '停笔自动保存、本地草稿兜底与修订冲突保护，搭配今日字数目标进度，安心写好每一章。',
  },
]
