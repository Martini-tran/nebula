import type { EntityId } from './work'

/** 3D 模型资产动态分类编码（由后端 scribe_model_category 动态配置） */
export type ModelAssetCategory = string

/** 支持上传与下载的 3D 模型文件格式 */
export type ModelFileFormat = 'glb' | 'fbx' | 'blend' | 'obj' | 'mtl' | 'stl' | 'zip' | 'other'

/** 作品使用该 3D 模型的方式 */
export type ModelUsageType = 'casting_ref' | 'storyboard_ref' | 'scene_asset' | 'manual'

export interface ModelAssetFile {
  id: string
  format: ModelFileFormat
  fileName: string
  /** 后端为 MinIO/OSS 永久直链；Mock 模式下可为 idb://<key> */
  fileUrl: string
  fileSize: number
  /** 是否作为当前资产的网页 3D 预览源（仅 format === 'glb' 时有效） */
  isPreview: boolean
  remark?: string
  createdAt: string
}

export interface ModelAssetUsage {
  id: string
  workId: EntityId
  workTitle: string
  usageType: ModelUsageType
  /** 例如关联的定妆组名称或分镜编号 */
  targetName?: string
  /** 若由 3D 预览截图产生引用，记录该截图地址 */
  snapshotUrl?: string
  remark?: string
  createdAt: string
}

/** 动态一级分类定义 */
export interface ModelCategoryDefinition {
  id?: number
  label: string
  value: ModelAssetCategory
  icon: string
  sortOrder?: number
  enabled?: boolean
}

/** 模型属性维度选项 */
export interface ModelFacetOption {
  label: string
  value: string
}

/** 动态筛选维度定义（用于列表多条件筛选与表单结构化录入） */
export interface ModelFacetDefinition {
  id?: number
  /** 维度唯一键，存入 asset.facets[key] */
  key: string
  label: string
  /** 适用的分类编码列表；为空数组表示所有分类通用 */
  categories: ModelAssetCategory[]
  options: ModelFacetOption[]
  sortOrder?: number
  enabled?: boolean
}

/** 动态分类与筛选维度完整 Schema */
export interface ModelSchema {
  categories: ModelCategoryDefinition[]
  facets: ModelFacetDefinition[]
}

export interface ModelCategorySavePayload {
  id?: number
  code: string
  label: string
  icon?: string
  sortOrder?: number
  enabled?: boolean
}

export interface ModelFacetSavePayload {
  id?: number
  key: string
  label: string
  categories: string[]
  options: ModelFacetOption[]
  sortOrder?: number
  enabled?: boolean
}

export interface ModelAsset {
  id: string
  name: string
  category: ModelAssetCategory
  /** 结构化多维度属性（如 gender / ageGroup / sceneStyle / artStyle / rigged 等） */
  facets?: Record<string, string>
  tags: string[]
  /** 备注与说明文字（无 .glb 预览文件时作为详情页核心展示内容） */
  description: string
  /** 来源说明，如 Blender 自建 / Mixamo / Sketchfab */
  source?: string
  coverUrl?: string
  /** 当前用于网页 3D 展示的 .glb 地址；为空则前端不启动 3D 引擎 */
  previewGlbUrl?: string
  files: ModelAssetFile[]
  usages: ModelAssetUsage[]
  createdAt: string
  updatedAt: string
}

export interface ModelAssetQuery {
  category?: ModelAssetCategory | 'all'
  /** 多条件筛选：维度键 -> 允许的值数组（同维度内 OR，跨维度间 AND） */
  facets?: Record<string, string[]>
  /** 文件格式筛选（多选 OR） */
  formats?: ModelFileFormat[]
  keyword?: string
  workId?: string
  onlyPreviewable?: boolean
}

export interface ModelAssetFileDraft {
  file: File
  format: ModelFileFormat
  remark?: string
}

export interface ModelAssetSavePayload {
  name: string
  category: ModelAssetCategory
  facets?: Record<string, string>
  tags: string[]
  description: string
  source?: string
  coverFile?: File | null
  coverUrl?: string
  files?: ModelAssetFileDraft[]
}

export interface ModelAssetUsageCreatePayload {
  workId: EntityId
  workTitle: string
  usageType: ModelUsageType
  targetName?: string
  snapshotUrl?: string
  remark?: string
}

export const MODEL_CATEGORY_OPTIONS: ModelCategoryDefinition[] = [
  { id: 1, label: '角色', value: 'character', icon: 'lucide:user-round', sortOrder: 10, enabled: true },
  { id: 2, label: '场景', value: 'scene', icon: 'lucide:building-2', sortOrder: 20, enabled: true },
  { id: 3, label: '道具', value: 'prop', icon: 'lucide:package', sortOrder: 30, enabled: true },
  { id: 4, label: '载具', value: 'vehicle', icon: 'lucide:car', sortOrder: 40, enabled: true },
  { id: 5, label: '动作', value: 'motion', icon: 'lucide:footprints', sortOrder: 50, enabled: true },
  { id: 6, label: '其他', value: 'other', icon: 'lucide:box', sortOrder: 60, enabled: true },
]

export const MODEL_CATEGORY_ICON_PRESETS: { label: string; value: string }[] = [
  { label: '人物', value: 'lucide:user-round' },
  { label: '建筑/场景', value: 'lucide:building-2' },
  { label: '道具/包裹', value: 'lucide:package' },
  { label: '载具/车辆', value: 'lucide:car' },
  { label: '动作/足迹', value: 'lucide:footprints' },
  { label: '自然/树木', value: 'lucide:trees' },
  { label: '武器/剑', value: 'lucide:swords' },
  { label: '特效/火花', value: 'lucide:sparkles' },
  { label: '通用立方体', value: 'lucide:box' },
]

/** 默认预置筛选维度（后端未初始化或 Mock 模式下的兜底配置） */
export const MODEL_FACET_DEFINITIONS: ModelFacetDefinition[] = [
  {
    id: 1,
    key: 'gender',
    label: '性别',
    categories: ['character'],
    sortOrder: 10,
    enabled: true,
    options: [
      { label: '男性', value: 'male' },
      { label: '女性', value: 'female' },
      { label: '中性 / 少年感', value: 'neutral' },
      { label: '机械 / 非人', value: 'non_human' },
    ],
  },
  {
    id: 2,
    key: 'ageGroup',
    label: '年龄段',
    categories: ['character'],
    sortOrder: 20,
    enabled: true,
    options: [
      { label: '儿童', value: 'child' },
      { label: '少年 / 少女', value: 'teen' },
      { label: '青年', value: 'young_adult' },
      { label: '中年', value: 'middle_aged' },
      { label: '老年', value: 'elder' },
    ],
  },
  {
    id: 3,
    key: 'characterEra',
    label: '题材装束',
    categories: ['character'],
    sortOrder: 30,
    enabled: true,
    options: [
      { label: '现代都市', value: 'modern' },
      { label: '古风 / 仙侠', value: 'ancient_cn' },
      { label: '欧式 / 奇幻', value: 'western_fantasy' },
      { label: '科幻 / 机甲', value: 'scifi_mecha' },
      { label: '民国 / 复古', value: 'retro' },
    ],
  },
  {
    id: 4,
    key: 'rigged',
    label: '骨骼动画',
    categories: ['character'],
    sortOrder: 40,
    enabled: true,
    options: [
      { label: '含骨骼动画', value: 'animated' },
      { label: '已绑骨 T-Pose', value: 'rigged_static' },
      { label: '纯静态模型', value: 'static' },
    ],
  },
  {
    id: 5,
    key: 'sceneStyle',
    label: '场景风格',
    categories: ['scene'],
    sortOrder: 50,
    enabled: true,
    options: [
      { label: '现代都市', value: 'modern_city' },
      { label: '古风 / 仙侠', value: 'ancient_cn' },
      { label: '赛博朋克', value: 'cyberpunk' },
      { label: '欧式 / 城堡', value: 'european' },
      { label: '科幻 / 太空', value: 'scifi_space' },
      { label: '末日 / 废土', value: 'wasteland' },
      { label: '校园 / 职场', value: 'campus_office' },
      { label: '自然风光', value: 'nature' },
    ],
  },
  {
    id: 6,
    key: 'spaceType',
    label: '空间类型',
    categories: ['scene'],
    sortOrder: 60,
    enabled: true,
    options: [
      { label: '室内空间', value: 'indoor' },
      { label: '室外 / 街道', value: 'outdoor' },
      { label: '半开放 / 综合', value: 'hybrid' },
    ],
  },
  {
    id: 7,
    key: 'lighting',
    label: '时段氛围',
    categories: ['scene'],
    sortOrder: 70,
    enabled: true,
    options: [
      { label: '白天晴朗', value: 'day' },
      { label: '黄昏 / 日落', value: 'sunset' },
      { label: '夜晚 / 霓虹', value: 'night' },
      { label: '雨雪 / 阴雾', value: 'rain_fog' },
    ],
  },
  {
    id: 8,
    key: 'propType',
    label: '道具类型',
    categories: ['prop'],
    sortOrder: 80,
    enabled: true,
    options: [
      { label: '武器 / 装备', value: 'weapon' },
      { label: '日常用品', value: 'daily' },
      { label: '科技设备', value: 'tech' },
      { label: '家具陈设', value: 'furniture' },
      { label: '装饰 / 机关', value: 'decor' },
    ],
  },
  {
    id: 9,
    key: 'vehicleType',
    label: '载具类型',
    categories: ['vehicle'],
    sortOrder: 90,
    enabled: true,
    options: [
      { label: '汽车 / 跑车', value: 'car' },
      { label: '轨道 / 列车', value: 'rail' },
      { label: '飞行器 / 飞船', value: 'aircraft' },
      { label: '舰船 / 游艇', value: 'ship' },
      { label: '机车 / 骑乘', value: 'bike' },
    ],
  },
  {
    id: 10,
    key: 'motionType',
    label: '动作类型',
    categories: ['motion'],
    sortOrder: 100,
    enabled: true,
    options: [
      { label: '走跑移动', value: 'locomotion' },
      { label: '格斗 / 打斗', value: 'combat' },
      { label: '日常交互', value: 'daily_act' },
      { label: '情绪 / 表演', value: 'emote' },
      { label: '特技 / 跳跃', value: 'acrobatics' },
    ],
  },
  {
    id: 11,
    key: 'loopable',
    label: '循环属性',
    categories: ['motion'],
    sortOrder: 110,
    enabled: true,
    options: [
      { label: '无缝循环', value: 'loop' },
      { label: '单次动作', value: 'oneshot' },
    ],
  },
  {
    id: 12,
    key: 'artStyle',
    label: '美术风格',
    categories: [],
    sortOrder: 120,
    enabled: true,
    options: [
      { label: '写实 PBR', value: 'realistic' },
      { label: '二次元 / 动漫', value: 'anime' },
      { label: '国风厚涂', value: 'guofeng' },
      { label: '卡通 / Q 版', value: 'cartoon' },
      { label: '低多边形', value: 'lowpoly' },
      { label: '灰模 / 预演', value: 'blockout' },
    ],
  },
]

export const DEFAULT_MODEL_SCHEMA: ModelSchema = {
  categories: MODEL_CATEGORY_OPTIONS,
  facets: MODEL_FACET_DEFINITIONS,
}

export function getCategoryLabel(
  category: string,
  categories: ModelCategoryDefinition[] = MODEL_CATEGORY_OPTIONS,
): string {
  return categories.find((c) => c.value === category)?.label ?? category
}

export function getCategoryIcon(
  category: string,
  categories: ModelCategoryDefinition[] = MODEL_CATEGORY_OPTIONS,
): string {
  return categories.find((c) => c.value === category)?.icon ?? 'lucide:box'
}

/** 获取指定分类下适用的筛选/录入维度（传 'all' 时返回通用维度） */
export function getFacetDefinitionsForCategory(
  category: ModelAssetCategory | 'all',
  facets: ModelFacetDefinition[] = MODEL_FACET_DEFINITIONS,
): ModelFacetDefinition[] {
  const active = facets.filter((def) => def.enabled !== false)
  if (category === 'all') {
    return active.filter((def) => def.categories.length === 0)
  }
  return active.filter(
    (def) => def.categories.length === 0 || def.categories.includes(category),
  )
}

/** 将单个维度值解析为中文标签 */
export function getFacetOptionLabel(
  facetKey: string,
  value: string,
  facets: ModelFacetDefinition[] = MODEL_FACET_DEFINITIONS,
): string {
  const def = facets.find((d) => d.key === facetKey)
  if (!def) return value
  return def.options.find((o) => o.value === value)?.label ?? value
}

/** 获取某个模型资产已配置的结构化属性标签（用于卡片与详情展示） */
export function getAssetFacetEntries(
  asset: Pick<ModelAsset, 'category' | 'facets'>,
  facets: ModelFacetDefinition[] = MODEL_FACET_DEFINITIONS,
): { key: string; facetLabel: string; value: string; valueLabel: string }[] {
  const values = asset.facets
  if (!values) return []
  const defs = getFacetDefinitionsForCategory(asset.category, facets)
  const result: { key: string; facetLabel: string; value: string; valueLabel: string }[] = []
  for (const def of defs) {
    const val = values[def.key]
    if (!val) continue
    result.push({
      key: def.key,
      facetLabel: def.label,
      value: val,
      valueLabel: getFacetOptionLabel(def.key, val, facets),
    })
  }
  return result
}

export const MODEL_USAGE_TYPE_LABEL: Record<ModelUsageType, string> = {
  casting_ref: '定妆参考',
  storyboard_ref: '分镜构图',
  scene_asset: '场景建模',
  manual: '手动关联',
}

export const MODEL_FORMAT_META: Record<
  ModelFileFormat,
  { label: string; tagType: 'primary' | 'success' | 'warning' | 'info' | 'danger'; desc: string }
> = {
  glb: { label: 'GLB', tagType: 'success', desc: '网页 3D 预览标准格式（含贴图与动画）' },
  fbx: { label: 'FBX', tagType: 'primary', desc: '通用骨骼动画 / 引擎交换格式' },
  blend: { label: 'BLEND', tagType: 'warning', desc: 'Blender 工程源文件' },
  obj: { label: 'OBJ', tagType: 'info', desc: '通用静态网格模型' },
  mtl: { label: 'MTL', tagType: 'info', desc: 'OBJ 配套材质文件' },
  stl: { label: 'STL', tagType: 'info', desc: '纯几何实体模型' },
  zip: { label: 'ZIP', tagType: 'info', desc: '模型与贴图压缩包' },
  other: { label: 'FILE', tagType: 'info', desc: '其他 3D 资产文件' },
}

export const SUPPORTED_MODEL_ACCEPT = '.glb,.fbx,.blend,.obj,.mtl,.stl,.zip'

export function detectModelFileFormat(fileName: string): ModelFileFormat {
  const ext = fileName.split('.').pop()?.toLowerCase() ?? ''
  if (ext === 'glb') return 'glb'
  if (ext === 'fbx') return 'fbx'
  if (ext === 'blend') return 'blend'
  if (ext === 'obj') return 'obj'
  if (ext === 'mtl') return 'mtl'
  if (ext === 'stl') return 'stl'
  if (ext === 'zip') return 'zip'
  return 'other'
}

export function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B'
  const units = ['B', 'KB', 'MB', 'GB']
  let val = bytes
  let idx = 0
  while (val >= 1024 && idx < units.length - 1) {
    val /= 1024
    idx += 1
  }
  return `${val >= 100 || idx === 0 ? val.toFixed(0) : val.toFixed(1)} ${units[idx]}`
}
