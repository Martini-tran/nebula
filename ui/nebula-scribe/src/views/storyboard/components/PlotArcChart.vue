<script setup lang="ts">
/**
 * 本集剧情走势曲线（Apache ECharts）+ AI 编导节奏体检条。
 * 横轴为镜头序号与累计秒数，纵轴为情绪/冲突张力（1~5），点击拐点可直接定位到对应镜头。
 */
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { Icon } from '@iconify/vue'
import { ElTooltip } from 'element-plus'
import { useThemeStore } from '../../../stores/theme'
import { formatShotCode } from '../../../api/storyboard'
import type { TimelineEvent } from '../../../types/timeline'
import {
  PLOT_BEAT_LABEL,
  type PacingCheckItem,
  type PlotBeatType,
  type StoryboardShot,
} from '../../../types/storyboard'

echarts.use([LineChart, GridComponent, TooltipComponent, CanvasRenderer])

const props = defineProps<{
  shots: StoryboardShot[]
  selectedShotId: string
  timelineMap: Map<string, TimelineEvent>
  diagnostics: PacingCheckItem[]
}>()

const emit = defineEmits<{
  selectShot: [shotId: string]
}>()

const themeStore = useThemeStore()
const chartEl = ref<HTMLElement | null>(null)

let chart: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

const readCssVar = (name: string, fallback: string) => {
  if (typeof window === 'undefined') return fallback
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim() || fallback
}

const getPalette = () => ({
  brand: readCssVar('--color-brand', '#4338ca'),
  accent: readCssVar('--color-accent', '#0d9488'),
  warning: readCssVar('--color-warning', '#d97706'),
  danger: readCssVar('--color-danger', '#dc2626'),
  success: readCssVar('--color-success', '#16a34a'),
  textPrimary: readCssVar('--color-text-primary', '#111827'),
  textSecondary: readCssVar('--color-text-secondary', '#5f6672'),
  surface: readCssVar('--color-bg-surface', '#ffffff'),
  border: readCssVar('--color-border', 'rgba(17,24,39,0.09)'),
})

const beatColorOf = (beat: PlotBeatType, c: ReturnType<typeof getPalette>) => {
  switch (beat) {
    case 'hook':
      return c.brand
    case 'conflict':
    case 'twist':
      return c.warning
    case 'climax':
    case 'cliffhanger':
      return c.danger
    default:
      return c.accent
  }
}

const cumulativeEnds = computed(() => {
  let acc = 0
  return props.shots.map((s) => {
    acc += s.durationSec
    return acc
  })
})

const renderChart = () => {
  if (!chartEl.value) return
  if (!chart) {
    chart = echarts.init(chartEl.value)
    chart.on('click', (params) => {
      const idx = params.dataIndex
      const shot = typeof idx === 'number' ? props.shots[idx] : undefined
      if (shot) emit('selectShot', shot.id)
    })
  }

  const c = getPalette()
  const xLabels = props.shots.map((_, i) => `${formatShotCode(i)}\n${cumulativeEnds.value[i]}s`)
  const points = props.shots.map((s, i) => {
    const isSelected = s.id === props.selectedShotId
    const color = beatColorOf(s.beatType, c)
    return {
      value: s.tension,
      symbolSize: isSelected ? 14 : 9,
      itemStyle: {
        color,
        borderColor: isSelected ? c.textPrimary : c.surface,
        borderWidth: isSelected ? 2.5 : 2,
      },
      shot: s,
      code: formatShotCode(i),
      endSec: cumulativeEnds.value[i],
    }
  })

  chart.setOption({
    animationDuration: 320,
    grid: { top: 24, right: 18, bottom: 38, left: 36 },
    tooltip: {
      trigger: 'axis',
      backgroundColor: c.surface,
      borderColor: c.border,
      textStyle: { color: c.textPrimary, fontSize: 12 },
      formatter: (params: unknown) => {
        const list = Array.isArray(params) ? params : [params]
        const first = list[0] as { data?: (typeof points)[number] } | undefined
        const d = first?.data
        if (!d) return ''
        const tl = d.shot.timelineEventId
          ? props.timelineMap.get(String(d.shot.timelineEventId))?.title
          : null
        const action = (d.shot.visualAction || '未填写画面描述').slice(0, 46)
        return [
          `<strong>${d.code} · ${PLOT_BEAT_LABEL[d.shot.beatType]}</strong>（张力 ${d.shot.tension}/5 · ${d.shot.durationSec}s）`,
          `<div style="margin-top:4px;opacity:0.85">${action}${d.shot.visualAction.length > 46 ? '…' : ''}</div>`,
          tl ? `<div style="margin-top:4px;font-size:11px;opacity:0.75">剧情节点：${tl}</div>` : '',
        ].join('')
      },
    },
    xAxis: {
      type: 'category',
      data: xLabels,
      axisLine: { lineStyle: { color: c.border } },
      axisTick: { show: false },
      axisLabel: { color: c.textSecondary, fontSize: 11, lineHeight: 14 },
    },
    yAxis: {
      type: 'value',
      min: 1,
      max: 5,
      interval: 1,
      axisLabel: { color: c.textSecondary, fontSize: 11 },
      splitLine: { lineStyle: { color: c.border, type: 'dashed' } },
    },
    series: [
      {
        type: 'line',
        smooth: 0.32,
        data: points,
        lineStyle: { width: 2.5, color: c.brand },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(67, 56, 202, 0.22)' },
            { offset: 1, color: 'rgba(67, 56, 202, 0.01)' },
          ]),
        },
      },
    ],
  })
}

const chartSignature = computed(() =>
  props.shots
    .map((s) => `${s.id}:${s.tension}:${s.beatType}:${s.durationSec}:${s.timelineEventId ?? ''}`)
    .join('|'),
)

const disposeChart = () => {
  resizeObserver?.disconnect()
  resizeObserver = null
  chart?.dispose()
  chart = null
}

watch(
  chartEl,
  (el) => {
    disposeChart()
    if (!el) return
    renderChart()
    if (typeof ResizeObserver !== 'undefined') {
      resizeObserver = new ResizeObserver(() => chart?.resize())
      resizeObserver.observe(el)
    }
  },
  { flush: 'post' },
)

onBeforeUnmount(() => {
  disposeChart()
})

watch(
  [chartSignature, () => props.selectedShotId, () => themeStore.currentTheme],
  async () => {
    if (props.shots.length === 0) {
      disposeChart()
      return
    }
    await nextTick()
    renderChart()
  },
)
</script>

<template>
  <section class="arc-card surface" aria-label="剧情走势与节奏体检">
    <div class="arc-card__head">
      <div class="arc-card__title">
        <Icon icon="lucide:activity" />
        <strong>本集剧情走势曲线</strong>
        <span class="arc-card__hint">点击任意拐点可快速定位并编辑对应镜头</span>
      </div>
      <div class="checks" aria-label="短剧节奏体检">
        <ElTooltip
          v-for="item in diagnostics"
          :key="item.id"
          :content="item.detail"
          placement="top"
        >
          <span :class="['check-pill', `check-pill--${item.level}`]">
            <Icon
              :icon="
                item.level === 'ok'
                  ? 'lucide:check-circle-2'
                  : item.level === 'error'
                    ? 'lucide:alert-octagon'
                    : 'lucide:alert-triangle'
              "
            />
            {{ item.title }}
          </span>
        </ElTooltip>
      </div>
    </div>

    <div v-if="shots.length === 0" class="arc-empty">
      添加镜头后将自动绘制本集张力曲线与短剧节奏体检。
    </div>
    <div v-else ref="chartEl" class="arc-chart" />
  </section>
</template>

<style scoped lang="scss">
.arc-card {
  padding: 0.85rem 1.05rem;
}

.arc-card__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.65rem 1rem;
  margin-bottom: 0.4rem;
}

.arc-card__title {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.86rem;
}

.arc-card__title svg {
  width: 1rem;
  height: 1rem;
  color: var(--color-brand);
}

.arc-card__hint {
  font-size: 0.74rem;
  color: var(--color-text-secondary);
}

.checks {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
}

.check-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.18rem 0.52rem;
  border-radius: 999px;
  font-size: 0.72rem;
  font-weight: 600;
  border: 1px solid var(--color-border);
  cursor: default;
}

.check-pill svg {
  width: 0.78rem;
  height: 0.78rem;
}

.check-pill--ok {
  background: color-mix(in srgb, var(--color-success) 10%, transparent);
  border-color: color-mix(in srgb, var(--color-success) 32%, transparent);
  color: var(--color-success);
}

.check-pill--warn {
  background: color-mix(in srgb, var(--color-warning) 11%, transparent);
  border-color: color-mix(in srgb, var(--color-warning) 35%, transparent);
  color: var(--color-warning);
}

.check-pill--error {
  background: color-mix(in srgb, var(--color-danger) 11%, transparent);
  border-color: color-mix(in srgb, var(--color-danger) 35%, transparent);
  color: var(--color-danger);
}

.arc-chart {
  width: 100%;
  height: 158px;
}

.arc-empty {
  padding: 1.4rem 0.5rem;
  text-align: center;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}
</style>
