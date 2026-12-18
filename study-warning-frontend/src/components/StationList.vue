<script setup>
import { computed } from 'vue'
import { colorAt } from '../utils/colorScale'
import { formatElementValue, readElementValue } from '../config/elements'

const props = defineProps({
  stations: { type: Array, required: true },
  /** 可选观测档位（ISO 字符串，倒序，第一个是最新） */
  times: { type: Array, default: () => [] },
  /** 当前选中档位 */
  selectedTime: { type: String, default: '' },
  /** 已在地图上隐藏的站点 code */
  hiddenCodes: { type: Array, default: () => [] },
  /** 地图当前着色要素 */
  activeElement: { type: Object, required: true },
  /** 当前要素的色卡与着色区间 */
  colorScale: { type: Object, required: true },
  colorDomain: { type: Object, required: true },
  /** 实况 / 预报 */
  mode: { type: String, default: 'observed' },
  /** 当前预报日的全区县数据（预报模式下取要素字段） */
  forecastData: { type: Object, default: () => ({}) }
})

const emit = defineEmits(['update:selectedTime', 'toggleVisibility'])

const valueOf = (s) => readElementValue(s, props.activeElement, props.mode, props.forecastData)

const sorted = computed(() =>
  [...props.stations].sort((a, b) => {
    const va = valueOf(a)
    const vb = valueOf(b)
    if (!Number.isFinite(va) && !Number.isFinite(vb)) return 0
    if (!Number.isFinite(va)) return 1
    if (!Number.isFinite(vb)) return -1
    return vb - va
  })
)

const finiteValues = computed(() =>
  props.stations.map(valueOf).filter((v) => Number.isFinite(v))
)
const vMin = computed(() => (finiteValues.value.length ? Math.min(...finiteValues.value) : 0))
const vMax = computed(() => (finiteValues.value.length ? Math.max(...finiteValues.value) : 0))
const vSpan = computed(() => Math.max(0.001, vMax.value - vMin.value))

const widthOf = (v) => {
  if (!Number.isFinite(v) || !finiteValues.value.length) return 0
  return 22 + ((v - vMin.value) / vSpan.value) * 78
}

const colorOf = (v) => colorAt(v, props.colorScale, props.colorDomain)

/** 2026-12-13T20:00:00 → 20:00（非今天则带日期） */
function fmtTime(iso) {
  if (!iso) return '--:--'
  const d = String(iso)
  const time = d.slice(11, 16)
  const today = new Date()
  const todayStr = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
  return d.slice(0, 10) === todayStr ? time : `${d.slice(5, 10)} ${time}`
}

const latestTime = computed(() => props.times[0] || '')

function onChange(value) {
  emit('update:selectedTime', value)
}

const isHidden = (code) => props.hiddenCodes.includes(code)
</script>

<template>
  <div class="panel">
    <div class="ph">
      <span class="bar"></span>
      <h3>区县实况</h3>
      <span class="sub">{{ stations.length }} POINTS</span>
      <span class="tail">
        <el-select
          :model-value="selectedTime"
          size="small"
          class="time-select"
          popper-class="time-select-popper"
          :teleported="true"
          placement="bottom-end"
          @change="onChange"
        >
          <el-option
            v-for="t in times"
            :key="t"
            :label="`${fmtTime(t)}${t === latestTime ? ' · 最新' : ''}`"
            :value="t"
          />
        </el-select>
      </span>
    </div>
    <div class="list">
      <div class="lhead">
        <span>#</span><span>点位</span><span>{{ activeElement.label }}强度</span><span>天气</span>
        <span>{{ activeElement.label }}</span><span>湿度</span><span></span>
      </div>
      <div class="lbody">
        <div v-for="(s, i) in sorted" :key="s.code" class="lrow" :class="{ 'is-hidden': isHidden(s.code) }">
          <span class="idx num">{{ String(i + 1).padStart(2, '0') }}</span>
          <span class="nm">{{ s.name }}</span>
          <span class="bar">
            <i
              :style="{
                width: widthOf(valueOf(s)) + '%',
                background: `linear-gradient(90deg, ${colorOf(valueOf(s))}88, ${colorOf(valueOf(s))})`
              }"
            ></i>
          </span>
          <span class="wx">{{ s.wx }}</span>
          <span class="tp num" :style="{ color: colorOf(valueOf(s)) }">
            {{ formatElementValue(valueOf(s), activeElement, false) }}
          </span>
          <span class="hm num">{{ s.h }}%</span>
          <button
            class="eye"
            :class="{ off: isHidden(s.code) }"
            :title="isHidden(s.code) ? '在地图上显示' : '在地图上隐藏'"
            @click.stop="emit('toggleVisibility', s.code)"
          >
            <svg v-if="!isHidden(s.code)" viewBox="0 0 24 24" width="13" height="13" fill="none"
              stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12Z" />
              <circle cx="12" cy="12" r="2.8" />
            </svg>
            <svg v-else viewBox="0 0 24 24" width="13" height="13" fill="none"
              stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <path d="M4 4l16 16" />
              <path d="M2.5 12S6 5.5 12 5.5c1.8 0 3.4.7 4.7 1.6M21.5 12S18 18.5 12 18.5c-1.9 0-3.5-.7-4.8-1.7" />
            </svg>
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
