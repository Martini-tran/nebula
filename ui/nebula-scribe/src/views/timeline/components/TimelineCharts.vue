<script setup lang="ts">
/**
 * 时间线可视化分析视图（基于 Apache ECharts）：
 * 1. 故事线脉络泳道图：横轴为故事时间序、纵轴为 4 条故事线，连线串联因果，点击节点可编辑事件；
 * 2. 故事线事件占比环形图；
 * 3. 涉及设定/人物出场频次柱状图。
 * 自动跟随 浅色 / 纸张 / 深色 主题令牌与容器尺寸变化。
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { useThemeStore } from '../../../stores/theme'
import type { LoreEntry } from '../../../types/lore'
import {
  TIMELINE_TRACK_LABEL,
  type TimelineEvent,
  type TimelineTrack,
} from '../../../types/timeline'

const props = defineProps<{
  events: TimelineEvent[]
  loreEntries: LoreEntry[]
}>()

const emit = defineEmits<{
  selectEvent: [event: TimelineEvent]
}>()

const themeStore = useThemeStore()

const swimlaneEl = ref<HTMLElement | null>(null)
const pieEl = ref<HTMLElement | null>(null)
const barEl = ref<HTMLElement | null>(null)

let swimlaneChart: echarts.ECharts | null = null
let pieChart: echarts.ECharts | null = null
let barChart: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

const TRACK_ORDER: TimelineTrack[] = ['main', 'sub', 'hidden', 'flashback']

const readCssVar = (name: string, fallback: string) => {
  if (typeof window === 'undefined') return fallback
  const val = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return val || fallback
}

const getColors = () => ({
  brand: readCssVar('--color-brand', '#4338ca'),
  accent: readCssVar('--color-accent', '#0d9488'),
  warning: readCssVar('--color-warning', '#d97706'),
  danger: readCssVar('--color-danger', '#dc2626'),
  textPrimary: readCssVar('--color-text-primary', '#111827'),
  textSecondary: readCssVar('--color-text-secondary', '#5f6672'),
  surface: readCssVar('--color-bg-surface', '#ffffff'),
  border: readCssVar('--color-border', 'rgba(17,24,39,0.09)'),
})

const renderCharts = () => {
  const c = getColors()
  const trackColor: Record<TimelineTrack, string> = {
    main: c.brand,
    sub: c.accent,
    hidden: c.warning,
    flashback: c.textSecondary,
  }

  // 1. 故事线脉络泳道图
  if (swimlaneEl.value) {
    if (!swimlaneChart) {
      swimlaneChart = echarts.init(swimlaneEl.value)
      swimlaneChart.on('click', (params) => {
        const idx = params.dataIndex
        if (typeof idx === 'number' && props.events[idx]) {
          emit('selectEvent', props.events[idx]!)
        }
      })
    }

    const xLabels = props.events.map((e, i) => `${i + 1}. ${e.timeLabel}`)
    const lineData = props.events.map((e, i) => ({
      value: [i, TRACK_ORDER.indexOf(e.track)],
      event: e,
      itemStyle: { color: trackColor[e.track] },
    }))

    swimlaneChart.setOption({
      backgroundColor: 'transparent',
      tooltip: {
        trigger: 'item',
        backgroundColor: c.surface,
        borderColor: c.border,
        textStyle: { color: c.textPrimary, fontSize: 12 },
        formatter: (params: unknown) => {
          const p = params as { data?: { event?: TimelineEvent } }
          const ev = p.data?.event
          if (!ev) return ''
          const sum = ev.summary ? `<div style="margin-top:4px;max-width:240px;white-space:normal;color:${c.textSecondary}">${ev.summary}</div>` : ''
          return `<div style="font-weight:700">${ev.title}</div><div style="font-size:11px;color:${c.textSecondary}">${ev.timeLabel} · ${TIMELINE_TRACK_LABEL[ev.track]}</div>${sum}`
        },
      },
      grid: { top: 28, right: 24, bottom: 52, left: 64 },
      xAxis: {
        type: 'category',
        data: xLabels,
        axisLine: { lineStyle: { color: c.border } },
        axisLabel: {
          color: c.textSecondary,
          fontSize: 11,
          interval: 0,
          rotate: xLabels.length > 6 ? 18 : 0,
          width: 110,
          overflow: 'truncate',
        },
        splitLine: { show: true, lineStyle: { color: c.border, type: 'dashed' } },
      },
      yAxis: {
        type: 'category',
        data: TRACK_ORDER.map((t) => TIMELINE_TRACK_LABEL[t]),
        inverse: true,
        axisLine: { lineStyle: { color: c.border } },
        axisLabel: { color: c.textPrimary, fontWeight: 600, fontSize: 12 },
        splitLine: { show: true, lineStyle: { color: c.border } },
      },
      series: [
        {
          type: 'line',
          smooth: 0.25,
          symbol: 'circle',
          symbolSize: 16,
          lineStyle: { color: c.border, width: 2, type: 'solid' },
          label: {
            show: true,
            position: 'top',
            distance: 8,
            color: c.textPrimary,
            fontSize: 11,
            fontWeight: 600,
            formatter: (params: unknown) => {
              const p = params as { data?: { event?: TimelineEvent } }
              const title = p.data?.event?.title ?? ''
              return title.length > 10 ? `${title.slice(0, 10)}…` : title
            },
          },
          data: lineData,
        },
      ],
    })
  }

  // 2. 故事线分布环形图
  if (pieEl.value) {
    if (!pieChart) pieChart = echarts.init(pieEl.value)
    const counts = TRACK_ORDER.map((track) => ({
      name: TIMELINE_TRACK_LABEL[track],
      value: props.events.filter((e) => e.track === track).length,
      itemStyle: { color: trackColor[track] },
    })).filter((d) => d.value > 0)

    pieChart.setOption({
      backgroundColor: 'transparent',
      tooltip: {
        trigger: 'item',
        backgroundColor: c.surface,
        borderColor: c.border,
        textStyle: { color: c.textPrimary, fontSize: 12 },
      },
      legend: {
        bottom: 0,
        textStyle: { color: c.textSecondary, fontSize: 12 },
        itemWidth: 10,
        itemHeight: 10,
      },
      series: [
        {
          type: 'pie',
          radius: ['48%', '72%'],
          center: ['50%', '44%'],
          itemStyle: { borderRadius: 4, borderColor: c.surface, borderWidth: 2 },
          label: { color: c.textPrimary, fontSize: 12, formatter: '{b} {c}' },
          data: counts,
        },
      ],
    })
  }

  // 3. 人物/设定在时间线上的出场频次
  if (barEl.value) {
    if (!barChart) barChart = echarts.init(barEl.value)
    const loreMap = new Map(props.loreEntries.map((l) => [String(l.id), l.name]))
    const freq = new Map<string, number>()
    for (const ev of props.events) {
      for (const lid of ev.loreIds) {
        const name = loreMap.get(String(lid))
        if (name) freq.set(name, (freq.get(name) ?? 0) + 1)
      }
    }
    const sorted = [...freq.entries()].sort((a, b) => a[1] - b[1]).slice(-8)

    barChart.setOption({
      backgroundColor: 'transparent',
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        backgroundColor: c.surface,
        borderColor: c.border,
        textStyle: { color: c.textPrimary, fontSize: 12 },
      },
      grid: { top: 12, right: 24, bottom: 24, left: 76 },
      xAxis: {
        type: 'value',
        minInterval: 1,
        axisLabel: { color: c.textSecondary, fontSize: 11 },
        splitLine: { lineStyle: { color: c.border, type: 'dashed' } },
      },
      yAxis: {
        type: 'category',
        data: sorted.map(([name]) => name),
        axisLine: { lineStyle: { color: c.border } },
        axisLabel: { color: c.textPrimary, fontSize: 12 },
      },
      series: [
        {
          type: 'bar',
          barMaxWidth: 18,
          itemStyle: { color: c.brand, borderRadius: [0, 4, 4, 0] },
          label: { show: true, position: 'right', color: c.textSecondary, fontSize: 11 },
          data: sorted.map(([, count]) => count),
        },
      ],
    })
  }
}

const resizeAll = () => {
  swimlaneChart?.resize()
  pieChart?.resize()
  barChart?.resize()
}

onMounted(() => {
  renderCharts()
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(resizeAll)
    if (swimlaneEl.value) resizeObserver.observe(swimlaneEl.value)
    if (pieEl.value) resizeObserver.observe(pieEl.value)
    if (barEl.value) resizeObserver.observe(barEl.value)
  }
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  swimlaneChart?.dispose()
  pieChart?.dispose()
  barChart?.dispose()
})

watch([() => props.events, () => props.loreEntries, () => themeStore.currentTheme], renderCharts, {
  deep: true,
})
</script>

<template>
  <div class="charts-grid">
    <section class="chart-card chart-card--wide surface">
      <header class="chart-card__head">
        <h2>故事线脉络泳道图</h2>
        <small>按故事内时间推进，点击节点可直接编辑事件</small>
      </header>
      <div ref="swimlaneEl" class="chart-box chart-box--tall" />
    </section>

    <section class="chart-card surface">
      <header class="chart-card__head">
        <h2>故事线事件占比</h2>
        <small>检验主线与支线/暗线节奏是否均衡</small>
      </header>
      <div ref="pieEl" class="chart-box" />
    </section>

    <section class="chart-card surface">
      <header class="chart-card__head">
        <h2>人物与设定登场频次</h2>
        <small>统计时间线中关联最多的核心设定</small>
      </header>
      <div ref="barEl" class="chart-box" />
    </section>
  </div>
</template>

<style scoped lang="scss">
.charts-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 1.15rem;
}

.chart-card {
  padding: 1.1rem 1.25rem;
}

.chart-card--wide {
  grid-column: 1 / -1;
}

.chart-card__head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.75rem;
}

.chart-card__head h2 {
  font-size: 0.96rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.chart-card__head small {
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.chart-box {
  width: 100%;
  height: 260px;
}

.chart-box--tall {
  height: 310px;
}

@media (max-width: 860px) {
  .charts-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
