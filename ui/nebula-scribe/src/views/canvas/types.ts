import type { EntityId } from '../../types/work'
import type { ShotTake, StoryboardShot } from '../../types/storyboard'

/** 画布节点类型：定妆参考 / 首帧与多版Take / 视频成片 / 紧凑合体节点 */
export type CanvasNodeKind = 'ref' | 'keyframe' | 'video' | 'compact'

/** 画布排版模式 */
export type CanvasLayoutMode = 'pipeline' | 'compact'

/** 画布节点坐标 */
export interface CanvasPoint {
  x: number
  y: number
}

/** 单个可拖拽节点在画布中的布局与尺寸 */
export interface CanvasNodeBox {
  id: string
  shotId: string
  shotIndex: number
  kind: CanvasNodeKind
  x: number
  y: number
  width: number
  height: number
}

/** SVG 贝塞尔连线描述 */
export interface CanvasEdge {
  id: string
  fromNodeId: string
  toNodeId: string
  /** 管线连线（定妆→首帧、首帧→视频）或镜间续接连线（S01→S02） */
  kind: 'ref_to_kf' | 'kf_to_video' | 'sequence'
  label?: string
  highlight?: boolean
  path: string
  midX: number
  midY: number
}

/** 节点关联的视觉参考缩略项 */
export interface ShotRefAsset {
  key: string
  kind: 'character' | 'location'
  name: string
  groupName?: string
  imageUrl?: string
}

/** 筛选模式 */
export type CanvasFilterMode = 'all' | 'has_video' | 'missing_video'

/**
 * 读取镜头首选视频 Take：
 * 优先取当前 selected 且有 videoUrl 的 Take，其次取任意最新带 videoUrl 的 Take。
 */
export function getPreferredVideoTake(shot: StoryboardShot): ShotTake | null {
  const selected = shot.takes.find((t) => t.selected && t.videoUrl)
  if (selected) return selected
  const withVideo = shot.takes.filter((t) => Boolean(t.videoUrl))
  return withVideo.length > 0 ? withVideo[withVideo.length - 1]! : null
}

/**
 * 读取镜头首选首帧图 URL：
 * 优先取当前 selected 的 imageUrl，其次取任意带 imageUrl 的 Take。
 */
export function getPreferredKeyframeTake(shot: StoryboardShot): ShotTake | null {
  const selected = shot.takes.find((t) => t.selected && t.imageUrl)
  if (selected) return selected
  const anyImg = shot.takes.find((t) => Boolean(t.imageUrl))
  return anyImg ?? shot.takes[0] ?? null
}

/** 计算三次贝塞尔曲线路径与标签中点 */
export function buildBezierEdgePath(
  x1: number,
  y1: number,
  x2: number,
  y2: number,
  direction: 'horizontal' | 'vertical' = 'horizontal',
): { path: string; midX: number; midY: number } {
  if (direction === 'horizontal') {
    const dx = Math.max(48, Math.abs(x2 - x1) * 0.48)
    const cx1 = x1 + dx
    const cy1 = y1
    const cx2 = x2 - dx
    const cy2 = y2
    return {
      path: `M ${x1} ${y1} C ${cx1} ${cy1}, ${cx2} ${cy2}, ${x2} ${y2}`,
      midX: (x1 + x2) / 2,
      midY: (y1 + y2) / 2,
    }
  }
  const dy = Math.max(42, Math.abs(y2 - y1) * 0.45)
  const cx1 = x1
  const cy1 = y1 + dy
  const cx2 = x2
  const cy2 = y2 - dy
  return {
    path: `M ${x1} ${y1} C ${cx1} ${cy1}, ${cx2} ${cy2}, ${x2} ${y2}`,
    midX: (x1 + x2) / 2,
    midY: (y1 + y2) / 2,
  }
}

const POSITION_STORAGE_PREFIX = 'nebula-scribe:video-canvas-pos:v1'

export function buildPositionStorageKey(
  workId: EntityId,
  episodeId: string,
  layoutMode: CanvasLayoutMode,
): string {
  return `${POSITION_STORAGE_PREFIX}:${workId}:${episodeId}:${layoutMode}`
}

export function loadSavedPositions(storageKey: string): Record<string, CanvasPoint> {
  if (typeof window === 'undefined') return {}
  try {
    const raw = localStorage.getItem(storageKey)
    if (!raw) return {}
    const parsed = JSON.parse(raw) as Record<string, CanvasPoint>
    if (!parsed || typeof parsed !== 'object') return {}
    return parsed
  } catch {
    return {}
  }
}

export function savePositions(storageKey: string, map: Record<string, CanvasPoint>): void {
  if (typeof window === 'undefined') return
  try {
    localStorage.setItem(storageKey, JSON.stringify(map))
  } catch {
    // 忽略 localStorage 配额异常
  }
}

export function clearSavedPositions(storageKey: string): void {
  if (typeof window === 'undefined') return
  try {
    localStorage.removeItem(storageKey)
  } catch {
    // ignore
  }
}
