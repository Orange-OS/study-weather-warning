<script setup>
import { computed } from 'vue'

const props = defineProps({
  series: { type: Array, required: true }
})

const W = 372
const H = 128
const PAD = { l: 10, r: 12, t: 22, b: 20 }

const yMin = computed(() => Math.min(...props.series.map((s) => s.avg)) - 0.15)
const yMax = computed(() => Math.max(...props.series.map((s) => s.avg)) + 0.1)

const x = (i) => PAD.l + ((W - PAD.l - PAD.r) * i) / Math.max(1, props.series.length - 1)
const y = (v) => PAD.t + (H - PAD.t - PAD.b) * (1 - (v - yMin.value) / Math.max(0.001, yMax.value - yMin.value))

const linePath = computed(() =>
  props.series.map((s, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)} ${y(s.avg).toFixed(1)}`).join(' ')
)

const areaPath = computed(
  () => `${linePath.value} L${x(props.series.length - 1).toFixed(1)} ${H - PAD.b} L${x(0).toFixed(1)} ${H - PAD.b} Z`
)

const gridLines = computed(() => {
  const out = []
  for (let g = 0; g < 3; g++) {
    out.push(PAD.t + (H - PAD.t - PAD.b) * (g / 2))
  }
  return out
})

const last = computed(() => props.series[props.series.length - 1] || { avg: 0 })
const first = computed(() => props.series[0] || { avg: 0 })
const delta = computed(() => (last.value.avg - first.value.avg).toFixed(2))

/**
 * X 轴标签位置（百分比）：与 SVG 内点位的 x 完全对应。
 * SVG 用了 preserveAspectRatio="none"，文字放里面会被纵向拉伸变形，
 * 所以标签改用 HTML 绝对定位渲染，能显示完整的「时:分」。
 */
const labelLeft = (i) => {
  const total = Math.max(1, props.series.length - 1)
  const px = PAD.l + ((W - PAD.l - PAD.r) * i) / total
  return `${(px / W) * 100}%`
}

/** 档位多于 10 个时隔一个显示，避免标签重叠 */
const showAllLabels = computed(() => props.series.length <= 10)
const visibleLabels = computed(() =>
  props.series.map((s, i) => ({ ...s, i })).filter((it) => showAllLabels.value || it.i % 2 === 0)
)
</script>

<template>
  <div class="panel">
    <div class="ph">
      <span class="bar"></span>
      <h3>全市气温趋势</h3>
      <span class="sub">{{ series.length }} 档</span>
      <span class="tail">逐 15 分钟档</span>
    </div>
    <div class="trend">
      <div class="axis">平均气温 ℃</div>
      <div class="flag">
        持续{{ Number(delta) < 0 ? '下降' : '上升' }} <b>{{ delta }}℃</b>
      </div>
      <svg :viewBox="`0 0 ${W} ${H}`" preserveAspectRatio="none">
        <defs>
          <linearGradient id="trendArea" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stop-color="#22d3ee" stop-opacity=".38" />
            <stop offset="100%" stop-color="#22d3ee" stop-opacity="0" />
          </linearGradient>
        </defs>

        <line
          v-for="(gy, gi) in gridLines"
          :key="`g${gi}`"
          :x1="PAD.l"
          :y1="gy"
          :x2="W - PAD.r"
          :y2="gy"
          stroke="rgba(56,189,248,.1)"
          stroke-dasharray="3 4"
        />

        <path :d="areaPath" fill="url(#trendArea)" />
        <path
          :d="linePath"
          fill="none"
          stroke="#5ee3f5"
          stroke-width="2"
          stroke-linejoin="round"
          stroke-linecap="round"
          filter="drop-shadow(0 0 6px rgba(34,211,238,.75))"
        />

        <g v-for="(s, i) in series" :key="`p${i}`">
          <circle
            :cx="x(i)"
            :cy="y(s.avg)"
            :r="i === series.length - 1 ? 4.2 : 2.2"
            :fill="i === series.length - 1 ? '#eafaff' : '#22d3ee'"
            :opacity="i === series.length - 1 ? 1 : 0.8"
          />
          <circle
            v-if="i === series.length - 1"
            :cx="x(i)"
            :cy="y(s.avg)"
            r="9"
            fill="none"
            stroke="#22d3ee"
            opacity=".45"
          />
      </g>

        <text
          :x="x(series.length - 1) - 6"
          :y="y(last.avg) - 12"
          text-anchor="end"
          font-size="10.5"
          fill="#a9ecf9"
        >{{ last.avg.toFixed(2) }} ℃</text>
      </svg>

      <div class="trend-labels">
        <span
          v-for="it in visibleLabels"
          :key="it.tm"
          :style="{ left: labelLeft(it.i) }"
        >{{ it.tm }}</span>
      </div>
    </div>
  </div>
</template>
