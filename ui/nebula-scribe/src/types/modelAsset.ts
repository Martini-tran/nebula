import type { EntityId } from './work'

/** 3D 模型资产分类 */
export type ModelAssetCategory = 'character' | 'scene' | 'prop' | 'vehicle' | 'motion' | 'other'

/** 支持上传与下载的 3D 模型文件格式 */
export type ModelFileFormat = 'glb' | 'fbx' | 'blend' | 'obj' | 'mtl' | 'stl' | 'zip' | 'other'

/** 作品使用该 3D 模型的方式 */
export type ModelUsageType = 'casting_ref' | 'storyboard_ref' | 'scene_asset' | 'manual'

export interface ModelAssetFile {
  id: string
  format: ModelFileFormat
  fileName: string
  /** 本地前端 Mock 阶段可为 idb://<key> 或公开 URL；对接后端后为 MinIO 永久直链 */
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

export interface ModelAsset {
  id: string
  name: string
  category: ModelAssetCategory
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

export const MODEL_CATEGORY_OPTIONS: { label: string; value: ModelAssetCategory; icon: string }[] = [
  { label: '角色', value: 'character', icon: 'lucide:user-round' },
  { label: '场景', value: 'scene', icon: 'lucide:building-2' },
  { label: '道具', value: 'prop', icon: 'lucide:package' },
  { label: '载具', value: 'vehicle', icon: 'lucide:car' },
  { label: '动作', value: 'motion', icon: 'lucide:footprints' },
  { label: '其他', value: 'other', icon: 'lucide:box' },
]

export const MODEL_CATEGORY_LABEL: Record<ModelAssetCategory, string> = {
  character: '角色',
  scene: '场景',
  prop: '道具',
  vehicle: '载具',
  motion: '动作',
  other: '其他',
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
