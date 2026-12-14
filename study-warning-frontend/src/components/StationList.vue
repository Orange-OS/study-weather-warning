<script setup>
import { computed } from 'vue'
import { tempColor, signed } from '../utils/format'

const props = defineProps({
  stations: { type: Array, required: true },
  /** 可选观测档位（ISO 字符串，倒序，第一个是最新） */
  times: { type: Array, default: () => [] },
  /** 当前选中档位 */
  selectedTime: { type: String, default: '' },
  /** 已在地图上隐藏的站点 code */
  hiddenCodes: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:selectedTime', 'toggleVisibility'])

const sorted = computed(() => [...props.stations].sort((a, b) => b.t - a.t))
const tMin = computed(() => Math.min(...props.stations.map((s) => s.t)))
const tMax = computed(() => Math.max(...props.stations.map((s) => s.t)))
const span = computed(() => Math.max(0.001, tMax.value - tMin.value))

const widthOf = (t) => 22 + ((t - tMin.value) / span.value) * 78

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
        <span>#</span><span>点位</span><span>气温强度</span><span>天气</span><span>气温</span><span>湿度</span><span></span>
      </div>
      <div class="lbody">
        <div v-for="(s, i) in sorted" :key="s.code" class="lrow" :class="{ 'is-hidden': isHidden(s.code) }">
          <span class="idx num">{{ String(i + 1).padStart(2, '0') }}</span>
          <span class="nm">{{ s.name }}</span>
          <span class="bar">
            <i :style="{ width: widthOf(s.t) + '%', background: `linear-gradient(90deg, ${tempColor(s.t)}88, ${tempColor(s.t)})` }"></i>
          </span>
          <span class="wx">{{ s.wx }}</span>
          <span class="tp num" :style="{ color: tempColor(s.t) }">{{ signed(s.t) }}</span>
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
