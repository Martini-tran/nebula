import type {
  EpisodeDistributionMeta,
  WorkDistributionConfig,
} from '../types/episode'

/**
 * 本地假数据：作品级短剧发行配置 & 单集多平台发布状态矩阵 + 示范竖版海报。
 */

const escapeXml = (s: string) =>
  s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')

export const buildEpisodePosterSvg = (opts: {
  epTag: string
  title: string
  subtitle: string
  palette: [string, string, string]
}): string => {
  const [a, b, accent] = opts.palette
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="360" height="640" viewBox="0 0 360 640">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="0.8" y2="1">
      <stop offset="0%" stop-color="${a}"/>
      <stop offset="100%" stop-color="${b}"/>
    </linearGradient>
    <radialGradient id="halo" cx="50%" cy="38%" r="48%">
      <stop offset="0%" stop-color="${accent}" stop-opacity="0.32"/>
      <stop offset="100%" stop-color="${accent}" stop-opacity="0"/>
    </radialGradient>
  </defs>
  <rect width="360" height="640" fill="url(#bg)"/>
  <rect width="360" height="640" fill="url(#halo)"/>
  <g stroke="#ffffff" stroke-opacity="0.06">
    <line x1="0" y1="200" x2="360" y2="200"/>
    <line x1="0" y1="420" x2="360" y2="420"/>
  </g>
  <rect x="20" y="20" width="320" height="600" rx="16" fill="none" stroke="${accent}" stroke-opacity="0.3" stroke-width="1.2"/>
  <text x="36" y="74" fill="${accent}" font-family="ui-monospace, monospace" font-size="13" font-weight="700" letter-spacing="2">${escapeXml(opts.epTag)}</text>
  <circle cx="180" cy="248" r="66" fill="${accent}" fill-opacity="0.16" stroke="${accent}" stroke-opacity="0.48" stroke-width="1.8"/>
  <path d="M132 360 C136 290 224 290 228 360 Z" fill="${accent}" fill-opacity="0.22" stroke="${accent}" stroke-opacity="0.55" stroke-width="1.6"/>
  <text x="36" y="454" fill="#f8fafc" font-family="Georgia, serif" font-size="30" font-weight="800">${escapeXml(opts.title)}</text>
  <text x="36" y="486" fill="#cbd5e1" font-family="system-ui, sans-serif" font-size="14">${escapeXml(opts.subtitle)}</text>
</svg>`
  return `data:image/svg+xml;charset=UTF-8,${encodeURIComponent(svg)}`
}

export const mockWorkDistributionDefault: WorkDistributionConfig = {
  workId: 1,
  enabledPlatforms: ['hongguo', 'douyin', 'wechat_channels', 'bilibili'],
  monetizationModel: 'freemium_paywall',
  freeEpisodeLimit: 10,
  filingNumber: '（京）网微剧备字〔2026〕第 0148 号（示例）',
  promoTagline: '一座每晚少敲一记更鼓的城，一把三年前被齐口截断的刀。',
  defaultHashtags: ['#断刀记', '#古装悬疑短剧', '#中式志怪', '#AI短剧'],
  plannedTotalEpisodes: 24,
  updateTime: '2026-08-12 15:00:00',
}

export const mockEpisodeMetaList: EpisodeDistributionMeta[] = [
  {
    episodeId: 'ep-1',
    workId: 1,
    stage: 'published',
    accessType: 'free',
    plannedReleaseDate: '2026-08-15',
    coverUrl: buildEpisodePosterSvg({
      epTag: 'EP 01 · 断刀记',
      title: '子时漏更',
      subtitle: '十七天没响过的第三声更鼓',
      palette: ['#0f172a', '#1e1b4b', '#818cf8'],
    }),
    coverTitle: '子时漏更 · 被吃掉的时辰',
    producerNote: '首集引流核心，已确认前 4 秒雨夜孤灯钩子与集尾回眸卡点。',
    updateTime: '2026-08-15 18:00:00',
    releases: [
      {
        platform: 'hongguo',
        status: 'published',
        customTitle: '子时少敲一记更鼓，全城竟无人记得失踪的那个时辰！',
        hashtags: ['#断刀记', '#古装悬疑短剧', '#高能开局'],
        publishAt: '2026-08-15 18:00',
        publishUrl: 'https://novelquickapp.com/drama/demo-ep1',
        reviewNote: '审核一次通过，进入新剧冷启推荐池',
        views: 128400,
        completionRate: 58.6,
        updateTime: '2026-08-15 18:00:00',
      },
      {
        platform: 'douyin',
        status: 'published',
        customTitle: '为什么城北鼓楼每晚只敲两声？断刀捕快雨夜蹲守真相',
        hashtags: ['#断刀记', '#悬疑短剧', '#AI漫剧', '#反转'],
        publishAt: '2026-08-15 18:30',
        publishUrl: 'https://www.douyin.com/video/demo-ep1',
        reviewNote: '前 3 秒留存 74%，可追加小额投流测试',
        views: 86200,
        completionRate: 51.2,
        updateTime: '2026-08-15 18:30:00',
      },
      {
        platform: 'wechat_channels',
        status: 'reviewing',
        customTitle: '第1集｜子时漏更：每晚被吃掉的一个时辰',
        hashtags: ['#古装悬疑', '#微短剧'],
        publishAt: '2026-08-16 12:00',
        reviewNote: '已提交备案号与成片，等待微短剧机审',
        updateTime: '2026-08-15 19:00:00',
      },
      {
        platform: 'bilibili',
        status: 'scheduled',
        customTitle: '【AI古装悬疑短剧】断刀记 EP01：十七天没响过的第三声更鼓',
        hashtags: ['#AI短剧', '#古风悬疑', '#中式克苏鲁'],
        publishAt: '2026-08-16 20:00',
        reviewNote: '定时周六晚黄金档上线，封面已替换为竖版海报',
        updateTime: '2026-08-15 19:10:00',
      },
    ],
  },
  {
    episodeId: 'ep-2',
    workId: 1,
    stage: 'producing',
    accessType: 'free',
    plannedReleaseDate: '2026-08-17',
    coverUrl: buildEpisodePosterSvg({
      epTag: 'EP 02 · 断刀记',
      title: '三年前的断刀',
      subtitle: '齐口截断的残刃藏着谁的名字',
      palette: ['#18181b', '#2e1065', '#c084fc'],
    }),
    coverTitle: '三年前的断刀 · 齐口刻痕',
    producerNote: '断刀回溯夜戏，重点保持「雨夜探案 · 蓑衣战损」组一致性。',
    updateTime: '2026-08-15 20:00:00',
    releases: [
      {
        platform: 'hongguo',
        status: 'scheduled',
        publishAt: '2026-08-17 18:00',
        reviewNote: '预告切片内测完播率 46.8%，正片定稿后替换',
        views: 34500,
        completionRate: 46.8,
      },
      {
        platform: 'douyin',
        status: 'rejected',
        customTitle: '三年前那场灭门案，谁一刀齐口截断了他的佩刀？',
        reviewNote: '预告切片因第 2 秒暗部过黑被提示画质偏暗，需在分镜 S02 补暖光轮廓',
        views: 19200,
        completionRate: 39.4,
      },
      {
        platform: 'wechat_channels',
        status: 'unscheduled',
      },
      {
        platform: 'bilibili',
        status: 'unscheduled',
      },
    ],
  },
  {
    episodeId: 'ep-3',
    workId: 1,
    stage: 'storyboarding',
    accessType: 'free',
    plannedReleaseDate: '2026-08-19',
    coverUrl: buildEpisodePosterSvg({
      epTag: 'EP 03 · 断刀记',
      title: '空屋里的灯',
      subtitle: '茶水尚温，门却从里面反闩',
      palette: ['#1c1917', '#451a03', '#fbbf24'],
    }),
    coverTitle: '空屋里的灯 · 无名信',
    producerNote: '改编自第三章「空屋里的灯」，待从原文划段补齐进屋探查分镜。',
    updateTime: '2026-08-15 20:30:00',
    releases: [
      { platform: 'hongguo', status: 'unscheduled' },
      { platform: 'douyin', status: 'unscheduled' },
      { platform: 'wechat_channels', status: 'unscheduled' },
      { platform: 'bilibili', status: 'unscheduled' },
    ],
  },
]
