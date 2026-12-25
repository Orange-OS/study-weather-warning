<script setup>
import { computed, ref, watch } from 'vue'
import WeatherIcon from './WeatherIcon.vue'
import { loadDaily } from '../api/weather'
import { minus } from '../utils/format'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** { code, name } —— 双击地图上某个区县时传入 */
  district: { type: Object, default: null }
})

const emit = defineEmits(['update:modelValue'])

const loading = ref(false)
const error = ref('')
const rows = ref([])
const cache = new Map()

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

async function fetchForecast(code) {
  if (!code) return
  if (cache.has(code)) {
    rows.value = cache.get(code)
    error.value = ''
    return
  }
  loading.value = true
  error.value = ''
  rows.value = []
  const data = await loadDaily(code)
  loading.value = false
  if (!data || data.length === 0) {
    error.value = '该区县暂无预报数据'
    return
  }
  rows.value = data
  cache.set(code, data)
}

watch(
  () => [props.modelValue, props.district?.code],
  ([open, code]) => {
    if (open && code) fetchForecast(code)
  },
  { immediate: true }
)

/** 7 列温度条的归一化范围 */
const range = computed(() => {
  if (!rows.value.length) return { min: 0, span: 1 }
  const all = rows.value.flatMap((r) => [r.hi, r.lo])
  const min = Math.min(...all)
  const max = Math.max(...all)
  return { min, span: Math.max(1, max - min) }
})

const barTop = (r) => ((Math.max(...rows.value.map((x) => x.hi)) - r.hi) / range.value.span) * 100
const barHeight = (r) => Math.max(8, ((r.hi - r.lo) / range.value.span) * 100)
</script>

<template>
  <el-dialog
    v-model="visible"
    class="forecast-dialog"
    width="760px"
    align-center
    :lock-scroll="false"
    :show-close="true"
    :close-on-click-modal="true"
    destroy-on-close
  >
    <template #header>
      <div class="df-head">
        <span class="df-badge">7 DAY FORECAST</span>
        <span class="df-name">{{ district?.name || '区县' }}</span>
        <span class="df-code">{{ district?.code }}</span>
      </div>
    </template>

    <div v-if="loading" class="df-loading">
      <el-skeleton :rows="3" animated />
    </div>

    <div v-else-if="error" class="df-error">
      <el-empty :description="error" :image-size="72" />
    </div>

    <div v-else class="df-grid">
      <div v-for="(r, i) in rows" :key="r.date" class="df-col" :class="{ today: i === 0 }">
        <div class="df-week">{{ r.week }}</div>
        <div class="df-date num">{{ r.date }}</div>
        <div class="df-icon"><WeatherIcon :type="r.wx" :size="26" /></div>
        <div class="df-hi num">{{ r.hi > 0 ? '+' : '' }}{{ r.hi.toFixed(1) }}°</div>
        <div class="df-bar">
          <i
            :style="{
              top: barTop(r) + '%',
              height: barHeight(r) + '%',
              background: i === 0
                ? 'linear-gradient(180deg,#ffd08a,#fb923c)'
                : 'linear-gradient(180deg,#9fdcff,#38bdf8)'
            }"
          ></i>
        </div>
        <div class="df-lo num">{{ minus(r.lo) }}°</div>
        <div class="df-pp">降水 {{ r.pp }}%</div>
        <div class="df-sun">{{ r.sunrise }} / {{ r.sunset }}</div>
      </div>
    </div>

    <template #footer>
      <div class="df-foot">
        <span>数据源 Open-Meteo · 每日 4 次跑批</span>
        <el-button size="small" text @click="visible = false">关闭</el-button>
      </div>
    </template>
  </el-dialog>
</template>
