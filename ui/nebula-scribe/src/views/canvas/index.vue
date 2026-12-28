<script setup lang="ts">
/**
 * 视频画布（/canvas）—— 空间无限节点画布工作台：
 * - 自由平移（拖动画布空白 / 中键 / 空格+拖拽）与光标居中滚轮缩放（30%~180%）。
 * - 两种画布模式：
 *   1) 流程泳道（pipeline）：每个镜头展开为「定妆参考 → 首帧/多版Take → 视频成片」三个可拖拽节点 + SVG 贝塞尔连线 + 镜间续接连线；
 *   2) 紧凑序列（compact）：每个镜头合体为一张可播放视频/首帧的大卡，横向连线编排整集。
 * - 支持在视频节点直接内联播放、拖放本地 MP4/WebM 直接上传、多版 Take 一键切主版、大屏影院灯箱与整集连续播放。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElImageViewer,
  ElMessage,
  ElOption,
  ElSegmented,
  ElSelect,
  ElTag,
  ElTooltip,
} from 'element-plus'
import StateBlock from '../../components/StateBlock.vue'
import VideoLightboxDialog from './components/VideoLightboxDialog.vue'
import CanvasInspectorDrawer from './components/CanvasInspectorDrawer.vue'
import { fetchWorks } from '../../api/work'
import {
  assembleShotVideoPrompt,
  fetchStoryboardEpisodeDetail,
  fetchStoryboardEpisodesLite,
  formatShotCode,
  saveEpisodeShots,
} from '../../api/storyboard'
import {
  fetchCharacterImageGroups,
  fetchWorkStyleBible,
  getCharacterPrimaryImageUrl,
} from '../../api/casting'
import { fetchLoreEntries } from '../../api/lore'
import { uploadScribeMedia } from '../../api/media'
import type { EntityId, WorkListItem } from '../../types/work'
import type { LoreEntry } from '../../types/lore'
import type { CharacterImageGroup, WorkStyleBible } from '../../types/casting'
import {
  CAMERA_MOVE_LABEL,
  CONTINUITY_LABEL,
  PLOT_BEAT_LABEL,
  SHOT_SIZE_LABEL,
  type PlotBeatType,
  type ShotTake,
  type StoryboardEpisode,
  type StoryboardShot,
} from '../../types/storyboard'
import {
  buildBezierEdgePath,
  buildPositionStorageKey,
  clearSavedPositions,
  getPreferredKeyframeTake,
  getPreferredVideoTake,
  loadSavedPositions,
  savePositions,
  type CanvasEdge,
  type CanvasFilterMode,
  type CanvasLayoutMode,
  type CanvasNodeBox,
  type CanvasPoint,
  type ShotRefAsset,
} from './types'

const route = useRoute()
const router = useRouter()

// ----------------------------------------------------------------- 数据状态

const loading = ref(true)
const errorMsg = ref('')
const saving = ref(false)
const uploadingShotId = ref<string | null>(null)
const dragOverShotId = ref<string | null>(null)

const works = ref<WorkListItem[]>([])
const activeWorkId = ref<EntityId | null>(null)
const episodes = ref<StoryboardEpisode[]>([])
const activeEpisodeId = ref<string>('')

const loreEntries = ref<LoreEntry[]>([])
const castingGroups = ref<CharacterImageGroup[]>([])
const styleBible = ref<WorkStyleBible | null>(null)

// 画布交互与视图选项
const layoutMode = ref<CanvasLayoutMode>('pipeline')
const filterMode = ref<CanvasFilterMode>('all')
const isImmersive = ref(false)
const selectedShotId = ref<string | null>(null)

// 视口变换：translate(panX, panY) scale(zoom)
const stageRef = ref<HTMLElement | null>(null)
const panX = ref(64)
const panY = ref(64)
const zoom = ref(0.88)
const isPanning = ref(false)
const spacePressed = ref(false)

// 节点自定义坐标覆写表
const customPositions = ref<Record<string, CanvasPoint>>({})
const draggingNodeId = ref<string | null>(null)

// 内联正在播放的视频节点 ID（同时只激活一个内联有声播放，避免串音）
const playingShotId = ref<string | null>(null)

// 大屏灯箱 / 详单抽屉 / 首帧大图查看器
const lightboxOpen = ref(false)
const lightboxShotId = ref<string | null>(null)
const lightboxTakeId = ref<string | null>(null)
const lightboxSequenceMode = ref(false)

const inspectorOpen = ref(false)
const inspectorShotId = ref<string | null>(null)

const imagePreviewOpen = ref(false)
const imagePreviewUrls = ref<string[]>([])
const imagePreviewIndex = ref(0)

// ----------------------------------------------------------------- 常量选项

const layoutOptions = [
  { label: '流程泳道', value: 'pipeline' },
  { label: '紧凑序列', value: 'compact' },
]

const filterOptions = [
  { label: '全部镜头', value: 'all' },
  { label: '已有视频', value: 'has_video' },
  { label: '待出视频', value: 'missing_video' },
]

const BEAT_TAG_TYPE: Record<PlotBeatType, 'danger' | 'warning' | 'primary' | 'success' | 'info'> = {
  hook: 'primary',
  setup: 'info',
  conflict: 'warning',
  twist: 'warning',
  climax: 'danger',
  cliffhanger: 'danger',
}

// 节点固定几何规格（供默认排版与 SVG 精准接线）
const PIPELINE_REF_W = 224
const PIPELINE_REF_H = 310
const PIPELINE_KF_W = 248
const PIPELINE_KF_H = 368
const PIPELINE_VID_W = 296
const PIPELINE_VID_H = 368
const PIPELINE_COL_GAP = 86
const PIPELINE_ROW_GAP = 84

const COMPACT_NODE_W = 292
const COMPACT_NODE_H = 420
const COMPACT_COL_GAP = 84
const COMPACT_ROW_GAP = 84
const COMPACT_PER_ROW = 4

// ----------------------------------------------------------------- 派生计算

const activeEpisode = computed<StoryboardEpisode | null>(
  () => episodes.value.find((e) => e.id === activeEpisodeId.value) ?? episodes.value[0] ?? null,
)

const loreMap = computed(() => {
  const map = new Map<string, LoreEntry>()
  loreEntries.value.forEach((item) => map.set(String(item.id), item))
  return map
})

const groupMap = computed(() => {
  const map = new Map<string, CharacterImageGroup>()
  castingGroups.value.forEach((g) => map.set(g.id, g))
  return map
})

const allShots = computed<StoryboardShot[]>(() => activeEpisode.value?.shots ?? [])

const filteredShots = computed(() => {
  const list = allShots.value.map((shot, idx) => ({ shot, idx }))
  if (filterMode.value === 'has_video') {
    return list.filter(({ shot }) => Boolean(getPreferredVideoTake(shot)?.videoUrl))
  }
  if (filterMode.value === 'missing_video') {
    return list.filter(({ shot }) => !getPreferredVideoTake(shot)?.videoUrl)
  }
  return list
})

const videoReadyCount = computed(
  () => allShots.value.filter((s) => Boolean(getPreferredVideoTake(s)?.videoUrl)).length,
)

const keyframeReadyCount = computed(
  () => allShots.value.filter((s) => Boolean(getPreferredKeyframeTake(s)?.imageUrl)).length,
)

const totalDurationSec = computed(() =>
  allShots.value.reduce((sum, s) => sum + (s.durationSec || 0), 0),
)

const positionStorageKey = computed(() => {
  if (!activeWorkId.value || !activeEpisode.value) return ''
  return buildPositionStorageKey(activeWorkId.value, activeEpisode.value.id, layoutMode.value)
})

const isWideRatio = computed(() => activeEpisode.value?.aspectRatio === '16:9')

/** 读取单镜绑定的定妆参考（角色 + 场景） */
const getShotRefAssets = (shot: StoryboardShot): ShotRefAsset[] => {
  const assets: ShotRefAsset[] = []
  shot.characterBindings.forEach((binding, i) => {
    const entry = loreMap.value.get(String(binding.characterId))
    const grp = binding.groupId ? groupMap.value.get(binding.groupId) : undefined
    const primaryUrl = grp
      ? (grp.images.find((img) => img.isPrimary)?.url ?? grp.images[0]?.url)
      : getCharacterPrimaryImageUrl(castingGroups.value, binding.characterId)
    assets.push({
      key: `char-${binding.characterId}-${i}`,
      kind: 'character',
      name: entry?.name ?? `角色 #${binding.characterId}`,
      groupName: grp?.name,
      imageUrl: primaryUrl || undefined,
    })
  })
  if (shot.locationId || shot.locationGroupId) {
    const locEntry = shot.locationId ? loreMap.value.get(String(shot.locationId)) : undefined
    const locGrp = shot.locationGroupId ? groupMap.value.get(shot.locationGroupId) : undefined
    const locUrl = locGrp
      ? (locGrp.images.find((img) => img.isPrimary)?.url ?? locGrp.images[0]?.url)
      : shot.locationId
        ? getCharacterPrimaryImageUrl(castingGroups.value, shot.locationId)
        : undefined
    assets.push({
      key: `loc-${shot.locationId ?? shot.locationGroupId}`,
      kind: 'location',
      name: locEntry?.name ?? locGrp?.name ?? '绑定场景',
      groupName: locEntry && locGrp ? locGrp.name : undefined,
      imageUrl: locUrl || undefined,
    })
  }
  return assets
}

const shotRefAssetsMap = computed(() => {
  const map = new Map<string, ShotRefAsset[]>()
  allShots.value.forEach((shot) => {
    map.set(shot.id, getShotRefAssets(shot))
  })
  return map
})

/** 计算默认几何布局 + 合并用户自定义拖拽坐标 */
const nodeBoxes = computed<CanvasNodeBox[]>(() => {
  const boxes: CanvasNodeBox[] = []
  const items = filteredShots.value

  if (layoutMode.value === 'pipeline') {
    const rowStep = PIPELINE_VID_H + PIPELINE_ROW_GAP
    const xRef = 60
    const xKf = xRef + PIPELINE_REF_W + PIPELINE_COL_GAP
    const xVid = xKf + PIPELINE_KF_W + PIPELINE_COL_GAP

    items.forEach(({ shot, idx }, rowIdx) => {
      const baseY = 60 + rowIdx * rowStep
      const refId = `ref-${shot.id}`
      const kfId = `kf-${shot.id}`
      const vidId = `vid-${shot.id}`

      const refPos = customPositions.value[refId] ?? { x: xRef, y: baseY + 26 }
      const kfPos = customPositions.value[kfId] ?? { x: xKf, y: baseY }
      const vidPos = customPositions.value[vidId] ?? { x: xVid, y: baseY }

      boxes.push(
        {
          id: refId,
          shotId: shot.id,
          shotIndex: idx,
          kind: 'ref',
          x: refPos.x,
          y: refPos.y,
          width: PIPELINE_REF_W,
          height: PIPELINE_REF_H,
        },
        {
          id: kfId,
          shotId: shot.id,
          shotIndex: idx,
          kind: 'keyframe',
          x: kfPos.x,
          y: kfPos.y,
          width: PIPELINE_KF_W,
          height: PIPELINE_KF_H,
        },
        {
          id: vidId,
          shotId: shot.id,
          shotIndex: idx,
          kind: 'video',
          x: vidPos.x,
          y: vidPos.y,
          width: PIPELINE_VID_W,
          height: PIPELINE_VID_H,
        },
      )
    })
  } else {
    items.forEach(({ shot, idx }, orderIdx) => {
      const col = orderIdx % COMPACT_PER_ROW
      const row = Math.floor(orderIdx / COMPACT_PER_ROW)
      const id = `compact-${shot.id}`
      const defX = 60 + col * (COMPACT_NODE_W + COMPACT_COL_GAP)
      const defY = 60 + row * (COMPACT_NODE_H + COMPACT_ROW_GAP)
      const pos = customPositions.value[id] ?? { x: defX, y: defY }
      boxes.push({
        id,
        shotId: shot.id,
        shotIndex: idx,
        kind: 'compact',
        x: pos.x,
        y: pos.y,
        width: COMPACT_NODE_W,
        height: COMPACT_NODE_H,
      })
    })
  }

  return boxes
})

const nodeBoxMap = computed(() => {
  const map = new Map<string, CanvasNodeBox>()
  nodeBoxes.value.forEach((b) => map.set(b.id, b))
  return map
})

const shotMap = computed(() => {
  const map = new Map<string, StoryboardShot>()
  allShots.value.forEach((s) => map.set(s.id, s))
  return map
})

/** 计算所有 SVG 贝塞尔连线（管线连线 + 镜间续接连线） */
const canvasEdges = computed<CanvasEdge[]>(() => {
  const edges: CanvasEdge[] = []
  const items = filteredShots.value

  if (layoutMode.value === 'pipeline') {
    items.forEach(({ shot }, rowIdx) => {
      const refBox = nodeBoxMap.value.get(`ref-${shot.id}`)
      const kfBox = nodeBoxMap.value.get(`kf-${shot.id}`)
      const vidBox = nodeBoxMap.value.get(`vid-${shot.id}`)
      const active = selectedShotId.value === shot.id

      if (refBox && kfBox) {
        const bez = buildBezierEdgePath(
          refBox.x + refBox.width,
          refBox.y + refBox.height * 0.48,
          kfBox.x,
          kfBox.y + kfBox.height * 0.48,
          'horizontal',
        )
        edges.push({
          id: `e-ref-kf-${shot.id}`,
          fromNodeId: refBox.id,
          toNodeId: kfBox.id,
          kind: 'ref_to_kf',
          label: '定妆约束',
          highlight: active,
          ...bez,
        })
      }

      if (kfBox && vidBox) {
        const bez = buildBezierEdgePath(
          kfBox.x + kfBox.width,
          kfBox.y + kfBox.height * 0.48,
          vidBox.x,
          vidBox.y + vidBox.height * 0.48,
          'horizontal',
        )
        edges.push({
          id: `e-kf-vid-${shot.id}`,
          fromNodeId: kfBox.id,
          toNodeId: vidBox.id,
          kind: 'kf_to_video',
          label: 'I2V 图生视频',
          highlight: active || Boolean(getPreferredVideoTake(shot)?.videoUrl),
          ...bez,
        })
      }

      // 下一镜的镜间续接连线（从本镜视频底部连接到下一镜视频顶部）
      const next = items[rowIdx + 1]
      if (vidBox && next) {
        const nextVid = nodeBoxMap.value.get(`vid-${next.shot.id}`)
        if (nextVid) {
          const bez = buildBezierEdgePath(
            vidBox.x + vidBox.width / 2,
            vidBox.y + vidBox.height,
            nextVid.x + nextVid.width / 2,
            nextVid.y,
            'vertical',
          )
          edges.push({
            id: `e-seq-${shot.id}-${next.shot.id}`,
            fromNodeId: vidBox.id,
            toNodeId: nextVid.id,
            kind: 'sequence',
            label: CONTINUITY_LABEL[next.shot.continuity],
            highlight: selectedShotId.value === shot.id || selectedShotId.value === next.shot.id,
            ...bez,
          })
        }
      }
    })
  } else {
    items.forEach(({ shot }, orderIdx) => {
      const next = items[orderIdx + 1]
      if (!next) return
      const curBox = nodeBoxMap.value.get(`compact-${shot.id}`)
      const nextBox = nodeBoxMap.value.get(`compact-${next.shot.id}`)
      if (!curBox || !nextBox) return

      const sameRow = Math.abs(curBox.y - nextBox.y) < 120 && nextBox.x > curBox.x
      const bez = sameRow
        ? buildBezierEdgePath(
            curBox.x + curBox.width,
            curBox.y + curBox.height * 0.45,
            nextBox.x,
            nextBox.y + nextBox.height * 0.45,
            'horizontal',
          )
        : buildBezierEdgePath(
            curBox.x + curBox.width / 2,
            curBox.y + curBox.height,
            nextBox.x + nextBox.width / 2,
            nextBox.y,
            'vertical',
          )
      edges.push({
        id: `e-cseq-${shot.id}-${next.shot.id}`,
        fromNodeId: curBox.id,
        toNodeId: nextBox.id,
        kind: 'sequence',
        label: CONTINUITY_LABEL[next.shot.continuity],
        highlight: selectedShotId.value === shot.id || selectedShotId.value === next.shot.id,
        ...bez,
      })
    })
  }

  return edges
})

/** SVG 图层边界（确保连线不裁切） */
const svgBounds = computed(() => {
  let maxX = 2400
  let maxY = 1800
  nodeBoxes.value.forEach((b) => {
    if (b.x + b.width + 240 > maxX) maxX = b.x + b.width + 240
    if (b.y + b.height + 240 > maxY) maxY = b.y + b.height + 240
  })
  return { width: maxX, height: maxY }
})

const inspectorShot = computed<StoryboardShot | null>(() =>
  inspectorShotId.value ? (shotMap.value.get(inspectorShotId.value) ?? null) : null,
)

const inspectorShotIndex = computed(() =>
  inspectorShotId.value ? allShots.value.findIndex((s) => s.id === inspectorShotId.value) : -1,
)

// ----------------------------------------------------------------- 数据加载

const loadWorkAssets = async (workId: EntityId) => {
  loading.value = true
  errorMsg.value = ''
  try {
    const queryEpId = typeof route.query.episodeId === 'string' ? route.query.episodeId : undefined
    const [epList, groups, bible, lores] = await Promise.all([
      fetchStoryboardEpisodesLite(workId, queryEpId),
      fetchCharacterImageGroups(workId).catch(() => []),
      fetchWorkStyleBible(workId).catch(() => null),
      fetchLoreEntries(workId).catch(() => []),
    ])
    episodes.value = epList
    castingGroups.value = groups
    styleBible.value = bible
    loreEntries.value = lores

    const targetEp =
      (queryEpId && epList.find((e) => e.id === queryEpId)) || epList[0] || null
    if (targetEp) {
      activeEpisodeId.value = targetEp.id
      if (!targetEp.shotsLoaded) {
        await ensureEpisodeLoaded(workId, targetEp.id)
      }
    } else {
      activeEpisodeId.value = ''
    }

    hydratePositions()
    await nextTick()
    fitToView()
  } catch (err) {
    errorMsg.value = err instanceof Error ? err.message : '加载视频画布数据失败'
  } finally {
    loading.value = false
  }
}

const ensureEpisodeLoaded = async (workId: EntityId, episodeId: string) => {
  const detail = await fetchStoryboardEpisodeDetail(workId, episodeId)
  const idx = episodes.value.findIndex((e) => e.id === episodeId)
  if (idx !== -1) {
    episodes.value[idx] = { ...detail, shotsLoaded: true }
  }
}

const initPage = async () => {
  loading.value = true
  errorMsg.value = ''
  try {
    const page = await fetchWorks({ pageNum: 1, pageSize: 50, sort: 'recent' })
    works.value = page.records
    const queryWorkId = route.query.workId ? String(route.query.workId) : null
    const matched = queryWorkId
      ? works.value.find((w) => String(w.id) === queryWorkId)
      : works.value[0]
    if (matched) {
      activeWorkId.value = matched.id
      await loadWorkAssets(matched.id)
    } else {
      loading.value = false
    }
  } catch (err) {
    errorMsg.value = err instanceof Error ? err.message : '加载作品列表失败'
    loading.value = false
  }
}

const onWorkChange = async (workId: EntityId) => {
  activeWorkId.value = workId
  selectedShotId.value = null
  playingShotId.value = null
  router.replace({ query: { ...route.query, workId: String(workId), episodeId: undefined } })
  await loadWorkAssets(workId)
}

const onEpisodeChange = async (episodeId: string) => {
  activeEpisodeId.value = episodeId
  selectedShotId.value = null
  playingShotId.value = null
  router.replace({ query: { ...route.query, episodeId } })
  const ep = episodes.value.find((e) => e.id === episodeId)
  if (ep && !ep.shotsLoaded && activeWorkId.value) {
    loading.value = true
    try {
      await ensureEpisodeLoaded(activeWorkId.value, episodeId)
    } finally {
      loading.value = false
    }
  }
  hydratePositions()
  await nextTick()
  fitToView()
}

const refreshEpisode = async () => {
  if (!activeWorkId.value || !activeEpisode.value) return
  loading.value = true
  try {
    await ensureEpisodeLoaded(activeWorkId.value, activeEpisode.value.id)
    ElMessage.success('已同步最新分镜与视频资产')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '刷新失败')
  } finally {
    loading.value = false
  }
}

// ----------------------------------------------------------------- 坐标持久化与自动排版

const hydratePositions = () => {
  if (!positionStorageKey.value) {
    customPositions.value = {}
    return
  }
  customPositions.value = loadSavedPositions(positionStorageKey.value)
}

watch(layoutMode, async () => {
  hydratePositions()
  await nextTick()
  fitToView()
})

const autoArrange = async () => {
  if (positionStorageKey.value) {
    clearSavedPositions(positionStorageKey.value)
  }
  customPositions.value = {}
  await nextTick()
  fitToView()
  ElMessage.success('已按镜头顺序恢复整洁排版')
}

const fitToView = () => {
  const stage = stageRef.value
  const boxes = nodeBoxes.value
  if (!stage || boxes.length === 0) {
    panX.value = 48
    panY.value = 48
    zoom.value = 0.88
    return
  }

  let minX = Infinity
  let minY = Infinity
  let maxX = -Infinity
  let maxY = -Infinity
  boxes.forEach((b) => {
    minX = Math.min(minX, b.x)
    minY = Math.min(minY, b.y)
    maxX = Math.max(maxX, b.x + b.width)
    maxY = Math.max(maxY, b.y + b.height)
  })

  const rect = stage.getBoundingClientRect()
  const padX = 72
  const padY = 90
  const contentW = Math.max(300, maxX - minX)
  const contentH = Math.max(300, maxY - minY)

  // 默认按宽度舒适适配（多行泳道时不至于缩太小看不清视频，纵向可平滑拖看）
  const scaleX = (rect.width - padX * 2) / contentW
  const scaleY = (rect.height - padY * 2) / contentH
  const targetScale =
    layoutMode.value === 'pipeline' && boxes.length > 9
      ? Math.max(0.55, Math.min(0.95, scaleX))
      : Math.max(0.42, Math.min(1.0, Math.min(scaleX, scaleY)))

  zoom.value = Number(targetScale.toFixed(2))
  panX.value = Math.round((rect.width - contentW * zoom.value) / 2 - minX * zoom.value)
  panY.value = Math.round(
    layoutMode.value === 'pipeline' && boxes.length > 9
      ? 36 - minY * zoom.value
      : (rect.height - contentH * zoom.value) / 2 - minY * zoom.value,
  )
}

const stepZoom = (delta: number) => {
  const stage = stageRef.value
  const next = Math.max(0.3, Math.min(1.8, Number((zoom.value + delta).toFixed(2))))
  if (!stage || next === zoom.value) return
  const rect = stage.getBoundingClientRect()
  const cx = rect.width / 2
  const cy = rect.height / 2
  const worldX = (cx - panX.value) / zoom.value
  const worldY = (cy - panY.value) / zoom.value
  zoom.value = next
  panX.value = cx - worldX * next
  panY.value = cy - worldY * next
}

const resetZoom100 = () => {
  zoom.value = 1
}

// ----------------------------------------------------------------- 画布平移 / 滚轮缩放 / 节点拖拽

let panStartClientX = 0
let panStartClientY = 0
let panOriginX = 0
let panOriginY = 0

let dragNodeStartClientX = 0
let dragNodeStartClientY = 0
let dragNodeOriginX = 0
let dragNodeOriginY = 0

const onStagePointerDown = (e: PointerEvent) => {
  // 允许中键、空格+左键，或直接点击画布空白区域拖拽平移
  const target = e.target as HTMLElement | null
  const isNodeArea = Boolean(target?.closest('.cnode'))
  const shouldPan = e.button === 1 || (e.button === 0 && (spacePressed.value || !isNodeArea))
  if (!shouldPan) return

  e.preventDefault()
  isPanning.value = true
  panStartClientX = e.clientX
  panStartClientY = e.clientY
  panOriginX = panX.value
  panOriginY = panY.value
  if (!isNodeArea) {
    selectedShotId.value = null
  }
}

const onNodeDragStart = (box: CanvasNodeBox, e: PointerEvent) => {
  if (e.button !== 0 || spacePressed.value) return
  // 忽略点击标题栏里的按钮
  const target = e.target as HTMLElement | null
  if (target?.closest('button, a, input')) return

  e.stopPropagation()
  e.preventDefault()
  selectedShotId.value = box.shotId
  draggingNodeId.value = box.id
  dragNodeStartClientX = e.clientX
  dragNodeStartClientY = e.clientY
  dragNodeOriginX = box.x
  dragNodeOriginY = box.y
}

const onWindowPointerMove = (e: PointerEvent) => {
  if (isPanning.value) {
    panX.value = panOriginX + (e.clientX - panStartClientX)
    panY.value = panOriginY + (e.clientY - panStartClientY)
    return
  }
  if (draggingNodeId.value) {
    const dx = (e.clientX - dragNodeStartClientX) / zoom.value
    const dy = (e.clientY - dragNodeStartClientY) / zoom.value
    customPositions.value = {
      ...customPositions.value,
      [draggingNodeId.value]: {
        x: Math.round(dragNodeOriginX + dx),
        y: Math.round(dragNodeOriginY + dy),
      },
    }
  }
}

const onWindowPointerUp = () => {
  if (isPanning.value) {
    isPanning.value = false
  }
  if (draggingNodeId.value) {
    draggingNodeId.value = null
    if (positionStorageKey.value) {
      savePositions(positionStorageKey.value, customPositions.value)
    }
  }
}

const onStageWheel = (e: WheelEvent) => {
  const stage = stageRef.value
  if (!stage) return

  // 若在内部横向滚动条内且未按 Ctrl/Meta，允许正常滚动
  const target = e.target as HTMLElement | null
  if (!e.ctrlKey && !e.metaKey && target?.closest('.cnode__take-strip')) {
    return
  }

  e.preventDefault()
  const rect = stage.getBoundingClientRect()
  const mouseX = e.clientX - rect.left
  const mouseY = e.clientY - rect.top

  // 触控板双指捏合（ctrlKey）或普通滚轮均以光标为锚点平滑缩放
  const factor = e.deltaY < 0 ? 1.08 : 0.92
  const next = Math.max(0.3, Math.min(1.8, Number((zoom.value * factor).toFixed(3))))
  if (next === zoom.value) return

  const worldX = (mouseX - panX.value) / zoom.value
  const worldY = (mouseY - panY.value) / zoom.value
  zoom.value = next
  panX.value = mouseX - worldX * next
  panY.value = mouseY - worldY * next
}

const onKeyDown = (e: KeyboardEvent) => {
  const tag = (e.target as HTMLElement | null)?.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA') return
  if (e.code === 'Space') {
    spacePressed.value = true
  } else if (e.key === 'Escape' && isImmersive.value) {
    isImmersive.value = false
  }
}

const onKeyUp = (e: KeyboardEvent) => {
  if (e.code === 'Space') {
    spacePressed.value = false
  }
}

// ----------------------------------------------------------------- 业务写操作（持久化到后端/store）

const persistShots = async (nextShots: StoryboardShot[]) => {
  if (!activeWorkId.value || !activeEpisode.value) return
  saving.value = true
  try {
    const updated = await saveEpisodeShots(activeWorkId.value, activeEpisode.value.id, nextShots)
    const idx = episodes.value.findIndex((e) => e.id === updated.id)
    if (idx !== -1) {
      episodes.value[idx] = { ...updated, shotsLoaded: true }
    }
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存分镜改动失败')
  } finally {
    saving.value = false
  }
}

const selectPrimaryTake = async (payload: { shotId: string; takeId: string }) => {
  if (!activeEpisode.value) return
  const nextShots = activeEpisode.value.shots.map((shot) => {
    if (shot.id !== payload.shotId) return shot
    const takes = shot.takes.map((t) => ({
      ...t,
      selected: t.id === payload.takeId,
    }))
    const chosen = takes.find((t) => t.selected)
    const nextStatus = chosen?.videoUrl
      ? shot.status === 'approved'
        ? 'approved'
        : 'video_ready'
      : chosen?.imageUrl
        ? shot.status === 'draft'
          ? 'keyframe_ready'
          : shot.status
        : shot.status
    return { ...shot, takes, status: nextStatus }
  })
  await persistShots(nextShots)
  ElMessage.success('已切换该镜入片主版本')
}

const appendShotTake = async (payload: { shotId: string; take: ShotTake }) => {
  if (!activeEpisode.value) return
  const nextShots = activeEpisode.value.shots.map((shot) => {
    if (shot.id !== payload.shotId) return shot
    const takes = [
      ...shot.takes.map((t) => ({ ...t, selected: payload.take.selected ? false : t.selected })),
      payload.take,
    ]
    const nextStatus = payload.take.videoUrl
      ? shot.status === 'approved'
        ? 'approved'
        : 'video_ready'
      : shot.status === 'draft'
        ? 'keyframe_ready'
        : shot.status
    return { ...shot, takes, status: nextStatus }
  })
  await persistShots(nextShots)
}

const deleteShotTake = async (payload: { shotId: string; takeId: string }) => {
  if (!activeEpisode.value) return
  const nextShots = activeEpisode.value.shots.map((shot) => {
    if (shot.id !== payload.shotId) return shot
    const remaining = shot.takes.filter((t) => t.id !== payload.takeId)
    if (remaining.length > 0 && !remaining.some((t) => t.selected)) {
      remaining[0] = { ...remaining[0]!, selected: true }
    }
    return { ...shot, takes: remaining }
  })
  await persistShots(nextShots)
  ElMessage.success('已删除该 Take 版本')
}

const saveShotPrompt = async (payload: { shotId: string; videoPrompt: string }) => {
  if (!activeEpisode.value) return
  const nextShots = activeEpisode.value.shots.map((shot) =>
    shot.id === payload.shotId ? { ...shot, videoPrompt: payload.videoPrompt } : shot,
  )
  await persistShots(nextShots)
  ElMessage.success('生视频提示词已保存')
}

// 直接在视频节点拖放或点击上传视频
const uploadVideoForShot = async (shot: StoryboardShot, file: File) => {
  const isVideo = file.type.startsWith('video/') || /\.(mp4|webm|mov|m4v)$/i.test(file.name)
  if (!isVideo) {
    ElMessage.warning('请拖入或选择 MP4 / WebM / MOV 视频文件')
    return
  }
  uploadingShotId.value = shot.id
  try {
    const uploaded = await uploadScribeMedia(file, {
      workId: activeWorkId.value ? String(activeWorkId.value) : undefined,
      category: 'video',
    })
    const poster = getPreferredKeyframeTake(shot)?.imageUrl ?? ''
    const nextNum = shot.takes.length + 1
    await appendShotTake({
      shotId: shot.id,
      take: {
        id: `take-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
        label: `视频版 #${nextNum}`,
        kind: 'video',
        imageUrl: poster,
        videoUrl: uploaded.url,
        model: '画布上传视频',
        note: file.name,
        selected: true,
        createTime: new Date().toISOString(),
      },
    })
    ElMessage.success('视频已上传至该镜头并设为入片主版')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '视频上传失败')
  } finally {
    uploadingShotId.value = null
  }
}

const onDropVideoToShot = (shot: StoryboardShot, e: DragEvent) => {
  e.preventDefault()
  dragOverShotId.value = null
  const file = e.dataTransfer?.files?.[0]
  if (file) {
    void uploadVideoForShot(shot, file)
  }
}

const triggerDirectVideoUpload = (shot: StoryboardShot) => {
  const input = document.createElement('input')
  input.type = 'file'
  input.accept = 'video/mp4,video/webm,video/quicktime'
  input.onchange = () => {
    const file = input.files?.[0]
    if (file) {
      void uploadVideoForShot(shot, file)
    }
  }
  input.click()
}

const copyI2vPromptForShot = async (shot: StoryboardShot) => {
  const text =
    shot.videoPrompt?.trim() ||
    assembleShotVideoPrompt({
      shot,
      styleBible: styleBible.value,
      loreMap: loreMap.value,
      groupMap: groupMap.value,
    })
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制该镜 I2V 运镜提示词')
  } catch {
    ElMessage.error('复制失败，请打开详单手动复制')
  }
}

// ----------------------------------------------------------------- 播放 / 灯箱 / 详单 / 预览

const openVideoLightbox = (opts: { shotId?: string | null; takeId?: string | null; sequence?: boolean }) => {
  playingShotId.value = null
  lightboxShotId.value = opts.shotId ?? allShots.value[0]?.id ?? null
  lightboxTakeId.value = opts.takeId ?? null
  lightboxSequenceMode.value = Boolean(opts.sequence)
  lightboxOpen.value = true
}

const openInspector = (shotId: string) => {
  selectedShotId.value = shotId
  inspectorShotId.value = shotId
  inspectorOpen.value = true
}

const openImagePreview = (url: string) => {
  const urls: string[] = []
  allShots.value.forEach((s) => {
    s.takes.forEach((t) => {
      if (t.imageUrl && !urls.includes(t.imageUrl)) urls.push(t.imageUrl)
    })
  })
  if (!urls.includes(url)) urls.unshift(url)
  imagePreviewUrls.value = urls
  imagePreviewIndex.value = Math.max(0, urls.indexOf(url))
  imagePreviewOpen.value = true
}

const goStoryboard = () => {
  router.push({
    path: '/storyboard',
    query: activeWorkId.value ? { workId: String(activeWorkId.value) } : undefined,
  })
}

// ----------------------------------------------------------------- 生命周期

onMounted(() => {
  window.addEventListener('pointermove', onWindowPointerMove)
  window.addEventListener('pointerup', onWindowPointerUp)
  window.addEventListener('keydown', onKeyDown)
  window.addEventListener('keyup', onKeyUp)
  void initPage()
})

onBeforeUnmount(() => {
  window.removeEventListener('pointermove', onWindowPointerMove)
  window.removeEventListener('pointerup', onWindowPointerUp)
  window.removeEventListener('keydown', onKeyDown)
  window.removeEventListener('keyup', onKeyUp)
})
</script>

<template>
  <div :class="['vcanvas-page', { 'vcanvas-page--immersive': isImmersive }]">
    <!-- 顶部浮动控制栏 -->
    <header class="vc-bar">
      <div class="vc-bar__left">
        <div class="vc-brand">
          <Icon icon="lucide:workflow" class="vc-brand__ic" />
          <span>视频画布</span>
        </div>

        <ElSelect
          :model-value="activeWorkId ?? undefined"
          placeholder="选择作品"
          size="small"
          style="width: 176px"
          @update:model-value="onWorkChange"
        >
          <ElOption v-for="w in works" :key="String(w.id)" :label="w.title" :value="w.id" />
        </ElSelect>

        <ElSelect
          v-if="episodes.length > 0"
          :model-value="activeEpisodeId"
          placeholder="选择分镜集"
          size="small"
          style="width: 186px"
          @update:model-value="onEpisodeChange"
        >
          <ElOption
            v-for="ep in episodes"
            :key="ep.id"
            :label="`第 ${ep.episodeNo} 集 · ${ep.title}`"
            :value="ep.id"
          />
        </ElSelect>

        <div v-if="activeEpisode" class="vc-stats">
          <ElTag size="small" type="success" effect="plain">
            视频 {{ videoReadyCount }}/{{ allShots.length }}
          </ElTag>
          <ElTag size="small" type="info" effect="plain">
            首帧 {{ keyframeReadyCount }}/{{ allShots.length }} · {{ totalDurationSec }}s
          </ElTag>
        </div>
      </div>

      <div class="vc-bar__center">
        <ElSegmented v-model="layoutMode" :options="layoutOptions" size="small" />
        <ElSegmented v-model="filterMode" :options="filterOptions" size="small" />
      </div>

      <div class="vc-bar__right">
        <ElTooltip content="同步 MCP 或分镜台最新上传的图与视频" placement="bottom">
          <ElButton size="small" plain :loading="loading" @click="refreshEpisode">
            <Icon icon="lucide:refresh-cw" />
          </ElButton>
        </ElTooltip>

        <ElTooltip content="恢复按镜头顺序的整洁自动排版" placement="bottom">
          <ElButton size="small" plain @click="autoArrange">
            <Icon icon="lucide:layout-grid" class="btn-ic" />
            自动排版
          </ElButton>
        </ElTooltip>

        <ElButton
          size="small"
          type="primary"
          :disabled="allShots.length === 0"
          @click="openVideoLightbox({ shotId: selectedShotId ?? allShots[0]?.id, sequence: true })"
        >
          <Icon icon="lucide:play" class="btn-ic" />
          整集连播
        </ElButton>

        <ElTooltip :content="isImmersive ? '退出沉浸全屏 (Esc)' : '沉浸全屏画布'" placement="bottom">
          <ElButton size="small" plain @click="isImmersive = !isImmersive">
            <Icon :icon="isImmersive ? 'lucide:minimize-2' : 'lucide:maximize-2'" />
          </ElButton>
        </ElTooltip>

        <ElButton size="small" text @click="goStoryboard">
          去分镜台
          <Icon icon="lucide:arrow-up-right" class="btn-ic-r" />
        </ElButton>
      </div>
    </header>

    <!-- 加载 / 错误 / 无数据态 -->
    <div v-if="loading && allShots.length === 0" class="vc-state">
      <StateBlock state="loading" title="正在铺开视频节点画布..." />
    </div>
    <div v-else-if="errorMsg" class="vc-state">
      <StateBlock state="error" :title="errorMsg" action-label="重新加载" @action="initPage" />
    </div>
    <div v-else-if="!activeWorkId || !activeEpisode" class="vc-state">
      <StateBlock
        state="empty"
        title="当前还没有可展示的分镜集"
        description="先在「分镜台」创建一集分镜并拆出镜头，或通过 MCP 上传首帧与视频，即可在此画布直观编排与播放。"
        action-label="前往分镜台"
        @action="goStoryboard"
      />
    </div>
    <div v-else-if="filteredShots.length === 0" class="vc-state">
      <StateBlock
        state="empty"
        :title="filterMode === 'all' ? '本集暂无镜头' : '当前筛选条件下暂无匹配镜头'"
        description="可以切换顶部筛选条件查看全部镜头，或前往分镜台新增镜头。"
        :action-label="filterMode === 'all' ? '去分镜台拆镜' : '显示全部镜头'"
        @action="filterMode === 'all' ? goStoryboard() : (filterMode = 'all')"
      />
    </div>

    <!-- 中央无限节点画布视口 -->
    <div
      v-else
      ref="stageRef"
      :class="[
        'vc-stage',
        {
          'vc-stage--panning': isPanning,
          'vc-stage--space': spacePressed && !isPanning,
        },
      ]"
      :style="{
        backgroundPosition: `${panX}px ${panY}px`,
        backgroundSize: `${Math.max(14, 24 * zoom)}px ${Math.max(14, 24 * zoom)}px`,
      }"
      @pointerdown="onStagePointerDown"
      @wheel="onStageWheel"
    >
      <!-- 变换世界层 -->
      <div
        class="vc-world"
        :style="{
          transform: `translate3d(${panX}px, ${panY}px, 0) scale(${zoom})`,
        }"
      >
        <!-- SVG 贝塞尔连线底层 -->
        <svg
          class="vc-edges"
          :width="svgBounds.width"
          :height="svgBounds.height"
          aria-hidden="true"
        >
          <defs>
            <marker
              id="vc-arrow-muted"
              viewBox="0 0 10 10"
              refX="8"
              refY="5"
              markerWidth="6"
              markerHeight="6"
              orient="auto-start-reverse"
            >
              <path d="M 0 1 L 10 5 L 0 9 z" class="vc-arrow-fill-muted" />
            </marker>
            <marker
              id="vc-arrow-brand"
              viewBox="0 0 10 10"
              refX="8"
              refY="5"
              markerWidth="6"
              markerHeight="6"
              orient="auto-start-reverse"
            >
              <path d="M 0 1 L 10 5 L 0 9 z" class="vc-arrow-fill-brand" />
            </marker>
            <marker
              id="vc-arrow-success"
              viewBox="0 0 10 10"
              refX="8"
              refY="5"
              markerWidth="6"
              markerHeight="6"
              orient="auto-start-reverse"
            >
              <path d="M 0 1 L 10 5 L 0 9 z" class="vc-arrow-fill-success" />
            </marker>
          </defs>

          <g v-for="edge in canvasEdges" :key="edge.id">
            <path
              :d="edge.path"
              :class="[
                'vc-edge-path',
                `vc-edge-path--${edge.kind}`,
                { 'vc-edge-path--active': edge.highlight },
              ]"
              :marker-end="
                edge.kind === 'kf_to_video' && edge.highlight
                  ? 'url(#vc-arrow-success)'
                  : edge.highlight
                    ? 'url(#vc-arrow-brand)'
                    : 'url(#vc-arrow-muted)'
              "
            />
          </g>
        </svg>

        <!-- 连线中点语义标签 -->
        <div
          v-for="edge in canvasEdges"
          :key="`lbl-${edge.id}`"
          :class="[
            'vc-edge-label',
            `vc-edge-label--${edge.kind}`,
            { 'vc-edge-label--active': edge.highlight },
          ]"
          :style="{ left: `${edge.midX}px`, top: `${edge.midY}px` }"
        >
          {{ edge.label }}
        </div>

        <!-- 节点渲染层 -->
        <template v-for="box in nodeBoxes" :key="box.id">
          <!-- ==================== 节点 A：定妆参考与机位 ==================== -->
          <article
            v-if="box.kind === 'ref' && shotMap.get(box.shotId)"
            :class="[
              'cnode',
              'cnode--ref',
              {
                'cnode--selected': selectedShotId === box.shotId,
                'cnode--dragging': draggingNodeId === box.id,
              },
            ]"
            :style="{
              left: `${box.x}px`,
              top: `${box.y}px`,
              width: `${box.width}px`,
              height: `${box.height}px`,
            }"
            @click="selectedShotId = box.shotId"
          >
            <header class="cnode__head" @pointerdown="onNodeDragStart(box, $event)">
              <div class="cnode__head-left">
                <Icon icon="lucide:grip-vertical" class="cnode__grip" />
                <ElTag size="small" type="primary" effect="dark">
                  {{ formatShotCode(box.shotIndex) }}
                </ElTag>
                <span class="cnode__kind">定妆参考</span>
              </div>
              <ElTag
                size="small"
                :type="BEAT_TAG_TYPE[shotMap.get(box.shotId)!.beatType]"
                effect="plain"
              >
                {{ PLOT_BEAT_LABEL[shotMap.get(box.shotId)!.beatType] }}
              </ElTag>
            </header>

            <div class="cnode__body cnode__body--ref">
              <div v-if="(shotRefAssetsMap.get(box.shotId) ?? []).length > 0" class="ref-grid">
                <div
                  v-for="asset in (shotRefAssetsMap.get(box.shotId) ?? []).slice(0, 4)"
                  :key="asset.key"
                  class="ref-tile"
                >
                  <img
                    v-if="asset.imageUrl"
                    :src="asset.imageUrl"
                    :alt="asset.name"
                    loading="lazy"
                    @click.stop="openImagePreview(asset.imageUrl)"
                  />
                  <div v-else class="ref-tile__blank">
                    <Icon :icon="asset.kind === 'location' ? 'lucide:map-pin' : 'lucide:user'" />
                  </div>
                  <span class="ref-tile__name">{{ asset.name }}</span>
                </div>
              </div>
              <div v-else class="ref-empty">
                <Icon icon="lucide:user-round-plus" />
                <span>未绑定定妆组</span>
              </div>

              <div class="ref-specs">
                <span>{{ SHOT_SIZE_LABEL[shotMap.get(box.shotId)!.shotSize] }}</span>
                <span>{{ CAMERA_MOVE_LABEL[shotMap.get(box.shotId)!.cameraMove] }}</span>
                <span>{{ shotMap.get(box.shotId)!.durationSec }}s</span>
              </div>

              <p class="ref-action">
                {{ shotMap.get(box.shotId)!.visualAction || '暂无画面描述' }}
              </p>
            </div>

            <span class="cnode__port cnode__port--right" aria-hidden="true" />
          </article>

          <!-- ==================== 节点 B：首帧关键帧与多版 Takes ==================== -->
          <article
            v-else-if="box.kind === 'keyframe' && shotMap.get(box.shotId)"
            :class="[
              'cnode',
              'cnode--kf',
              {
                'cnode--selected': selectedShotId === box.shotId,
                'cnode--dragging': draggingNodeId === box.id,
              },
            ]"
            :style="{
              left: `${box.x}px`,
              top: `${box.y}px`,
              width: `${box.width}px`,
              height: `${box.height}px`,
            }"
            @click="selectedShotId = box.shotId"
          >
            <span class="cnode__port cnode__port--left" aria-hidden="true" />
            <span class="cnode__port cnode__port--right" aria-hidden="true" />

            <header class="cnode__head" @pointerdown="onNodeDragStart(box, $event)">
              <div class="cnode__head-left">
                <Icon icon="lucide:grip-vertical" class="cnode__grip" />
                <span class="cnode__title">{{ formatShotCode(box.shotIndex) }} · 首帧</span>
              </div>
              <div class="cnode__head-ops">
                <ElTag size="small" type="info" effect="plain">
                  {{ shotMap.get(box.shotId)!.takes.length }} 版
                </ElTag>
                <button
                  type="button"
                  class="cnode__ic-btn"
                  title="打开镜头详单"
                  @click.stop="openInspector(box.shotId)"
                >
                  <Icon icon="lucide:sliders-horizontal" />
                </button>
              </div>
            </header>

            <div class="cnode__media-frame">
              <img
                v-if="getPreferredKeyframeTake(shotMap.get(box.shotId)!)?.imageUrl"
                :src="getPreferredKeyframeTake(shotMap.get(box.shotId)!)!.imageUrl"
                :alt="shotMap.get(box.shotId)!.visualAction"
                loading="lazy"
                class="cnode__img"
                @click.stop="
                  openImagePreview(getPreferredKeyframeTake(shotMap.get(box.shotId)!)!.imageUrl)
                "
              />
              <div v-else class="cnode__blank">
                <Icon icon="lucide:image-off" />
                <span>待生成首帧</span>
              </div>

              <button
                v-if="getPreferredKeyframeTake(shotMap.get(box.shotId)!)?.imageUrl"
                type="button"
                class="cnode__float-btn"
                title="放大首帧大图"
                @click.stop="
                  openImagePreview(getPreferredKeyframeTake(shotMap.get(box.shotId)!)!.imageUrl)
                "
              >
                <Icon icon="lucide:zoom-in" />
              </button>
            </div>

            <!-- 多版 Take 快速切换条 -->
            <div class="cnode__take-strip">
              <template v-if="shotMap.get(box.shotId)!.takes.length > 0">
                <button
                  v-for="(take, tIdx) in shotMap.get(box.shotId)!.takes"
                  :key="take.id"
                  type="button"
                  :class="['take-thumb', { 'take-thumb--selected': take.selected }]"
                  :title="`${take.label}${take.selected ? '（当前入片）' : '（点击设为主版）'}`"
                  @click.stop="selectPrimaryTake({ shotId: box.shotId, takeId: take.id })"
                >
                  <img v-if="take.imageUrl" :src="take.imageUrl" :alt="take.label" loading="lazy" />
                  <span v-else class="take-thumb__ic">
                    <Icon :icon="take.videoUrl ? 'lucide:film' : 'lucide:image'" />
                  </span>
                  <span class="take-thumb__badge">
                    <Icon v-if="take.selected" icon="lucide:star" />
                    <template v-else>#{{ tIdx + 1 }}</template>
                  </span>
                </button>
              </template>
              <span v-else class="cnode__take-hint">可在分镜台或通过 MCP 抽卡生成首帧</span>
            </div>
          </article>

          <!-- ==================== 节点 C：视频成片节点（主角） ==================== -->
          <article
            v-else-if="box.kind === 'video' && shotMap.get(box.shotId)"
            :class="[
              'cnode',
              'cnode--video',
              {
                'cnode--selected': selectedShotId === box.shotId,
                'cnode--dragging': draggingNodeId === box.id,
                'cnode--has-video': Boolean(getPreferredVideoTake(shotMap.get(box.shotId)!)?.videoUrl),
                'cnode--drop-over': dragOverShotId === box.shotId,
              },
            ]"
            :style="{
              left: `${box.x}px`,
              top: `${box.y}px`,
              width: `${box.width}px`,
              height: `${box.height}px`,
            }"
            @click="selectedShotId = box.shotId"
            @dragover.prevent="dragOverShotId = box.shotId"
            @dragleave="dragOverShotId = null"
            @drop="onDropVideoToShot(shotMap.get(box.shotId)!, $event)"
          >
            <span class="cnode__port cnode__port--left" aria-hidden="true" />
            <span class="cnode__port cnode__port--top" aria-hidden="true" />
            <span class="cnode__port cnode__port--bottom" aria-hidden="true" />

            <header class="cnode__head" @pointerdown="onNodeDragStart(box, $event)">
              <div class="cnode__head-left">
                <Icon icon="lucide:grip-vertical" class="cnode__grip" />
                <span class="cnode__title">{{ formatShotCode(box.shotIndex) }} · 视频片段</span>
                <ElTag
                  v-if="getPreferredVideoTake(shotMap.get(box.shotId)!)?.videoUrl"
                  size="small"
                  type="success"
                  effect="dark"
                >
                  已出片
                </ElTag>
              </div>
              <div class="cnode__head-ops">
                <button
                  v-if="getPreferredVideoTake(shotMap.get(box.shotId)!)?.videoUrl"
                  type="button"
                  class="cnode__ic-btn"
                  title="影院灯箱大屏播放"
                  @click.stop="openVideoLightbox({ shotId: box.shotId, sequence: false })"
                >
                  <Icon icon="lucide:expand" />
                </button>
                <button
                  type="button"
                  class="cnode__ic-btn"
                  title="上传/替换视频"
                  @click.stop="triggerDirectVideoUpload(shotMap.get(box.shotId)!)"
                >
                  <Icon icon="lucide:upload" />
                </button>
                <button
                  type="button"
                  class="cnode__ic-btn"
                  title="管理全部 Take 与提示词"
                  @click.stop="openInspector(box.shotId)"
                >
                  <Icon icon="lucide:ellipsis" />
                </button>
              </div>
            </header>

            <!-- 视频播放器区域 -->
            <div class="cnode__video-stage">
              <template v-if="getPreferredVideoTake(shotMap.get(box.shotId)!)?.videoUrl">
                <video
                  :key="getPreferredVideoTake(shotMap.get(box.shotId)!)!.videoUrl!"
                  :src="getPreferredVideoTake(shotMap.get(box.shotId)!)!.videoUrl!"
                  :poster="
                    getPreferredVideoTake(shotMap.get(box.shotId)!)!.imageUrl ||
                    getPreferredKeyframeTake(shotMap.get(box.shotId)!)?.imageUrl ||
                    undefined
                  "
                  :controls="playingShotId === box.shotId"
                  :autoplay="playingShotId === box.shotId"
                  playsinline
                  preload="metadata"
                  class="cnode__video"
                  @click.stop="playingShotId = box.shotId"
                />
                <button
                  v-if="playingShotId !== box.shotId"
                  type="button"
                  class="cnode__play-overlay"
                  title="点击在画布内直接播放"
                  @click.stop="playingShotId = box.shotId"
                >
                  <span class="cnode__play-circle">
                    <Icon icon="lucide:play" />
                  </span>
                </button>
                <span class="cnode__dur-pill">{{ shotMap.get(box.shotId)!.durationSec }}s</span>
              </template>

              <!-- 尚未出视频：支持拖拽上传 + 复制 I2V 提示词 -->
              <div v-else class="cnode__video-drop">
                <Icon
                  :icon="uploadingShotId === box.shotId ? 'lucide:loader-2' : 'lucide:film'"
                  :class="['cnode__drop-ic', { 'is-spin': uploadingShotId === box.shotId }]"
                />
                <p>
                  {{
                    uploadingShotId === box.shotId
                      ? '正在上传视频至媒体库...'
                      : '拖入 MP4 / WebM 视频，或点击上传'
                  }}
                </p>
                <div class="cnode__drop-actions">
                  <ElButton
                    size="small"
                    type="primary"
                    plain
                    :loading="uploadingShotId === box.shotId"
                    @click.stop="triggerDirectVideoUpload(shotMap.get(box.shotId)!)"
                  >
                    上传视频
                  </ElButton>
                  <ElButton
                    size="small"
                    plain
                    @click.stop="copyI2vPromptForShot(shotMap.get(box.shotId)!)"
                  >
                    复制 I2V 提示词
                  </ElButton>
                </div>
              </div>
            </div>

            <!-- 底部信息与视频 Take 切换 -->
            <footer class="cnode__foot">
              <p v-if="shotMap.get(box.shotId)!.dialogue" class="cnode__quote">
                “{{ shotMap.get(box.shotId)!.dialogue }}”
              </p>
              <p v-else class="cnode__quote cnode__quote--muted">
                {{ shotMap.get(box.shotId)!.visualAction || '无对白镜头' }}
              </p>

              <div
                v-if="shotMap.get(box.shotId)!.takes.filter((t) => Boolean(t.videoUrl)).length > 1"
                class="cnode__vid-pills"
              >
                <button
                  v-for="(vtake, vi) in shotMap
                    .get(box.shotId)!
                    .takes.filter((t) => Boolean(t.videoUrl))"
                  :key="vtake.id"
                  type="button"
                  :class="['vid-pill', { 'vid-pill--active': vtake.selected }]"
                  @click.stop="selectPrimaryTake({ shotId: box.shotId, takeId: vtake.id })"
                >
                  V{{ vi + 1 }}
                </button>
              </div>
            </footer>
          </article>

          <!-- ==================== 紧凑模式：合体镜头节点 ==================== -->
          <article
            v-else-if="box.kind === 'compact' && shotMap.get(box.shotId)"
            :class="[
              'cnode',
              'cnode--compact',
              {
                'cnode--selected': selectedShotId === box.shotId,
                'cnode--dragging': draggingNodeId === box.id,
                'cnode--has-video': Boolean(getPreferredVideoTake(shotMap.get(box.shotId)!)?.videoUrl),
                'cnode--drop-over': dragOverShotId === box.shotId,
              },
            ]"
            :style="{
              left: `${box.x}px`,
              top: `${box.y}px`,
              width: `${box.width}px`,
              height: `${box.height}px`,
            }"
            @click="selectedShotId = box.shotId"
            @dragover.prevent="dragOverShotId = box.shotId"
            @dragleave="dragOverShotId = null"
            @drop="onDropVideoToShot(shotMap.get(box.shotId)!, $event)"
          >
            <span class="cnode__port cnode__port--left" aria-hidden="true" />
            <span class="cnode__port cnode__port--right" aria-hidden="true" />

            <header class="cnode__head" @pointerdown="onNodeDragStart(box, $event)">
              <div class="cnode__head-left">
                <Icon icon="lucide:grip-vertical" class="cnode__grip" />
                <ElTag size="small" type="primary" effect="dark">
                  {{ formatShotCode(box.shotIndex) }}
                </ElTag>
                <ElTag
                  size="small"
                  :type="BEAT_TAG_TYPE[shotMap.get(box.shotId)!.beatType]"
                  effect="plain"
                >
                  {{ PLOT_BEAT_LABEL[shotMap.get(box.shotId)!.beatType] }}
                </ElTag>
                <ElTag
                  v-if="getPreferredVideoTake(shotMap.get(box.shotId)!)?.videoUrl"
                  size="small"
                  type="success"
                  effect="dark"
                >
                  视频
                </ElTag>
              </div>
              <div class="cnode__head-ops">
                <button
                  type="button"
                  class="cnode__ic-btn"
                  title="大屏播放"
                  @click.stop="openVideoLightbox({ shotId: box.shotId, sequence: false })"
                >
                  <Icon icon="lucide:expand" />
                </button>
                <button
                  type="button"
                  class="cnode__ic-btn"
                  title="详单与版本管理"
                  @click.stop="openInspector(box.shotId)"
                >
                  <Icon icon="lucide:sliders-horizontal" />
                </button>
              </div>
            </header>

            <div :class="['cnode__video-stage', { 'cnode__video-stage--wide': isWideRatio }]">
              <template v-if="getPreferredVideoTake(shotMap.get(box.shotId)!)?.videoUrl">
                <video
                  :key="getPreferredVideoTake(shotMap.get(box.shotId)!)!.videoUrl!"
                  :src="getPreferredVideoTake(shotMap.get(box.shotId)!)!.videoUrl!"
                  :poster="
                    getPreferredVideoTake(shotMap.get(box.shotId)!)!.imageUrl ||
                    getPreferredKeyframeTake(shotMap.get(box.shotId)!)?.imageUrl ||
                    undefined
                  "
                  :controls="playingShotId === box.shotId"
                  :autoplay="playingShotId === box.shotId"
                  playsinline
                  preload="metadata"
                  class="cnode__video"
                  @click.stop="playingShotId = box.shotId"
                />
                <button
                  v-if="playingShotId !== box.shotId"
                  type="button"
                  class="cnode__play-overlay"
                  @click.stop="playingShotId = box.shotId"
                >
                  <span class="cnode__play-circle">
                    <Icon icon="lucide:play" />
                  </span>
                </button>
              </template>
              <img
                v-else-if="getPreferredKeyframeTake(shotMap.get(box.shotId)!)?.imageUrl"
                :src="getPreferredKeyframeTake(shotMap.get(box.shotId)!)!.imageUrl"
                :alt="shotMap.get(box.shotId)!.visualAction"
                loading="lazy"
                class="cnode__img"
                @click.stop="
                  openImagePreview(getPreferredKeyframeTake(shotMap.get(box.shotId)!)!.imageUrl)
                "
              />
              <div v-else class="cnode__blank">
                <Icon icon="lucide:clapperboard" />
                <span>待生成首帧 / 视频</span>
              </div>

              <span class="cnode__dur-pill">
                {{ shotMap.get(box.shotId)!.durationSec }}s ·
                {{ SHOT_SIZE_LABEL[shotMap.get(box.shotId)!.shotSize] }}
              </span>
            </div>

            <footer class="cnode__foot cnode__foot--compact">
              <div class="compact-refs">
                <span
                  v-for="asset in (shotRefAssetsMap.get(box.shotId) ?? []).slice(0, 3)"
                  :key="asset.key"
                  class="compact-avatar"
                  :title="asset.name"
                >
                  <img v-if="asset.imageUrl" :src="asset.imageUrl" :alt="asset.name" />
                  <Icon v-else icon="lucide:user" />
                </span>
                <span class="compact-meta">
                  {{ CAMERA_MOVE_LABEL[shotMap.get(box.shotId)!.cameraMove] }} ·
                  {{ shotMap.get(box.shotId)!.takes.length }} 版
                </span>
                <ElButton
                  v-if="!getPreferredVideoTake(shotMap.get(box.shotId)!)?.videoUrl"
                  size="small"
                  text
                  type="primary"
                  @click.stop="triggerDirectVideoUpload(shotMap.get(box.shotId)!)"
                >
                  + 上传视频
                </ElButton>
              </div>
              <p class="cnode__quote">
                {{
                  shotMap.get(box.shotId)!.dialogue
                    ? `“${shotMap.get(box.shotId)!.dialogue}”`
                    : shotMap.get(box.shotId)!.visualAction || '暂无描述'
                }}
              </p>
            </footer>
          </article>
        </template>
      </div>

      <!-- 左下角缩放与操作提示浮岛 -->
      <div class="vc-hud-bottom">
        <div class="vc-zoom-pill">
          <ElButton size="small" text @click="stepZoom(-0.12)" aria-label="缩小画布">
            <Icon icon="lucide:minus" />
          </ElButton>
          <button type="button" class="vc-zoom-val" title="恢复 100%" @click="resetZoom100">
            {{ Math.round(zoom * 100) }}%
          </button>
          <ElButton size="small" text @click="stepZoom(0.12)" aria-label="放大画布">
            <Icon icon="lucide:plus" />
          </ElButton>
          <span class="vc-zoom-sep" />
          <ElTooltip content="适应画布视野" placement="top">
            <ElButton size="small" text @click="fitToView">
              <Icon icon="lucide:scan" />
            </ElButton>
          </ElTooltip>
        </div>

        <span class="vc-hint">
          拖动空白平移 · 滚轮缩放 · 拖动节点顶部自由摆位 · 拖入 MP4 直传视频
        </span>
      </div>
    </div>

    <!-- 影院灯箱 / 整集连播播放器 -->
    <VideoLightboxDialog
      v-model="lightboxOpen"
      :episode="activeEpisode"
      :initial-shot-id="lightboxShotId"
      :initial-take-id="lightboxTakeId"
      :sequence-mode="lightboxSequenceMode"
      :lore-map="loreMap"
      @select-primary-take="selectPrimaryTake"
      @open-inspector="openInspector"
    />

    <!-- 右侧镜头详单抽屉 -->
    <CanvasInspectorDrawer
      v-model="inspectorOpen"
      :work-id="activeWorkId"
      :shot="inspectorShot"
      :shot-index="inspectorShotIndex"
      :refs="inspectorShot ? (shotRefAssetsMap.get(inspectorShot.id) ?? []) : []"
      :style-bible="styleBible"
      :lore-map="loreMap"
      :group-map="groupMap"
      :saving="saving"
      @save-prompt="saveShotPrompt"
      @select-take="selectPrimaryTake"
      @append-take="appendShotTake"
      @delete-take="deleteShotTake"
      @open-video-lightbox="
        (p) => openVideoLightbox({ shotId: p.shotId, takeId: p.takeId, sequence: false })
      "
      @open-image-preview="openImagePreview"
      @go-storyboard="goStoryboard"
    />

    <!-- 首帧大图预览 -->
    <ElImageViewer
      v-if="imagePreviewOpen"
      :url-list="imagePreviewUrls"
      :initial-index="imagePreviewIndex"
      teleported
      hide-on-click-modal
      @close="imagePreviewOpen = false"
    />
  </div>
</template>

<style scoped lang="scss">
.vcanvas-page {
  position: relative;
  display: flex;
  flex-direction: column;
  width: 100%;
  height: 100%;
  min-height: 0;
  overflow: hidden;
  background: var(--color-bg-canvas);
}

.vcanvas-page--immersive {
  position: fixed;
  inset: 0;
  z-index: 40;
}

/* ── 顶部控制栏 ── */
.vc-bar {
  position: relative;
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
  padding: 0.6rem 1rem;
  background: color-mix(in srgb, var(--color-bg-surface) 92%, transparent);
  border-bottom: 1px solid var(--color-border);
  backdrop-filter: blur(12px);
}

.vc-bar__left,
.vc-bar__center,
.vc-bar__right {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.vc-brand {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.94rem;
  font-weight: 600;
  color: var(--color-text-primary);
  margin-right: 0.2rem;
}

.vc-brand__ic {
  width: 1.05rem;
  height: 1.05rem;
  color: var(--color-brand);
}

.vc-stats {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
}

.vc-state {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 2rem;
}

/* ── 无限画布视口 ── */
.vc-stage {
  position: relative;
  flex: 1;
  min-height: 0;
  overflow: hidden;
  user-select: none;
  cursor: grab;
  background-color: var(--color-bg-canvas);
  background-image: radial-gradient(
    circle,
    color-mix(in srgb, var(--color-border-strong) 85%, transparent) 1.15px,
    transparent 1.15px
  );
}

.vc-stage--space {
  cursor: grab;
}

.vc-stage--panning {
  cursor: grabbing;
}

.vc-world {
  position: absolute;
  top: 0;
  left: 0;
  transform-origin: 0 0;
  will-change: transform;
}

/* ── SVG 连线层 ── */
.vc-edges {
  position: absolute;
  top: 0;
  left: 0;
  pointer-events: none;
  overflow: visible;
}

.vc-arrow-fill-muted {
  fill: var(--color-border-strong);
}

.vc-arrow-fill-brand {
  fill: var(--color-brand);
}

.vc-arrow-fill-success {
  fill: var(--color-success);
}

.vc-edge-path {
  fill: none;
  stroke: var(--color-border-strong);
  stroke-width: 2;
  transition: stroke 0.16s ease, stroke-width 0.16s ease;
}

.vc-edge-path--ref_to_kf {
  stroke-dasharray: 5 4;
}

.vc-edge-path--sequence {
  stroke-dasharray: 7 5;
  stroke: color-mix(in srgb, var(--color-accent) 55%, var(--color-border-strong));
}

.vc-edge-path--active {
  stroke: var(--color-brand);
  stroke-width: 2.5;
}

.vc-edge-path--kf_to_video.vc-edge-path--active {
  stroke: var(--color-success);
}

.vc-edge-label {
  position: absolute;
  transform: translate(-50%, -50%);
  padding: 0.14rem 0.48rem;
  border-radius: var(--radius-pill);
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  color: var(--color-text-secondary);
  font-size: 0.7rem;
  font-weight: 500;
  white-space: nowrap;
  pointer-events: none;
  box-shadow: var(--shadow-xs);
}

.vc-edge-label--active {
  border-color: var(--color-brand);
  color: var(--color-brand);
}

.vc-edge-label--kf_to_video.vc-edge-label--active {
  border-color: color-mix(in srgb, var(--color-success) 55%, var(--color-border));
  color: var(--color-success);
}

/* ── 通用节点壳体 ── */
.cnode {
  position: absolute;
  display: flex;
  flex-direction: column;
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow-sm);
  cursor: default;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.cnode:hover {
  border-color: var(--color-border-strong);
  box-shadow: var(--shadow-md);
}

.cnode--selected {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 2px var(--color-brand-soft), var(--shadow-md);
  z-index: 3;
}

.cnode--dragging {
  z-index: 5;
  box-shadow: var(--shadow-lg);
}

.cnode--has-video {
  border-color: color-mix(in srgb, var(--color-success) 42%, var(--color-border));
}

.cnode--drop-over {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 3px var(--color-brand-soft);
}

/* 节点接线端口圆点 */
.cnode__port {
  position: absolute;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: var(--color-bg-surface);
  border: 2px solid var(--color-border-strong);
  pointer-events: none;
}

.cnode--selected .cnode__port {
  border-color: var(--color-brand);
}

.cnode__port--left {
  left: -5px;
  top: 48%;
  transform: translateY(-50%);
}

.cnode__port--right {
  right: -5px;
  top: 48%;
  transform: translateY(-50%);
}

.cnode__port--top {
  top: -5px;
  left: 50%;
  transform: translateX(-50%);
}

.cnode__port--bottom {
  bottom: -5px;
  left: 50%;
  transform: translateX(-50%);
}

.cnode__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
  padding: 0.5rem 0.65rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-soft);
  border-radius: var(--radius-md) var(--radius-md) 0 0;
  cursor: move;
}

.cnode__head-left {
  display: flex;
  align-items: center;
  gap: 0.35rem;
  min-width: 0;
}

.cnode__grip {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-text-secondary);
  flex-shrink: 0;
}

.cnode__kind,
.cnode__title {
  font-size: 0.8rem;
  font-weight: 600;
  color: var(--color-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.cnode__head-ops {
  display: flex;
  align-items: center;
  gap: 0.25rem;
  flex-shrink: 0;
}

.cnode__ic-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border: 0;
  border-radius: var(--radius-xs);
  background: transparent;
  color: var(--color-text-secondary);
  cursor: pointer;
}

.cnode__ic-btn:hover {
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
}

/* ── 节点 A：定妆参考 ── */
.cnode__body--ref {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding: 0.65rem;
  min-height: 0;
}

.ref-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.4rem;
}

.ref-tile {
  position: relative;
  aspect-ratio: 1 / 1;
  border-radius: var(--radius-xs);
  overflow: hidden;
  background: var(--color-bg-soft);
  border: 1px solid var(--color-border);
}

.ref-tile img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  cursor: zoom-in;
}

.ref-tile__blank {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--color-text-secondary);
}

.ref-tile__name {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 0.14rem 0.3rem;
  font-size: 0.68rem;
  color: var(--color-on-brand);
  background: linear-gradient(transparent, rgba(0, 0, 0, 0.72));
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ref-empty {
  flex: 0 0 92px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.3rem;
  border: 1px dashed var(--color-border-strong);
  border-radius: var(--radius-sm);
  color: var(--color-text-secondary);
  font-size: 0.76rem;
}

.ref-specs {
  display: flex;
  flex-wrap: wrap;
  gap: 0.3rem;
}

.ref-specs span {
  padding: 0.12rem 0.42rem;
  border-radius: var(--radius-xs);
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-size: 0.72rem;
}

.ref-action {
  margin: 0;
  font-size: 0.76rem;
  line-height: 1.45;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

/* ── 节点 B：首帧与多版 Takes ── */
.cnode__media-frame {
  position: relative;
  flex: 1;
  min-height: 0;
  background: var(--color-bg-elevated);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.cnode__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  cursor: zoom-in;
}

.cnode__blank {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.35rem;
  color: var(--color-text-secondary);
  font-size: 0.78rem;
}

.cnode__blank svg {
  width: 1.5rem;
  height: 1.5rem;
}

.cnode__float-btn {
  position: absolute;
  right: 0.45rem;
  bottom: 0.45rem;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 0;
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--color-bg-elevated) 75%, transparent);
  color: var(--color-on-brand);
  cursor: pointer;
  backdrop-filter: blur(6px);
}

.cnode__take-strip {
  display: flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.45rem 0.55rem;
  border-top: 1px solid var(--color-border);
  background: var(--color-bg-soft);
  border-radius: 0 0 var(--radius-md) var(--radius-md);
  overflow-x: auto;
  min-height: 54px;
}

.take-thumb {
  position: relative;
  flex-shrink: 0;
  width: 38px;
  height: 40px;
  padding: 0;
  border: 1.5px solid var(--color-border);
  border-radius: var(--radius-xs);
  overflow: hidden;
  background: var(--color-bg-surface);
  cursor: pointer;
}

.take-thumb--selected {
  border-color: var(--color-brand);
}

.take-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.take-thumb__ic {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  color: var(--color-text-secondary);
}

.take-thumb__badge {
  position: absolute;
  right: 1px;
  bottom: 1px;
  padding: 0 3px;
  border-radius: 3px;
  background: color-mix(in srgb, var(--color-bg-elevated) 78%, transparent);
  color: var(--color-on-brand);
  font-size: 0.62rem;
  line-height: 1.25;
}

.take-thumb--selected .take-thumb__badge {
  background: var(--color-brand);
}

.cnode__take-hint {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

/* ── 节点 C：视频成片 ── */
.cnode__video-stage {
  position: relative;
  flex: 1;
  min-height: 0;
  background: var(--color-bg-elevated);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.cnode__video {
  width: 100%;
  height: 100%;
  object-fit: contain;
  background: var(--color-bg-elevated);
}

.cnode__play-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 0;
  background: rgba(0, 0, 0, 0.22);
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.cnode__play-overlay:hover {
  background: rgba(0, 0, 0, 0.34);
}

.cnode__play-circle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 48px;
  height: 48px;
  border-radius: 50%;
  background: color-mix(in srgb, var(--color-brand) 92%, transparent);
  color: var(--color-on-brand);
  box-shadow: var(--shadow-md);
}

.cnode__play-circle svg {
  width: 1.35rem;
  height: 1.35rem;
  margin-left: 2px;
}

.cnode__dur-pill {
  position: absolute;
  left: 0.45rem;
  bottom: 0.45rem;
  padding: 0.14rem 0.45rem;
  border-radius: var(--radius-xs);
  background: color-mix(in srgb, var(--color-bg-elevated) 78%, transparent);
  color: var(--color-on-brand);
  font-size: 0.7rem;
  pointer-events: none;
}

.cnode__video-drop {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.55rem;
  padding: 1rem;
  text-align: center;
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
}

.cnode__drop-ic {
  width: 1.8rem;
  height: 1.8rem;
  color: var(--color-brand);
}

.cnode__video-drop p {
  margin: 0;
  font-size: 0.78rem;
  line-height: 1.45;
}

.cnode__drop-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 0.4rem;
}

.cnode__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.45rem;
  padding: 0.5rem 0.65rem;
  border-top: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  border-radius: 0 0 var(--radius-md) var(--radius-md);
  min-height: 52px;
}

.cnode__foot--compact {
  flex-direction: column;
  align-items: stretch;
  gap: 0.35rem;
}

.cnode__quote {
  margin: 0;
  font-size: 0.76rem;
  line-height: 1.4;
  color: var(--color-text-primary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.cnode__quote--muted {
  color: var(--color-text-secondary);
}

.cnode__vid-pills {
  display: flex;
  align-items: center;
  gap: 0.25rem;
  flex-shrink: 0;
}

.vid-pill {
  padding: 0.14rem 0.4rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-xs);
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-size: 0.7rem;
  cursor: pointer;
}

.vid-pill--active {
  border-color: var(--color-success);
  background: color-mix(in srgb, var(--color-success) 16%, transparent);
  color: var(--color-success);
  font-weight: 600;
}

/* ── 紧凑模式底部头像栏 ── */
.compact-refs {
  display: flex;
  align-items: center;
  gap: 0.35rem;
}

.compact-avatar {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  overflow: hidden;
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--color-text-secondary);
}

.compact-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.compact-meta {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
  margin-right: auto;
}

/* ── 左下角缩放 HUD ── */
.vc-hud-bottom {
  position: absolute;
  left: 1rem;
  bottom: 1rem;
  z-index: 9;
  display: flex;
  align-items: center;
  gap: 0.65rem;
  pointer-events: none;
}

.vc-zoom-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.1rem;
  padding: 0.2rem 0.35rem;
  border-radius: var(--radius-pill);
  background: color-mix(in srgb, var(--color-bg-surface) 92%, transparent);
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow-sm);
  backdrop-filter: blur(10px);
  pointer-events: auto;
}

.vc-zoom-val {
  min-width: 46px;
  border: 0;
  background: transparent;
  color: var(--color-text-primary);
  font-size: 0.78rem;
  font-weight: 600;
  cursor: pointer;
}

.vc-zoom-sep {
  width: 1px;
  height: 14px;
  background: var(--color-border);
  margin: 0 0.15rem;
}

.vc-hint {
  padding: 0.3rem 0.65rem;
  border-radius: var(--radius-pill);
  background: color-mix(in srgb, var(--color-bg-surface) 85%, transparent);
  border: 1px solid var(--color-border);
  color: var(--color-text-secondary);
  font-size: 0.74rem;
  backdrop-filter: blur(8px);
}

.btn-ic {
  margin-right: 0.3rem;
}

.btn-ic-r {
  margin-left: 0.2rem;
}

.is-spin {
  animation: vc-spin 1s linear infinite;
}

@keyframes vc-spin {
  from {
    transform: rotate(0deg);
  }
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 960px) {
  .vc-hint {
    display: none;
  }
}
</style>
