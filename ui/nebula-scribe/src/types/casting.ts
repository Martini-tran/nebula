import type { EntityId } from './work'

/**
 * 短剧视频生成专用：视觉定妆资产库（人物 / 场景 / 道具）+ 全剧画风圣经 + 角色音色卡。
 *
 * - 角色 / 场景 / 道具均可维护多个造型/时段分组（CharacterImageGroup）
 * - 每组包含「一组多张」不同视角/光线的参考图（CharacterImageItem）及一致性提示词
 * - 全剧画风圣经（WorkStyleBible）为全部分镜提供统一视觉基调，避免跨镜画风漂移
 * - 角色音色卡（CharacterVoiceProfile）为分镜台提供声线标注、语速基准与 TTS 音色映射
 */

/** 支持定妆的视觉资产类型（对齐 LoreKind 子集） */
export type CastingAssetKind = 'character' | 'location' | 'item'

export const CASTING_ASSET_KIND_LABEL: Record<CastingAssetKind, string> = {
  character: '人物定妆',
  location: '场景定妆',
  item: '道具定妆',
}

/** 参考图镜头/视角类型 */
export type ShotRole =
  | 'front'
  | 'turnaround'
  | 'full_body'
  | 'profile'
  | 'expression'
  | 'action'
  | 'establishing'
  | 'lighting'
  | 'detail'
  | 'other'

export const SHOT_ROLE_LABEL: Record<ShotRole, string> = {
  front: '正面特写',
  turnaround: '三视图',
  full_body: '全身定妆',
  profile: '侧颜 / 半身',
  expression: '神态表情',
  action: '动作 / 剧照',
  establishing: '空间全景',
  lighting: '时间 / 光影',
  detail: '局部 / 纹样',
  other: '其他参考',
}

export const SHOT_ROLE_HINT: Record<ShotRole, string> = {
  front: '锁定面部五官与妆造，建议清晰正脸',
  turnaround: '正/侧/背三视图，稳定体型与服饰结构',
  full_body: '展示完整服装、配饰与身材比例',
  profile: '45° 或 90° 侧颜，减少转头镜头崩坏',
  expression: '喜怒哀乐或标志性微表情演艺参考',
  action: '打斗、持物或典型场景光影氛围',
  establishing: '建筑结构、机位朝向与空间布局基准',
  lighting: '雨夜/黄昏/暖灯等特定时段布光参考',
  detail: '关键道具断口、刻痕、材质纹理特写',
  other: '其他补充参考图',
}

/** 推荐作为短剧出片核心覆盖的视角（按资产类型区分） */
export const RECOMMENDED_SHOT_ROLES: ShotRole[] = ['front', 'turnaround', 'full_body', 'expression']

export const RECOMMENDED_SHOT_ROLES_BY_KIND: Record<CastingAssetKind, ShotRole[]> = {
  character: ['front', 'turnaround', 'full_body', 'expression'],
  location: ['establishing', 'lighting', 'detail', 'action'],
  item: ['front', 'detail', 'turnaround', 'lighting'],
}

/** 短剧目标画幅 */
export type DramaAspectRatio = '9:16' | '16:9' | '3:4' | '1:1'

export const ASPECT_RATIO_LABEL: Record<DramaAspectRatio, string> = {
  '9:16': '9:16 竖屏短剧',
  '16:9': '16:9 横屏影视',
  '3:4': '3:4 角色立绘',
  '1:1': '1:1 方形特写',
}

/** 短剧视觉画风 */
export type DramaVisualStyle =
  | 'cinematic_ancient'
  | 'cinematic_modern'
  | 'guofeng_anime'
  | 'cyber_noir'
  | 'cel_anime'
  | 'custom'

export const VISUAL_STYLE_LABEL: Record<DramaVisualStyle, string> = {
  cinematic_ancient: '古装影视写实',
  cinematic_modern: '现代短剧写实',
  guofeng_anime: '国风漫剧',
  cyber_noir: '悬疑胶片',
  cel_anime: '二次元番剧',
  custom: '自定义画风',
}

/** 定妆组状态 */
export type GroupStatus = 'draft' | 'locked'

export const GROUP_STATUS_LABEL: Record<GroupStatus, string> = {
  draft: '草稿 · 待补图',
  locked: '已定妆 · 可出片',
}

/** 组内单张参考图 */
export interface CharacterImageItem {
  id: string
  url: string
  role: ShotRole
  label?: string | null
  note?: string | null
  isPrimary?: boolean
  sortOrder: number
  fileName?: string | null
  width?: number | null
  height?: number | null
  createTime?: string | null
}

/** 视觉定妆图集组（一组多张；characterId 对应设定库条目 ID，可为人物/场景/道具） */
export interface CharacterImageGroup {
  id: string
  workId: EntityId
  characterId: EntityId
  /** 组名，例如：常服定妆 · 城南捕快 / 鼓楼 · 子时雨夜 */
  name: string
  /** 造型/服化道/空间光线说明 */
  description?: string | null
  /** 适用剧集/场次范围，如：第 1–12 集 */
  episodeScope?: string | null
  style: DramaVisualStyle
  aspectRatio: DramaAspectRatio
  /** 一致性外貌与服化道/场景提示词 */
  visualPrompt?: string | null
  /** 负向提示词 */
  negativePrompt?: string | null
  /** 是否作为该资产的默认生视频参考组 */
  isDefault?: boolean
  status: GroupStatus
  images: CharacterImageItem[]
  updateTime?: string | null
}

/** 创建/更新定妆组请求 */
export interface CharacterImageGroupSaveRequest {
  characterId: EntityId
  name: string
  description?: string
  episodeScope?: string
  style: DramaVisualStyle
  aspectRatio: DramaAspectRatio
  visualPrompt?: string
  negativePrompt?: string
  isDefault?: boolean
  status: GroupStatus
}

/** 批量添加图片项 */
export interface CharacterImageAddItem {
  url: string
  role: ShotRole
  label?: string
  note?: string
  isPrimary?: boolean
  fileName?: string
  width?: number
  height?: number
}

/** 更新单张图片元信息请求 */
export interface CharacterImageUpdateRequest {
  role?: ShotRole
  label?: string
  note?: string
  isPrimary?: boolean
}

/** 全剧画风圣经（Style Bible）：一部作品一份，供分镜台自动继承 */
export interface WorkStyleBible {
  workId: EntityId
  style: DramaVisualStyle
  aspectRatio: DramaAspectRatio
  /** 色彩与光影基调说明，如：青灰冷雨底色 + 暖橘灯笼轮廓光 */
  paletteNote?: string | null
  /** 镜头质感词，如：35mm 变形宽银幕质感、浅景深、自然胶片颗粒 */
  cameraLanguage?: string | null
  /** 全局拼接到每个镜头生视频 Prompt 的画风词缀 */
  stylePrompt?: string | null
  /** 全局负向排除词 */
  negativePrompt?: string | null
  updateTime?: string | null
}

/** 角色音色档案（Voice Casting）：供分镜台做口型/VO 标注与语速测算 */
export interface CharacterVoiceProfile {
  workId: EntityId
  characterId: EntityId
  /** 声线人设，如：低沉沙哑青年男声、略带疲惫感 */
  voiceTone: string
  /** 基准语速（字/秒），用于自动校验台词是否超过镜头时长，默认 4.5 */
  speakingRate: number
  /** 情绪表演基调，如：克制冷静、少起伏 */
  emotionStyle?: string | null
  /** 外部 TTS / 克隆音色 ID（如 ElevenLabs / FishAudio / 豆包音色名） */
  ttsVoiceId?: string | null
  /** 声音表演备注 */
  sampleNote?: string | null
  updateTime?: string | null
}
