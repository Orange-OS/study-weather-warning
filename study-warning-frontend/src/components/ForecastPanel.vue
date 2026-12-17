<script setup>
import { computed } from 'vue'
import WeatherIcon from './WeatherIcon.vue'

const props = defineProps({
  forecast: { type: Array, required: true },
  /** 当前在时间轴上选中的预报日（MM-DD），用于高亮对应列 */
  activeDate: { type: String, default: '' },
  /** 这批数据属于哪个区县（点地图区县时切换），空串时不显示 */
  districtName: { type: String, default: '' }
})

/** 点某一天：把选择同步给底部预报时间轴（两边共用 forecastDay） */
const emit = defineEmits(['select-date'])

const all = computed(() => props.forecast.flatMap((f) => [f.hi, f.lo]))
const gMin = computed(() => Math.min(...all.value))
const gMax = computed(() => Math.max(...all.value))
const span = computed(() => Math.max(1, gMax.value - gMin.value))

const barTop = (f) => ((gMax.value - f.hi) / span.value) * 100
const barHeight = (f) => Math.max(8, ((f.hi - f.lo) / span.value) * 100)
</script>

<template>
  <div class="panel">
    <div class="ph">
      <span class="bar"></span>
      <h3>七日预报</h3>
      <span class="sub">FORECAST</span>
      <span v-if="districtName" class="tail">{{ districtName }}</span>
    </div>
    <div class="fc">
      <div
        v-for="(f, i) in forecast"
        :key="f.date"
        class="fcd"
        :class="{ today: i === 0, active: activeDate && f.date === activeDate }"
        :title="`查看 ${f.date} 的预报`"
        @click="emit('select-date', f.date)"
      >
        <div class="dw">{{ f.week }}</div>
        <div class="dd num">{{ f.date }}</div>
        <div class="ic"><WeatherIcon :type="f.wx" :size="24" /></div>
        <div class="hi num">{{ f.hi.toFixed(1) }}°</div>
        <div class="col">
          <i
            :style="{
              top: barTop(f) + '%',
              height: barHeight(f) + '%',
              background: i === 0
                ? 'linear-gradient(180deg,#ffd08a,#fb923c)'
                : 'linear-gradient(180deg,#9fdcff,#38bdf8)'
            }"
          ></i>
        </div>
        <div class="lo num">{{ f.lo.toFixed(1) }}°</div>
        <div class="pp">降水 {{ f.pp }}%</div>
      </div>
    </div>
  </div>
</template>
