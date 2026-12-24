<script setup lang="ts">
/**
 * 基于 AntV G6 v5 的关系图谱组件：
 * - 复用于「人物关系图谱」与「世界观设定全图谱」
 * - 自动读取当前主题 CSS 变量（浅色 / 纸张 / 深色），切换主题实时重绘
 * - 支持拖拽画布、滚轮缩放、拖拽节点、悬停高亮关联、点击选中节点、力导向/环形布局切换
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import { Graph } from '@antv/g6'
import { ElSegmented } from 'element-plus'
import { useThemeStore } from '../stores/theme'
import type { LoreKind } from '../types/lore'
import type { RelationCategory } from '../types/relation'

export interface GraphNodeItem {
  id: string
  name: string
  kind: LoreKind
  subtitle?: string
  pinned?: boolean
}

export interface GraphEdgeItem {
  id: string
  source: string
  target: string
  label: string
  category: RelationCategory
}

const props = withDefaults(
  defineProps<{
    nodes: GraphNodeItem[]
    edges: GraphEdgeItem[]
    selectedId?: string | null
    height?: string
    showKindLegend?: boolean
  }>(),
  {
    selectedId: null,
    height: '540px',
    showKindLegend: false,
  },
)

const emit = defineEmits<{
  selectNode: [id: string]
}>()

const themeStore = useThemeStore()
const containerRef = ref<HTMLElement | null>(null)
const layoutMode = ref<'force' | 'circular'>('force')

const layoutOptions = [
  { label: '力导向', value: 'force' },
  { label: '环形', value: 'circular' },
]

let graph: Graph | null = null
let resizeObserver: ResizeObserver | null = null

const readCssVar = (name: string, fallback: string) => {
  if (typeof window === 'undefined') return fallback
  const val = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return val || fallback
}

const getPalette = () => {
  const brand = readCssVar('--color-brand', '#4338ca')
  const accent = readCssVar('--color-accent', '#0d9488')
  const warning = readCssVar('--color-warning', '#d97706')
  const danger = readCssVar('--color-danger', '#dc2626')
  const textPrimary = readCssVar('--color-text-primary', '#111827')
  const textSecondary = readCssVar('--color-text-secondary', '#5f6672')
  const surface = readCssVar('--color-bg-surface', '#ffffff')
  const canvas = readCssVar('--color-bg-canvas', '#f8f9fb')
  const border = readCssVar('--color-border-strong', 'rgba(17,24,39,0.16)')

  const kindColor: Record<LoreKind, string> = {
    character: brand,
    location: accent,
    faction: danger,
    item: warning,
    rule: '#6366f1',
  }

  const categoryColor: Record<RelationCategory, string> = {
    ally: accent,
    rival: danger,
    secret: warning,
    belong: brand,
    other: textSecondary,
  }

  return {
    brand,
    accent,
    warning,
    danger,
    textPrimary,
    textSecondary,
    surface,
    canvas,
    border,
    kindColor,
    categoryColor,
  }
}

const destroyGraph = () => {
  if (graph) {
    graph.destroy()
    graph = null
  }
}

const buildGraph = async () => {
  const el = containerRef.value
  if (!el) return
  destroyGraph()

  if (props.nodes.length === 0) return

  const palette = getPalette()
  const width = Math.max(320, el.clientWidth)
  const height = Math.max(320, el.clientHeight)

  const nodeIdSet = new Set(props.nodes.map((n) => n.id))
  const validEdges = props.edges.filter((e) => nodeIdSet.has(e.source) && nodeIdSet.has(e.target))

  const g6Data = {
    nodes: props.nodes.map((n) => ({
      id: n.id,
      data: {
        label: n.name,
        kind: n.kind,
        shortText: n.name.slice(0, 1),
        color: palette.kindColor[n.kind] ?? palette.brand,
        selected: n.id === props.selectedId,
      },
    })),
    edges: validEdges.map((e) => ({
      // G6 v5 中节点与边共享元素 ID 空间，边 ID 必须加前缀避免与节点 ID 冲突
      id: `edge-${e.id}`,
      source: e.source,
      target: e.target,
      data: {
        label: e.label,
        color: palette.categoryColor[e.category] ?? palette.textSecondary,
      },
    })),
  }

  const layout =
    layoutMode.value === 'circular'
      ? {
          type: 'circular',
          radius: Math.min(width, height) * 0.32,
          divisions: 1,
        }
      : {
          type: 'd3-force',
          link: { distance: 155 },
          manyBody: { strength: -420 },
          collide: { radius: 42 },
          center: { x: width / 2, y: height / 2 },
        }

  graph = new Graph({
    container: el,
    width,
    height,
    autoFit: 'view',
    padding: [42, 42, 42, 42],
    data: g6Data,
    layout,
    node: {
      type: 'circle',
      style: {
        size: (d) => (d.data?.selected ? 48 : 40),
        fill: (d) => String(d.data?.color ?? palette.brand),
        stroke: (d) => (d.data?.selected ? palette.textPrimary : palette.surface),
        lineWidth: (d) => (d.data?.selected ? 3 : 2),
        iconText: (d) => String(d.data?.shortText ?? ''),
        iconFill: '#ffffff',
        iconFontSize: 15,
        iconFontWeight: 700,
        labelText: (d) => String(d.data?.label ?? ''),
        labelFill: palette.textPrimary,
        labelFontSize: 12,
        labelFontWeight: 600,
        labelPlacement: 'bottom',
        labelOffsetY: 6,
        cursor: 'pointer',
      },
      state: {
        active: {
          halo: true,
          haloStrokeOpacity: 0.25,
          haloLineWidth: 10,
        },
        inactive: {
          opacity: 0.35,
        },
      },
    },
    edge: {
      type: 'quadratic',
      style: {
        stroke: (d) => String(d.data?.color ?? palette.textSecondary),
        lineWidth: 1.6,
        strokeOpacity: 0.72,
        endArrow: true,
        endArrowSize: 7,
        labelText: (d) => String(d.data?.label ?? ''),
        labelFill: palette.textSecondary,
        labelFontSize: 11,
        labelBackground: true,
        labelBackgroundFill: palette.surface,
        labelBackgroundRadius: 4,
        labelPadding: [2, 5],
        labelAutoRotate: false,
      },
      state: {
        active: {
          lineWidth: 2.6,
          strokeOpacity: 1,
        },
        inactive: {
          strokeOpacity: 0.16,
        },
      },
    },
    behaviors: [
      'drag-canvas',
      'zoom-canvas',
      'drag-element',
      {
        type: 'hover-activate',
        degree: 1,
        state: 'active',
        inactiveState: 'inactive',
      },
    ],
  })

  graph.on('node:click', (evt: unknown) => {
    const id = (evt as { target?: { id?: string } })?.target?.id
    if (id) emit('selectNode', String(id))
  })

  await graph.render()
}

const fitView = () => {
  void graph?.fitView()
}

const zoomBy = (ratio: number) => {
  void graph?.zoomBy(ratio)
}

onMounted(() => {
  void buildGraph()
  if (containerRef.value && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      if (graph && containerRef.value) {
        graph.setSize(containerRef.value.clientWidth, containerRef.value.clientHeight)
      }
    })
    resizeObserver.observe(containerRef.value)
  }
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  destroyGraph()
})

watch(
  [() => props.nodes, () => props.edges, () => props.selectedId, layoutMode, () => themeStore.currentTheme],
  () => {
    void buildGraph()
  },
  { deep: true },
)
</script>

<template>
  <div class="graph-shell surface" :style="{ height }">
    <div class="graph-toolbar">
      <ElSegmented v-model="layoutMode" :options="layoutOptions" size="small" />
      <div class="graph-toolbar__btns">
        <button class="icon-btn icon-btn--sm" type="button" title="放大" @click="zoomBy(1.2)">
          <Icon icon="lucide:zoom-in" />
        </button>
        <button class="icon-btn icon-btn--sm" type="button" title="缩小" @click="zoomBy(0.82)">
          <Icon icon="lucide:zoom-out" />
        </button>
        <button class="icon-btn icon-btn--sm" type="button" title="自适应画布" @click="fitView">
          <Icon icon="lucide:maximize-2" />
        </button>
      </div>
    </div>

    <div ref="containerRef" class="graph-canvas" />

    <div class="graph-legend">
      <template v-if="showKindLegend">
        <span class="legend-item"><i class="dot-c dot-c--char" />人物</span>
        <span class="legend-item"><i class="dot-c dot-c--loc" />地点</span>
        <span class="legend-item"><i class="dot-c dot-c--fac" />势力</span>
        <span class="legend-item"><i class="dot-c dot-c--item" />道具</span>
        <span class="legend-item"><i class="dot-c dot-c--rule" />规则</span>
        <span class="legend-sep" />
      </template>
      <span class="legend-item"><i class="line-c line-c--ally" />同盟</span>
      <span class="legend-item"><i class="line-c line-c--rival" />敌对</span>
      <span class="legend-item"><i class="line-c line-c--secret" />隐秘</span>
      <span class="legend-item"><i class="line-c line-c--belong" />归属</span>
      <span class="legend-tip">拖拽节点 · 滚轮缩放 · 点击查看档案</span>
    </div>
  </div>
</template>

<style scoped lang="scss">
.graph-shell {
  position: relative;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--color-bg-surface);
}

.graph-toolbar {
  position: absolute;
  top: 0.75rem;
  left: 0.75rem;
  right: 0.75rem;
  z-index: 5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  pointer-events: none;
}

.graph-toolbar > * {
  pointer-events: auto;
}

.graph-toolbar__btns {
  display: inline-flex;
  align-items: center;
  gap: 0.2rem;
  padding: 0.2rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: color-mix(in srgb, var(--color-bg-surface) 90%, transparent);
  backdrop-filter: blur(8px);
}

.graph-canvas {
  flex: 1;
  width: 100%;
  min-height: 0;
}

.graph-legend {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem 0.85rem;
  padding: 0.5rem 0.9rem;
  border-top: 1px solid var(--color-border);
  background: var(--color-bg-canvas);
  font-size: 0.74rem;
  color: var(--color-text-secondary);
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
}

.legend-sep {
  width: 1px;
  height: 0.75rem;
  background: var(--color-border-strong);
}

.legend-tip {
  margin-left: auto;
  opacity: 0.75;
}

.dot-c {
  width: 0.52rem;
  height: 0.52rem;
  border-radius: 999px;
}

.dot-c--char {
  background: var(--color-brand);
}
.dot-c--loc {
  background: var(--color-accent);
}
.dot-c--fac {
  background: var(--color-danger);
}
.dot-c--item {
  background: var(--color-warning);
}
.dot-c--rule {
  background: #6366f1;
}

.line-c {
  width: 0.85rem;
  height: 2px;
  border-radius: 2px;
}

.line-c--ally {
  background: var(--color-accent);
}
.line-c--rival {
  background: var(--color-danger);
}
.line-c--secret {
  background: var(--color-warning);
}
.line-c--belong {
  background: var(--color-brand);
}
</style>
