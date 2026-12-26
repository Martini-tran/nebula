import type {
  CharacterImageGroup,
  CharacterVoiceProfile,
  ShotRole,
  WorkStyleBible,
} from '../types/casting'
import { SHOT_ROLE_LABEL } from '../types/casting'

/**
 * 本地假数据：人物 / 场景 / 道具定妆图集 + 全剧画风圣经 + 角色音色卡。
 *
 * 使用离线可用的矢量定妆板 SVG Data URI，确保无网络、无图床防盗链时也能稳定渲染，
 * 用户可随时通过「批量上传」替换或补充真实图片。
 */

interface PlateSpec {
  charName: string
  groupTitle: string
  role: ShotRole
  code: string
  caption: string
  palette: [string, string, string]
  silhouette: 'portrait' | 'turnaround' | 'full' | 'profile' | 'action' | 'architecture' | 'prop'
}

const escapeXml = (text: string) =>
  text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')

const silhouetteMarkup = (kind: PlateSpec['silhouette'], accent: string) => {
  switch (kind) {
    case 'turnaround':
      return `
        <g opacity="0.9">
          <g transform="translate(88,165)">
            <circle cx="0" cy="-34" r="18" fill="${accent}" fill-opacity="0.34" stroke="${accent}" stroke-width="2"/>
            <path d="M-24 22 C-24 -6 24 -6 24 22 L18 118 L-18 118 Z" fill="${accent}" fill-opacity="0.22" stroke="${accent}" stroke-width="2"/>
            <text x="0" y="144" text-anchor="middle" fill="#e2e8f0" font-size="13" opacity="0.72">正面</text>
          </g>
          <g transform="translate(180,165)">
            <circle cx="0" cy="-34" r="18" fill="${accent}" fill-opacity="0.44" stroke="${accent}" stroke-width="2"/>
            <path d="M-16 22 C-16 -6 18 -6 18 22 L14 118 L-14 118 Z" fill="${accent}" fill-opacity="0.28" stroke="${accent}" stroke-width="2"/>
            <text x="0" y="144" text-anchor="middle" fill="#e2e8f0" font-size="13" opacity="0.72">侧面</text>
          </g>
          <g transform="translate(272,165)">
            <circle cx="0" cy="-34" r="18" fill="${accent}" fill-opacity="0.26" stroke="${accent}" stroke-width="2"/>
            <path d="M-24 22 C-24 -6 24 -6 24 22 L18 118 L-18 118 Z" fill="${accent}" fill-opacity="0.18" stroke="${accent}" stroke-width="2"/>
            <text x="0" y="144" text-anchor="middle" fill="#e2e8f0" font-size="13" opacity="0.72">背面</text>
          </g>
        </g>`
    case 'full':
      return `
        <g transform="translate(180,188)" opacity="0.92">
          <circle cx="0" cy="-64" r="24" fill="${accent}" fill-opacity="0.32" stroke="${accent}" stroke-width="2.2"/>
          <path d="M-38 -14 C-38 -36 38 -36 38 -14 L28 112 L-28 112 Z" fill="${accent}" fill-opacity="0.24" stroke="${accent}" stroke-width="2.2"/>
          <line x1="-88" y1="-88" x2="88" y2="-88" stroke="${accent}" stroke-dasharray="4 5" opacity="0.45"/>
          <line x1="-88" y1="112" x2="88" y2="112" stroke="${accent}" stroke-dasharray="4 5" opacity="0.45"/>
        </g>`
    case 'profile':
      return `
        <g transform="translate(180,210)" opacity="0.92">
          <circle cx="-6" cy="-42" r="44" fill="${accent}" fill-opacity="0.25" stroke="${accent}" stroke-width="2.2"/>
          <path d="M28 -44 L44 -28 L30 -16" fill="none" stroke="${accent}" stroke-width="2.5" stroke-linecap="round"/>
          <path d="M-64 96 C-62 32 62 32 64 96 Z" fill="${accent}" fill-opacity="0.22" stroke="${accent}" stroke-width="2.2"/>
        </g>`
    case 'action':
      return `
        <g transform="translate(180,208)" opacity="0.92">
          <line x1="-98" y1="54" x2="96" y2="-66" stroke="${accent}" stroke-width="3" stroke-linecap="round" opacity="0.72"/>
          <circle cx="-10" cy="-42" r="26" fill="${accent}" fill-opacity="0.34" stroke="${accent}" stroke-width="2.2"/>
          <path d="M-56 84 L-18 -8 L38 -2 L64 84 Z" fill="${accent}" fill-opacity="0.22" stroke="${accent}" stroke-width="2.2"/>
        </g>`
    case 'architecture':
      return `
        <g transform="translate(180,224)" opacity="0.92">
          <path d="M-112 72 L112 72" stroke="${accent}" stroke-width="2" opacity="0.6"/>
          <path d="M-86 72 L-72 -18 L72 -18 L86 72 Z" fill="${accent}" fill-opacity="0.18" stroke="${accent}" stroke-width="2"/>
          <path d="M-98 -18 L0 -76 L98 -18 Z" fill="${accent}" fill-opacity="0.26" stroke="${accent}" stroke-width="2"/>
          <path d="M-64 -68 L0 -116 L64 -68 Z" fill="${accent}" fill-opacity="0.22" stroke="${accent}" stroke-width="1.8"/>
          <circle cx="0" cy="-42" r="10" fill="${accent}" fill-opacity="0.65"/>
        </g>`
    case 'prop':
      return `
        <g transform="translate(180,205)" opacity="0.94">
          <path d="M-88 54 L36 -56 L58 -36 L-64 74 Z" fill="${accent}" fill-opacity="0.28" stroke="${accent}" stroke-width="2.2"/>
          <line x1="36" y1="-56" x2="66" y2="-28" stroke="#f8fafc" stroke-width="2.5" stroke-dasharray="4 3"/>
          <rect x="-108" y="64" width="44" height="16" rx="4" transform="rotate(-42 -86 72)" fill="${accent}" fill-opacity="0.45" stroke="${accent}" stroke-width="1.8"/>
          <circle cx="48" cy="-42" r="28" fill="none" stroke="${accent}" stroke-dasharray="4 4" opacity="0.55"/>
        </g>`
    default:
      return `
        <g transform="translate(180,206)" opacity="0.95">
          <circle cx="0" cy="-36" r="46" fill="${accent}" fill-opacity="0.28" stroke="${accent}" stroke-width="2.2"/>
          <path d="M-74 96 C-72 24 72 24 74 96 Z" fill="${accent}" fill-opacity="0.22" stroke="${accent}" stroke-width="2.2"/>
          <rect x="-66" y="-92" width="132" height="118" rx="12" fill="none" stroke="${accent}" stroke-dasharray="5 5" opacity="0.5"/>
        </g>`
  }
}

export const buildMockPlateSvg = (spec: PlateSpec): string => {
  const [bgA, bgB, accent] = spec.palette
  const roleLabel = SHOT_ROLE_LABEL[spec.role]
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="360" height="480" viewBox="0 0 360 480">
  <defs>
    <linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="${bgA}"/>
      <stop offset="100%" stop-color="${bgB}"/>
    </linearGradient>
    <radialGradient id="glow" cx="50%" cy="38%" r="55%">
      <stop offset="0%" stop-color="${accent}" stop-opacity="0.24"/>
      <stop offset="100%" stop-color="${accent}" stop-opacity="0"/>
    </radialGradient>
  </defs>
  <rect width="360" height="480" fill="url(#g)"/>
  <rect width="360" height="480" fill="url(#glow)"/>
  <g stroke="#ffffff" stroke-opacity="0.06" stroke-width="1">
    <line x1="120" y1="0" x2="120" y2="480"/>
    <line x1="240" y1="0" x2="240" y2="480"/>
    <line x1="0" y1="160" x2="360" y2="160"/>
    <line x1="0" y1="320" x2="360" y2="320"/>
  </g>
  <rect x="18" y="18" width="324" height="444" rx="14" fill="none" stroke="${accent}" stroke-opacity="0.32" stroke-width="1.2"/>
  <text x="34" y="48" fill="${accent}" font-family="ui-monospace, SFMono-Regular, monospace" font-size="12" letter-spacing="1.6">${escapeXml(spec.code)}</text>
  <text x="326" y="48" text-anchor="end" fill="#e2e8f0" fill-opacity="0.72" font-family="system-ui, sans-serif" font-size="12">${escapeXml(roleLabel)}</text>
  ${silhouetteMarkup(spec.silhouette, accent)}
  <g transform="translate(34, 386)">
    <text x="0" y="0" fill="#f8fafc" font-family="Georgia, serif" font-size="24" font-weight="700">${escapeXml(spec.charName)}</text>
    <text x="0" y="24" fill="#cbd5e1" font-family="system-ui, sans-serif" font-size="13">${escapeXml(spec.groupTitle)}</text>
    <text x="0" y="46" fill="#94a3b8" font-family="system-ui, sans-serif" font-size="12">${escapeXml(spec.caption)}</text>
  </g>
</svg>`
  return `data:image/svg+xml;charset=UTF-8,${encodeURIComponent(svg)}`
}

const PALETTE_SHEN: [string, string, string] = ['#111827', '#1e293b', '#818cf8']
const PALETTE_SHEN_NIGHT: [string, string, string] = ['#0c1220', '#182235', '#38bdf8']
const PALETTE_LIU: [string, string, string] = ['#22131a', '#3b1d26', '#fb7185']
const PALETTE_GENG: [string, string, string] = ['#1c1917', '#292524', '#fbbf24']
const PALETTE_TOWER: [string, string, string] = ['#0f172a', '#1e293b', '#2dd4bf']
const PALETTE_BLADE: [string, string, string] = ['#18181b', '#27272a', '#c084fc']

export const mockCastingGroups: CharacterImageGroup[] = [
  {
    id: 'grp-shen-default',
    workId: 1,
    characterId: 1,
    name: '常服定妆 · 城南捕快',
    description: '深靛青旧捕快袍，腰配断刃木鞘，左手虎口可见一道旧疤；用于全剧日常探案镜头。',
    episodeScope: '第 1–18 集',
    style: 'cinematic_ancient',
    aspectRatio: '9:16',
    visualPrompt:
      'Chinese male detective in his early 30s, lean and tall, sharp tired eyes, dark indigo worn constable robe, broken blade in scabbard at waist, faint scar on left hand web, cinematic natural rainy dusk lighting, 35mm film grain, realistic costume texture',
    negativePrompt: 'anime, oversaturated, modern clothes, extra fingers, smooth plastic skin, watermark',
    isDefault: true,
    status: 'locked',
    updateTime: '2026-08-12 10:20:00',
    images: [
      {
        id: 'img-shen-1',
        url: buildMockPlateSvg({
          charName: '沈砚',
          groupTitle: '常服定妆 · 城南捕快',
          role: 'front',
          code: 'REF-01 / ANCHOR',
          caption: '面部主参考 · 冷峻平视 · 阴天漫反射光',
          palette: PALETTE_SHEN,
          silhouette: 'portrait',
        }),
        role: 'front',
        label: '正面面部锁定',
        note: '生视频首帧/脸部 ID 锁定主图，平视中焦镜头',
        isPrimary: true,
        sortOrder: 1000,
        fileName: 'shenyan_front_anchor.svg',
        createTime: '2026-08-12 09:00:00',
      },
      {
        id: 'img-shen-2',
        url: buildMockPlateSvg({
          charName: '沈砚',
          groupTitle: '常服定妆 · 城南捕快',
          role: 'turnaround',
          code: 'REF-02 / SHEET',
          caption: '正 / 侧 / 背 三视图 · 靛青差服与断刀鞘位置',
          palette: PALETTE_SHEN,
          silhouette: 'turnaround',
        }),
        role: 'turnaround',
        label: '标准三视图',
        note: '用于转身与走位镜头，保持衣摆和断刀位置一致',
        isPrimary: false,
        sortOrder: 2000,
        fileName: 'shenyan_turnaround.svg',
        createTime: '2026-08-12 09:15:00',
      },
      {
        id: 'img-shen-3',
        url: buildMockPlateSvg({
          charName: '沈砚',
          groupTitle: '常服定妆 · 城南捕快',
          role: 'full_body',
          code: 'REF-03 / COSTUME',
          caption: '全身比例 · 瘦高身形 · 湿泥旧靴',
          palette: PALETTE_SHEN,
          silhouette: 'full',
        }),
        role: 'full_body',
        label: '全身定妆照',
        note: '远景与街道行走镜头全身参考',
        isPrimary: false,
        sortOrder: 3000,
        fileName: 'shenyan_fullbody.svg',
        createTime: '2026-08-12 09:30:00',
      },
      {
        id: 'img-shen-4',
        url: buildMockPlateSvg({
          charName: '沈砚',
          groupTitle: '常服定妆 · 城南捕快',
          role: 'profile',
          code: 'REF-04 / ANGLE',
          caption: '45° 侧颜半身 · 审讯与对峙镜头参考',
          palette: PALETTE_SHEN,
          silhouette: 'profile',
        }),
        role: 'profile',
        label: '45° 侧颜半身',
        note: '双人对话过肩镜头侧面参考',
        isPrimary: false,
        sortOrder: 4000,
        fileName: 'shenyan_profile.svg',
        createTime: '2026-08-12 09:50:00',
      },
    ],
  },
  {
    id: 'grp-shen-rain',
    workId: 1,
    characterId: 1,
    name: '雨夜探案 · 蓑衣战损',
    description: '夜探鼓楼重场戏造型，竹编斗笠、湿透黑衣、左颊擦伤，暖冷对比提灯光影。',
    episodeScope: '第 6 集 / 第 14 集高潮',
    style: 'cyber_noir',
    aspectRatio: '9:16',
    visualPrompt:
      'Same Chinese male detective in rainstorm at night, wet dark cloak and bamboo hat, slight bruise on cheekbone, holding lantern, moody cold blue rain and warm amber lantern rim light, cinematic short drama frame',
    negativePrompt: 'sunny daylight, bright comedy tone, cartoon, clean dry clothes',
    isDefault: false,
    status: 'draft',
    updateTime: '2026-08-12 11:05:00',
    images: [
      {
        id: 'img-shen-rain-1',
        url: buildMockPlateSvg({
          charName: '沈砚',
          groupTitle: '雨夜探案 · 蓑衣战损',
          role: 'action',
          code: 'REF-01 / NIGHT',
          caption: '雨夜持灯拔断刀 · 鼓楼台阶仰拍',
          palette: PALETTE_SHEN_NIGHT,
          silhouette: 'action',
        }),
        role: 'action',
        label: '雨夜持灯剧照',
        note: '夜戏打光与雨水反光氛围参考',
        isPrimary: true,
        sortOrder: 1000,
        fileName: 'shenyan_night_action.svg',
        createTime: '2026-08-12 10:50:00',
      },
      {
        id: 'img-shen-rain-2',
        url: buildMockPlateSvg({
          charName: '沈砚',
          groupTitle: '雨夜探案 · 蓑衣战损',
          role: 'front',
          code: 'REF-02 / FACE',
          caption: '战损正面特写 · 雨滴与左颊擦伤',
          palette: PALETTE_SHEN_NIGHT,
          silhouette: 'portrait',
        }),
        role: 'front',
        label: '战损特写参考',
        note: '保持与常服主参考图同一脸型',
        isPrimary: false,
        sortOrder: 2000,
        fileName: 'shenyan_night_closeup.svg',
        createTime: '2026-08-12 11:00:00',
      },
    ],
  },
  {
    id: 'grp-liu-default',
    workId: 1,
    characterId: 2,
    name: '西市掌柜 · 绯衣常服',
    description: '暗绯色交领袄裙、素银步摇，眼波含笑却藏锋芒，酒肆暖灯质感。',
    episodeScope: '第 1–20 集',
    style: 'cinematic_ancient',
    aspectRatio: '9:16',
    visualPrompt:
      'Chinese woman tavern owner in her late 20s, poised and enigmatic, muted crimson silk traditional dress with silver hairpin, warm lantern bokeh in wooden tavern, cinematic shallow depth of field, realistic film portrait',
    negativePrompt: 'modern makeup, neon lights, anime, blurry face, distorted hands',
    isDefault: true,
    status: 'locked',
    updateTime: '2026-08-11 19:40:00',
    images: [
      {
        id: 'img-liu-1',
        url: buildMockPlateSvg({
          charName: '柳三娘',
          groupTitle: '西市掌柜 · 绯衣常服',
          role: 'front',
          code: 'REF-01 / ANCHOR',
          caption: '正面特写 · 银簪与暖灯眼神光',
          palette: PALETTE_LIU,
          silhouette: 'portrait',
        }),
        role: 'front',
        label: '正面定妆主图',
        note: '酒肆对白特写脸部锚点',
        isPrimary: true,
        sortOrder: 1000,
        fileName: 'liusanniang_front.svg',
        createTime: '2026-08-11 19:00:00',
      },
      {
        id: 'img-liu-2',
        url: buildMockPlateSvg({
          charName: '柳三娘',
          groupTitle: '西市掌柜 · 绯衣常服',
          role: 'full_body',
          code: 'REF-02 / COSTUME',
          caption: '全身造型 · 暗绯交领与腰间酒牌',
          palette: PALETTE_LIU,
          silhouette: 'full',
        }),
        role: 'full_body',
        label: '全身服化道',
        note: '中全景走动与斟酒镜头参考',
        isPrimary: false,
        sortOrder: 2000,
        fileName: 'liusanniang_full.svg',
        createTime: '2026-08-11 19:20:00',
      },
      {
        id: 'img-liu-3',
        url: buildMockPlateSvg({
          charName: '柳三娘',
          groupTitle: '西市掌柜 · 绯衣常服',
          role: 'expression',
          code: 'REF-03 / MOOD',
          caption: '神态组 · 微笑试探 / 收笑警觉',
          palette: PALETTE_LIU,
          silhouette: 'profile',
        }),
        role: 'expression',
        label: '双神态参考',
        note: '情绪反转特写镜头参考',
        isPrimary: false,
        sortOrder: 3000,
        fileName: 'liusanniang_mood.svg',
        createTime: '2026-08-11 19:35:00',
      },
    ],
  },
  {
    id: 'grp-geng-draft',
    workId: 1,
    characterId: 7,
    name: '鼓楼守夜 · 灰布短褐',
    description: '六十余岁佝偻老者，袖口沾灰白尘墨，手持铜锣与旧木槌。',
    episodeScope: '第 2–15 集',
    style: 'cinematic_ancient',
    aspectRatio: '9:16',
    visualPrompt:
      'Elderly Chinese night watchman in his 60s, weathered wrinkled face, coarse ash-grey cloth tunic with faint ink dust on cuff, holding wooden mallet in dim wooden drum tower, realistic film photography',
    negativePrompt: 'young face, clean luxury robes, cartoon, bright studio background',
    isDefault: true,
    status: 'draft',
    updateTime: '2026-08-11 16:10:00',
    images: [
      {
        id: 'img-geng-1',
        url: buildMockPlateSvg({
          charName: '老更夫',
          groupTitle: '鼓楼守夜 · 灰布短褐',
          role: 'front',
          code: 'REF-01 / ANCHOR',
          caption: '正面特写 · 皱纹质感与浑浊目光',
          palette: PALETTE_GENG,
          silhouette: 'portrait',
        }),
        role: 'front',
        label: '正面草稿图',
        note: '待补三视图与全身定妆',
        isPrimary: true,
        sortOrder: 1000,
        fileName: 'gengfu_front.svg',
        createTime: '2026-08-11 16:05:00',
      },
    ],
  },
  // ── 场景定妆：鼓楼（lore id=3） ──
  {
    id: 'grp-loc-tower-rain',
    workId: 1,
    characterId: 3,
    name: '鼓楼 · 子时雨夜',
    description: '七层宋明风暗木飞檐鼓楼，青石长街雨雾反光，顶层微弱残烛与积尘。',
    episodeScope: '第 1 集 / 第 6 集',
    style: 'cinematic_ancient',
    aspectRatio: '9:16',
    visualPrompt:
      'Seven-story ancient Chinese wooden drum tower in heavy midnight rain, wet bluestone street reflections, cold slate blue mist and lone warm paper lantern glow at eaves, atmospheric historical noir cinematography',
    negativePrompt: 'modern buildings, streetlights, neon signs, sunny sky, western castle',
    isDefault: true,
    status: 'locked',
    updateTime: '2026-08-12 08:40:00',
    images: [
      {
        id: 'img-tower-1',
        url: buildMockPlateSvg({
          charName: '鼓楼',
          groupTitle: '鼓楼 · 子时雨夜',
          role: 'establishing',
          code: 'LOC-01 / WIDE',
          caption: '七层鼓楼雨夜仰拍全景 · 青石板湿光',
          palette: PALETTE_TOWER,
          silhouette: 'architecture',
        }),
        role: 'establishing',
        label: '雨夜外部全景',
        note: '开场建立空间坐标与压迫感',
        isPrimary: true,
        sortOrder: 1000,
        fileName: 'gulou_night_wide.svg',
        createTime: '2026-08-12 08:30:00',
      },
      {
        id: 'img-tower-2',
        url: buildMockPlateSvg({
          charName: '鼓楼',
          groupTitle: '鼓楼 · 子时雨夜',
          role: 'lighting',
          code: 'LOC-02 / LIGHT',
          caption: '檐下灯笼暖光 × 冷雨轮廓光基准',
          palette: PALETTE_TOWER,
          silhouette: 'architecture',
        }),
        role: 'lighting',
        label: '雨夜布光参考',
        note: '统一本场景所有镜头的冷暖光比',
        isPrimary: false,
        sortOrder: 2000,
        fileName: 'gulou_night_light.svg',
        createTime: '2026-08-12 08:35:00',
      },
    ],
  },
  // ── 道具定妆：断刀（lore id=5） ──
  {
    id: 'grp-item-blade-default',
    workId: 1,
    characterId: 5,
    name: '断刀 · 齐口残刃',
    description: '半截旧制佩刀，断口异常平整并藏极细漏更司刻痕，缠旧麻布刀柄。',
    episodeScope: '全剧核心道具',
    style: 'cinematic_ancient',
    aspectRatio: '9:16',
    visualPrompt:
      'Ancient Chinese broken sabre blade with unnaturally flat clean cut edge, microscopic engraved tally marks near fracture, worn hemp-wrapped hilt, rain droplets reflecting cold steel light, macro film close-up',
    negativePrompt: 'fantasy glowing sword, rusty jagged break, plastic prop, anime',
    isDefault: true,
    status: 'locked',
    updateTime: '2026-08-12 09:10:00',
    images: [
      {
        id: 'img-blade-1',
        url: buildMockPlateSvg({
          charName: '断刀',
          groupTitle: '断刀 · 齐口残刃',
          role: 'front',
          code: 'PROP-01 / HERO',
          caption: '整刀比例与旧木鞘 · 断口位于刀身三分之二处',
          palette: PALETTE_BLADE,
          silhouette: 'prop',
        }),
        role: 'front',
        label: '断刀整体定妆',
        note: '确保沈砚按刀与拔刀镜头中刀身比例一致',
        isPrimary: true,
        sortOrder: 1000,
        fileName: 'duandao_hero.svg',
        createTime: '2026-08-12 09:05:00',
      },
      {
        id: 'img-blade-2',
        url: buildMockPlateSvg({
          charName: '断刀',
          groupTitle: '断刀 · 齐口残刃',
          role: 'detail',
          code: 'PROP-02 / MACRO',
          caption: '齐平断口与漏更司细微刻痕微距特写',
          palette: PALETTE_BLADE,
          silhouette: 'prop',
        }),
        role: 'detail',
        label: '断口刻痕特写',
        note: '伏笔特写镜头专用参考',
        isPrimary: false,
        sortOrder: 2000,
        fileName: 'duandao_macro.svg',
        createTime: '2026-08-12 09:08:00',
      },
    ],
  },
]

export const mockStyleBibleDefault: WorkStyleBible = {
  workId: 1,
  style: 'cinematic_ancient',
  aspectRatio: '9:16',
  paletteNote: '青灰湿冷雨夜主调 + 暖琥珀灯笼点光，克制低饱和，保留暗部层次',
  cameraLanguage: '35mm 电影镜头感，浅景深微颗粒，稳重推拉运镜，少花哨特效',
  stylePrompt:
    'cinematic Chinese historical suspense short drama, 35mm film grain, moody slate blue rain atmosphere with warm amber lantern rim lighting, realistic costume fabric and skin texture, shallow depth of field, vertical 9:16 framing',
  negativePrompt:
    'anime, 3d cgi render, plastic skin, oversaturated neon, modern clothes, watermark, subtitle text, extra fingers, distorted face',
  updateTime: '2026-08-12 10:00:00',
}

export const mockCharacterVoices: CharacterVoiceProfile[] = [
  {
    workId: 1,
    characterId: 1,
    voiceTone: '低沉克制青年男声，略带倦意与颗粒感',
    speakingRate: 4.2,
    emotionStyle: '极度冷静，情绪压在喉底，句尾收得干脆',
    ttsVoiceId: 'zh_male_shenyan_noir_v1',
    sampleNote: '对白字少停顿重，适合慢半拍回应',
    updateTime: '2026-08-12 10:15:00',
  },
  {
    workId: 1,
    characterId: 2,
    voiceTone: '清亮微哑御姐音，带半分漫不经心的笑意',
    speakingRate: 4.6,
    emotionStyle: '表面慵懒试探，关键句骤然压低',
    ttsVoiceId: 'zh_female_sanniang_warm_v2',
    sampleNote: '尾音上挑，在静默雨声里显得格外清晰',
    updateTime: '2026-08-12 10:18:00',
  },
  {
    workId: 1,
    characterId: 7,
    voiceTone: '苍老干涩烟嗓，气息偏短',
    speakingRate: 3.6,
    emotionStyle: '唯唯诺诺中藏着异样笃定',
    ttsVoiceId: 'zh_elder_gengfu_v1',
    sampleNote: '可搭配微弱咳嗽与环境更鼓回声',
    updateTime: '2026-08-12 10:20:00',
  },
]
