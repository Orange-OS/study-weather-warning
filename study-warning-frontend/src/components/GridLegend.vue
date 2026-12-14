<script setup>
import { computed } from 'vue'
import { GRID_SCALES, DEFAULT_SCALE, buildGradientCss, resolveWindow } from '../utils/gridScale'

const props = defineProps({
  /** 当前要素 code，如 temperature_2m */
  field: { type: String, required: true },
  /** 后端返回的整场数据（含统计与 nx/ny） */
  data: { type: Object, default: null }
})

const scale = computed(() => GRID_SCALES[props.field] || DEFAULT_SCALE)
/** 与图层用同一个窗口算法，图例刻度才不会和色斑对不上 */
const win = computed(() => resolveWindow(scale.value, props.data))
const gradient = computed(() => buildGradientCss(scale.value, win.value.lo, win.value.hi))

const fmt = (v) => {
  if (!Number.isFinite(v)) return '--'
  const abs = Math.abs(v)
  if (abs >= 1000) return v.toFixed(0)
  if (abs >= 100) return v.toFixed(0)
  if (abs >= 10) return v.toFixed(1)
  return v.toFixed(1)
}

/** 刻度 = 当前显示窗口的两端 + 中点 */
const ticks = computed(() => {
  const { lo, hi } = win.value
  return [lo, (lo + hi) / 2, hi].map(fmt)
})

/** 实际场次范围（和色阶范围可能不同，分开显示更直观） */
const actual = computed(() => {
  const d = props.data
  if (!d || d.minValue == null || d.maxValue == null) return '--'
  return `${fmt(Number(d.minValue))} ~ ${fmt(Number(d.maxValue))}`
})

const timeText = computed(() => {
  const t = props.data?.dataTime
  return t ? String(t).replace('T', ' ').slice(0, 16) : '--'
})

const gridText = computed(() => {
  const d = props.data
  if (!d) return '--'
  const step = Number(d.dx || 0).toFixed(2)
  return `${d.nx}×${d.ny} 格点 · 格距 ${step}°`
})
</script>

<template>
  <div class="grid-legend">
    <div class="h">
      {{ scale.label }}格点场
      <span class="tm">{{ data?.validCount ?? 0 }} 点</span>
    </div>
    <div class="grad" :style="{ background: gradient }"></div>
    <div class="sc">
      <span>{{ ticks[0] }}</span>
      <span>{{ ticks[1] }}</span>
      <span>{{ ticks[2] }} {{ scale.unit }}</span>
    </div>
    <div class="row">
      <span class="dot"></span>{{ gridText }}
    </div>
    <div class="row sub">
      场次 {{ timeText }} · 范围 {{ actual }} {{ scale.unit }}
    </div>
  </div>
</template>
