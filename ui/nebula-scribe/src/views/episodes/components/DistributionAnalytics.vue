<script setup lang="ts">
/**
 * 全季发行数据复盘看板（基于 Apache ECharts）：
 * 1. 分集播放量（柱）× 平均完播率（折线）双轴复盘图——点击任意剧集直达分镜台优化钩子；
 * 2. 各平台发布状态堆叠分布图；
 * 3. 全季制片阶段占比环形图。
 * 自动跟随 浅色 / 纸张 / 深色 三套主题令牌。
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { useThemeStore } from '../../../stores/theme'
import { getReleaseOfPlatform } from '../../../api/episode'
import type { StoryboardEpisode } from '../../../types/storyboard'
import {
  EPISODE_STAGE_LABEL,
  EPISODE_STAGE_ORDER,
  PLATFORM_SPECS,
  type EpisodeDistributionMeta,
  type PublishPlatform,
} from '../../../types/episode'

const props = defineProps<{
  rows: Array<{ episode: StoryboardEpisode; meta: EpisodeDistributionMeta }>
  enabledPlatforms: PublishPlatform[]
}>()

const emit = defineEmits<{
  openStoryboard: [episodeId: string]
}>()

const themeStore = useThemeStore()

const trendEl = ref<HTMLElement | null>(null)
const platformEl = ref<HTMLElement | null>(null)
const stageEl = ref<HTMLElement | null>(null)

let trendChart: echarts.ECharts | null = null
let platformChart: echarts.ECharts | null = null
let stageChart: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

const cssVar = (name: string, fallback: string) => {
  if (typeof window === 'undefined') return fallback
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim() || fallback
}

const getPalette = () => ({
  brand: cssVar('--color-brand', '#4338ca'),
  accent: cssVar('--color-accent', '#0d9488'),
  success: cssVar('--color-success', '#16a34a'),
  warning: cssVar('--color-warning', '#d97706'),
  danger: cssVar('--color-danger', '#dc2626'),
  textPrimary: cssVar('--color-text-primary', '#111827'),
  textSecondary: cssVar('--color-text-secondary', '#5f6672'),
  surface: cssVar('--color-bg-surface', '#ffffff'),
  border: cssVar('--color-border', 'rgba(17,24,39,0.09)'),
})

const renderAll = () => {
  const c = getPalette()

  // 1. 分集播放量 × 完播率双轴图
  if (trendEl.value) {
    if (!trendChart) {
      trendChart = echarts.init(trendEl.value)
      trendChart.on('click', (params) => {
        const idx = params.dataIndex
        const row = typeof idx === 'number' ? props.rows[idx] : undefined
        if (row) emit('openStoryboard', row.episode.id)
      })
    }

    const labels = props.rows.map((r) => `第${r.episode.episodeNo}集`)
    const viewsData = props.rows.map((r) =>
      r.meta.releases.reduce((sum, rel) => sum + (rel.views ?? 0), 0),
    )
    const rateData = props.rows.map((r) => {
      const rates = r.meta.releases
        .map((rel) => rel.completionRate)
        .filter((v): v is number => typeof v === 'number' && v > 0)
      if (!rates.length) return null
      return Number((rates.reduce((a, b) => a + b, 0) / rates.length).toFixed(1))
    })

    trendChart.setOption({
      tooltip: {
        trigger: 'axis',
        backgroundColor: c.surface,
        borderColor: c.border,
        textStyle: { color: c.textPrimary, fontSize: 12 },
      },
      legend: {
        top: 0,
        left: 'center',
        textStyle: { color: c.textSecondary, fontSize: 11 },
      },
      grid: { top: 44, right: 52, bottom: 28, left: 54 },
      xAxis: {
        type: 'category',
        data: labels,
        axisLine: { lineStyle: { color: c.border } },
        axisLabel: { color: c.textSecondary, fontSize: 11 },
      },
      yAxis: [
        {
          type: 'value',
          name: '播放量',
          nameTextStyle: { color: c.textSecondary, fontSize: 11 },
          axisLabel: {
            color: c.textSecondary,
            fontSize: 11,
            formatter: (v: number) => (v >= 10000 ? `${(v / 10000).toFixed(0)}万` : String(v)),
          },
          splitLine: { lineStyle: { color: c.border, type: 'dashed' } },
        },
        {
          type: 'value',
          name: '完播率%',
          min: 0,
          max: 100,
          nameTextStyle: { color: c.textSecondary, fontSize: 11 },
          axisLabel: { color: c.textSecondary, fontSize: 11, formatter: '{value}%' },
          splitLine: { show: false },
        },
      ],
      series: [
        {
          name: '全平台累计播放',
          type: 'bar',
          barMaxWidth: 34,
          data: viewsData,
          itemStyle: { color: c.brand, borderRadius: [6, 6, 0, 0] },
        },
        {
          name: '平均完播率',
          type: 'line',
          yAxisIndex: 1,
          smooth: 0.3,
          connectNulls: true,
          data: rateData,
          lineStyle: { width: 2.5, color: c.accent },
          itemStyle: { color: c.accent },
        },
      ],
    })
  }

  // 2. 各平台发布状态堆叠图
  if (platformEl.value) {
    if (!platformChart) platformChart = echarts.init(platformEl.value)

    const platLabels = props.enabledPlatforms.map((pid) => PLATFORM_SPECS[pid].shortName)
    const countBy = (status: string) =>
      props.enabledPlatforms.map((pid) =>
        props.rows.filter((r) => getReleaseOfPlatform(r.meta, pid).status === status).length,
      )

    platformChart.setOption({
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        backgroundColor: c.surface,
        borderColor: c.border,
        textStyle: { color: c.textPrimary, fontSize: 12 },
      },
      legend: {
        bottom: 0,
        textStyle: { color: c.textSecondary, fontSize: 11 },
      },
      grid: { top: 18, right: 16, bottom: 38, left: 32 },
      xAxis: {
        type: 'category',
        data: platLabels,
        axisLine: { lineStyle: { color: c.border } },
        axisLabel: { color: c.textSecondary, fontSize: 11 },
      },
      yAxis: {
        type: 'value',
        minInterval: 1,
        axisLabel: { color: c.textSecondary, fontSize: 11 },
        splitLine: { lineStyle: { color: c.border, type: 'dashed' } },
      },
      series: [
        { name: '已发布', type: 'bar', stack: 'st', barMaxWidth: 26, data: countBy('published'), itemStyle: { color: c.success } },
        { name: '已定时', type: 'bar', stack: 'st', barMaxWidth: 26, data: countBy('scheduled'), itemStyle: { color: c.brand } },
        { name: '审核中', type: 'bar', stack: 'st', barMaxWidth: 26, data: countBy('reviewing'), itemStyle: { color: c.warning } },
        { name: '驳回需改', type: 'bar', stack: 'st', barMaxWidth: 26, data: countBy('rejected'), itemStyle: { color: c.danger } },
      ],
    })
  }

  // 3. 全季制片阶段占比环形图
  if (stageEl.value) {
    if (!stageChart) stageChart = echarts.init(stageEl.value)

    const stageColors = [c.textSecondary, c.brand, c.warning, c.accent, c.brand, c.success]
    const pieData = EPISODE_STAGE_ORDER.map((st, idx) => ({
      name: EPISODE_STAGE_LABEL[st],
      value: props.rows.filter((r) => r.meta.stage === st).length,
      itemStyle: { color: stageColors[idx % stageColors.length] },
    })).filter((d) => d.value > 0)

    stageChart.setOption({
      tooltip: {
        trigger: 'item',
        backgroundColor: c.surface,
        borderColor: c.border,
        textStyle: { color: c.textPrimary, fontSize: 12 },
      },
      legend: {
        bottom: 0,
        textStyle: { color: c.textSecondary, fontSize: 11 },
      },
      series: [
        {
          type: 'pie',
          radius: ['46%', '70%'],
          center: ['50%', '43%'],
          label: { show: false },
          data: pieData,
        },
      ],
    })
  }
}

onMounted(() => {
  renderAll()
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      trendChart?.resize()
      platformChart?.resize()
      stageChart?.resize()
    })
    if (trendEl.value) resizeObserver.observe(trendEl.value)
    if (platformEl.value) resizeObserver.observe(platformEl.value)
    if (stageEl.value) resizeObserver.observe(stageEl.value)
  }
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  trendChart?.dispose()
  platformChart?.dispose()
  stageChart?.dispose()
})

watch(
  () => [props.rows, props.enabledPlatforms, themeStore.currentTheme] as const,
  () => renderAll(),
  { deep: true },
)
</script>

<template>
  <div class="analytics">
    <section class="chart-card chart-card--wide surface">
      <header class="chart-head">
        <div>
          <h3>分集播放量 & 平均完播率复盘</h3>
          <p>点击任意剧集柱体可直达分镜台优化开篇钩子与卡点节奏</p>
        </div>
      </header>
      <div ref="trendEl" class="chart-box chart-box--lg" />
    </section>

    <div class="chart-row">
      <section class="chart-card surface">
        <header class="chart-head">
          <h3>各平台上线与审核状态分布</h3>
        </header>
        <div ref="platformEl" class="chart-box" />
      </section>

      <section class="chart-card surface">
        <header class="chart-head">
          <h3>全季剧集制片阶段占比</h3>
        </header>
        <div ref="stageEl" class="chart-box" />
      </section>
    </div>
  </div>
</template>

<style scoped lang="scss">
.analytics {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.chart-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 1rem;
}

.chart-card {
  padding: 1rem 1.15rem;
}

.chart-head {
  margin-bottom: 0.65rem;
}

.chart-head h3 {
  font-size: 0.92rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.chart-head p {
  margin-top: 0.2rem;
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.chart-box {
  width: 100%;
  height: 230px;
}

.chart-box--lg {
  height: 260px;
}

@media (max-width: 860px) {
  .chart-row {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
