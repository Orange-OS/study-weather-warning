<script setup>
import { computed, ref, watch } from 'vue'
import ConsoleIcon from '../console/ConsoleIcon.vue'

/**
 * 工作台「数据趋势」面板。
 *
 * 后端暂无按小时聚合的接入量接口，这里使用与设计稿一致的演示数据；
 * 以后接入 /api/... 聚合接口时替换 TOTAL / ABNORMAL 即可。
 * 24 小时对应 25 个点（00 时 ~ 24 时），纵轴固定 0 ~ 100 条。
 */

const HOURS_24 = 25
const TOTAL = [30, 31, 34, 37, 42, 45, 47, 50, 55, 78, 74, 60, 45, 40, 42, 48, 60, 70, 72, 68, 65, 72, 80, 74, 66]
const ABNORMAL = [4, 5, 4, 6, 5, 7, 6, 5, 8, 9, 7, 6, 5, 4, 6, 5, 7, 8, 6, 5, 4, 6, 7, 8, 6]

const W = 1000
const H = 260
const Y_MAX = 100
const TICKS = [0, 20, 40, 60, 80, 100]

const RANGES = [
  { key: '24h', label: '近24小时', hours: 24, points: HOURS_24, defaultIndex: 9 },
  { key: '12h', label: '近12小时', hours: 12, points: 13, defaultIndex: 4 }
]

const rangeKey = ref('24h')
const currentRange = computed(() => RANGES.find((item) => item.key === rangeKey.value) || RANGES[0])
const startHour = computed(() => 24 - currentRange.value.hours)

const total = computed(() =>
  currentRange.value.hours === 24 ? TOTAL : TOTAL.slice(-currentRange.value.points)
)
const abnormal = computed(() =>
  currentRange.value.hours === 24 ? ABNORMAL : ABNORMAL.slice(-currentRange.value.points)
)

const xLabels = computed(() => {
  const labels = []
  for (let hour = startHour.value; hour <= 24; hour += 3) {
    labels.push({
      hour,
      label: `${hour}时`,
      left: ((hour - startHour.value) / currentRange.value.hours) * 100
    })
  }
  return labels
})

const xTicks = computed(() =>
  xLabels.value.map((item) => ({
    ...item,
    x: (item.left / 100) * W
  }))
)

const yTicks = computed(() =>
  TICKS.map((tick) => ({
    value: tick,
    y: H - (tick / Y_MAX) * H
  }))
)

/** 用 Catmull-Rom 转贝塞尔把折线平滑成设计稿里的曲线 */
function smoothPath(points) {
  if (!points.length) return ''
  if (points.length === 1) return `M${points[0].x},${points[0].y}`
  let d = `M${points[0].x.toFixed(1)},${points[0].y.toFixed(1)}`
  for (let i = 0; i < points.length - 1; i += 1) {
    const p0 = points[i - 1] || points[i]
    const p1 = points[i]
    const p2 = points[i + 1]
    const p3 = points[i + 2] || p2
    const c1x = p1.x + (p2.x - p0.x) / 6
    const c1y = p1.y + (p2.y - p0.y) / 6
    const c2x = p2.x - (p3.x - p1.x) / 6
    const c2y = p2.y - (p3.y - p1.y) / 6
    d += ` C${c1x.toFixed(1)},${c1y.toFixed(1)} ${c2x.toFixed(1)},${c2y.toFixed(1)} ${p2.x.toFixed(1)},${p2.y.toFixed(1)}`
  }
  return d
}

const pointsFor = (values) =>
  values.map((value, index) => ({
    x: (index / (values.length - 1)) * W,
    y: H - (value / Y_MAX) * H
  }))

const totalPath = computed(() => smoothPath(pointsFor(total.value)))
const areaPath = computed(() => `${totalPath.value} L${W},${H} L0,${H} Z`)
const abnormalPath = computed(() => smoothPath(pointsFor(abnormal.value)))

/* ── 交互：悬停查看该小时数据 ─────────────────────────────── */

const active = ref(currentRange.value.defaultIndex)
const plotRef = ref(null)

watch(rangeKey, () => {
  active.value = currentRange.value.defaultIndex
})

function pointX(index) {
  return index / (total.value.length - 1)
}

function onMove(event) {
  const rect = plotRef.value?.getBoundingClientRect()
  if (!rect || rect.width <= 0) return
  const ratio = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width))
  active.value = Math.round(ratio * (total.value.length - 1))
}

function onLeave() {
  active.value = currentRange.value.defaultIndex
}

const activeHour = computed(() => startHour.value + active.value)
const activeValue = computed(() => total.value[active.value] ?? 0)
const activeLeft = computed(() => `${pointX(active.value) * 100}%`)
const activeTop = computed(() => `${(1 - activeValue.value / Y_MAX) * 100}%`)
const tipLeft = computed(() => `${Math.min(92, Math.max(8, pointX(active.value) * 100))}%`)

function dotStyle(values, index) {
  return {
    left: `${pointX(index) * 100}%`,
    top: `${(1 - values[index] / Y_MAX) * 100}%`
  }
}
</script>

<template>
  <article class="trend-panel">
    <header class="trend-head">
      <div class="trend-heading">
        <ConsoleIcon class="trend-icon" name="activity" :size="22" :stroke-width="1.6" />
        <div>
          <h3>数据趋势</h3>
          <p>近24小时数据接入量（条）</p>
        </div>
      </div>

      <div class="trend-tools">
        <span class="legend-item"><i class="legend-dot total"></i>数据总量</span>
        <span class="legend-item"><i class="legend-dot alert"></i>异常数据</span>

        <div class="range-wrap">
          <button class="range-btn" type="button" aria-haspopup="listbox">
            {{ currentRange.label }}
            <ConsoleIcon name="chevron-down" :size="14" :stroke-width="1.6" />
          </button>
          <div class="range-menu" role="listbox" aria-label="时间范围">
            <button
              v-for="item in RANGES"
              :key="item.key"
              type="button"
              class="range-option"
              :class="{ active: item.key === rangeKey }"
              role="option"
              :aria-selected="item.key === rangeKey"
              @click="rangeKey = item.key"
            >
              {{ item.label }}
            </button>
          </div>
        </div>
      </div>
    </header>

    <div class="chart-area">
      <div class="y-axis" aria-hidden="true">
        <span v-for="tick in TICKS" :key="tick" :style="{ bottom: `${(tick / Y_MAX) * 100}%` }">
          {{ tick }}
        </span>
      </div>

      <div
        ref="plotRef"
        class="plot"
        @mousemove="onMove"
        @mouseleave="onLeave"
      >
        <svg class="plot-svg" :viewBox="`0 0 ${W} ${H}`" preserveAspectRatio="none" aria-hidden="true">
          <defs>
            <linearGradient id="trend-area-fill" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0" stop-color="#3b82f6" stop-opacity=".32" />
              <stop offset=".55" stop-color="#60a5fa" stop-opacity=".16" />
              <stop offset="1" stop-color="#93c5fd" stop-opacity=".04" />
            </linearGradient>
            <linearGradient id="trend-line-stroke" x1="0" y1="0" x2="1" y2="0">
              <stop offset="0" stop-color="#2563eb" />
              <stop offset=".5" stop-color="#60a5fa" />
              <stop offset="1" stop-color="#2563eb" />
            </linearGradient>
          </defs>

          <g class="grid">
            <line
              v-for="tick in yTicks"
              :key="`h-${tick.value}`"
              x1="0"
              :y1="tick.y"
              :x2="W"
              :y2="tick.y"
            />
            <line
              v-for="tick in xTicks"
              :key="`v-${tick.hour}`"
              :x1="tick.x"
              y1="0"
              :x2="tick.x"
              :y2="H"
              class="v-line"
            />
          </g>

          <path :d="areaPath" fill="url(#trend-area-fill)" />
          <path
            :d="totalPath"
            fill="none"
            stroke="url(#trend-line-stroke)"
            stroke-width="3"
            vector-effect="non-scaling-stroke"
            stroke-linecap="round"
            stroke-linejoin="round"
          />
          <path
            :d="abnormalPath"
            fill="none"
            stroke="#d97706"
            stroke-width="2"
            stroke-dasharray="7 6"
            vector-effect="non-scaling-stroke"
            stroke-linecap="round"
          />
        </svg>

        <span
          v-for="(value, index) in total"
          :key="`total-${index}`"
          class="data-dot total"
          :class="{ active: index === active }"
          :style="dotStyle(total, index)"
        ></span>
        <span
          v-for="(value, index) in abnormal"
          :key="`abnormal-${index}`"
          class="data-dot abnormal"
          :style="dotStyle(abnormal, index)"
        ></span>

        <span class="active-line" :style="{ left: activeLeft }" aria-hidden="true"></span>

        <div
          class="chart-tip"
          :style="{ left: tipLeft, top: activeTop }"
          role="status"
        >
          {{ String(activeHour).padStart(2, '0') }}时　{{ activeValue }}条
        </div>
      </div>

      <div class="x-axis" aria-hidden="true">
        <span v-for="item in xLabels" :key="item.hour" :style="{ left: `${item.left}%` }">
          {{ item.label }}
        </span>
      </div>
    </div>
  </article>
</template>

<style scoped>
.trend-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  border: 1px solid var(--console-line);
  border-radius: 14px;
  background: #ffffff;
  box-shadow: 0 6px 18px rgba(15, 23, 42, 0.06);
  backdrop-filter: blur(8px);
}

.trend-head {
  flex: none;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding: 17px 22px 0;
}

.trend-head::before,
.trend-head::after {
  content: none;
  display: none;
}

.trend-heading {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  min-width: 0;
}

.trend-icon {
  flex: none;
  margin-top: 3px;
  color: #2563eb;
  filter: none;
}

.trend-heading h3 {
  margin: 0;
  font-size: 20px;
  line-height: 1.2;
  font-weight: 600;
  letter-spacing: 0.6px;
  color: #1e2a3a;
  white-space: nowrap;
}

.trend-heading p {
  margin: 12px 0 0;
  font-size: 13px;
  letter-spacing: 0.2px;
  color: #64748b;
  white-space: nowrap;
}

.trend-tools {
  flex: none;
  display: flex;
  align-items: center;
  gap: 20px;
  padding-top: 5px;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  color: #64748b;
  white-space: nowrap;
}

.legend-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  flex: none;
}

.legend-dot.total {
  background: #2563eb;
  box-shadow: 0 0 0 3px rgba(37, 99, 235, 0.12);
}

.legend-dot.alert {
  background: #d97706;
  box-shadow: 0 0 0 3px rgba(217, 119, 6, 0.12);
}

.range-wrap {
  position: relative;
}

.range-btn {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  height: 32px;
  padding: 0 11px 0 13px;
  border: 1px solid #d7e1ee;
  border-radius: 7px;
  background: #ffffff;
  color: #334155;
  font: inherit;
  font-size: 12.5px;
  letter-spacing: 0.3px;
  white-space: nowrap;
  cursor: pointer;
  transition: border-color 0.16s, color 0.16s;
}

.range-btn:hover {
  border-color: #2563eb;
  color: #ffffff;
}

.range-btn .console-icon {
  color: #64748b;
}

.range-menu {
  display: none;
  position: absolute;
  right: 0;
  top: 38px;
  z-index: 8;
  min-width: 122px;
  padding: 5px;
  border: 1px solid #d7e1ee;
  border-radius: 8px;
  background: #ffffff;
  box-shadow: 0 14px 32px rgba(15, 23, 42, 0.12);
}

.range-wrap:hover .range-menu,
.range-wrap:focus-within .range-menu {
  display: block;
}

.range-option {
  display: block;
  width: 100%;
  height: 32px;
  padding: 0 10px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: #334155;
  font: inherit;
  font-size: 12.5px;
  text-align: left;
  white-space: nowrap;
  cursor: pointer;
}

.range-option:hover {
  background: #eff6ff;
}

.range-option.active {
  color: #2563eb;
  background: #eff6ff;
}

.chart-area {
  position: relative;
  flex: 1;
  min-height: 0;
  margin: 14px 22px 10px 18px;
}

.y-axis {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 30px;
  width: 34px;
}

.y-axis span {
  position: absolute;
  right: 5px;
  transform: translateY(50%);
  font-size: 12px;
  line-height: 1;
  color: #94a3b8;
}

.plot {
  position: absolute;
  left: 42px;
  right: 0;
  top: 0;
  bottom: 30px;
  cursor: crosshair;
}

.plot-svg {
  display: block;
  width: 100%;
  height: 100%;
  overflow: visible;
}

.grid line {
  stroke: #e2e8f0;
  stroke-width: 1;
  stroke-dasharray: 3 5;
  vector-effect: non-scaling-stroke;
}

.grid .v-line {
  stroke: #eef2f7;
}

.data-dot {
  position: absolute;
  z-index: 2;
  border-radius: 50%;
  transform: translate(-50%, -50%);
  pointer-events: none;
}

.data-dot.total {
  width: 7px;
  height: 7px;
  background: #2563eb;
  border: 1px solid #ffffff;
  box-shadow: 0 1px 4px rgba(37, 99, 235, 0.25);
}

.data-dot.total.active {
  width: 13px;
  height: 13px;
  background: #2563eb;
  border: 2px solid #ffffff;
  box-shadow: 0 0 0 4px rgba(37, 99, 235, 0.16);
}

.data-dot.abnormal {
  width: 6px;
  height: 6px;
  background: #d97706;
  border: 1px solid #ffffff;
  box-shadow: 0 1px 4px rgba(217, 119, 6, 0.25);
}

.active-line {
  position: absolute;
  top: 0;
  bottom: 0;
  width: 0;
  border-left: 1px dashed #94a3b8;
  transform: translateX(-50%);
  pointer-events: none;
}

.chart-tip {
  position: absolute;
  z-index: 4;
  transform: translate(-50%, calc(-100% - 13px));
  padding: 9px 17px;
  border: 1px solid #d7e1ee;
  border-radius: 8px;
  background: #ffffff;
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.12);
  color: #1e2a3a;
  font-size: 15px;
  letter-spacing: 0.5px;
  white-space: nowrap;
  pointer-events: none;
}

.x-axis {
  position: absolute;
  left: 42px;
  right: 0;
  bottom: 0;
  height: 24px;
}

.x-axis span {
  position: absolute;
  top: 8px;
  transform: translateX(-50%);
  font-size: 12px;
  line-height: 1;
  color: #94a3b8;
  white-space: nowrap;
}
</style>
