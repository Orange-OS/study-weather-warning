<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { mean, minus } from '../utils/format'

const props = defineProps({
  meta: { type: Object, required: true },
  stations: { type: Array, default: () => [] },
  live: { type: Boolean, default: false }
})

const now = ref(new Date())
let timer = null

onMounted(() => {
  timer = setInterval(() => (now.value = new Date()), 1000)
})
onBeforeUnmount(() => clearInterval(timer))

const pad = (n) => String(n).padStart(2, '0')

const clock = computed(() => {
  const d = now.value
  return `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
})

const dateText = computed(() => {
  const d = now.value
  const week = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()]
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${week}`
})

/** 当日时间进度（0~100%），用于头部底部的细进度条 */
const dayProgress = computed(() => {
  const d = now.value
  return ((d.getHours() * 3600 + d.getMinutes() * 60 + d.getSeconds()) / 86400) * 100
})

/** 观测档位：只取 HH:mm */
const observedAt = computed(() => {
  const t = props.meta?.updatedAt || ''
  const m = t.match(/(\d{2}:\d{2})/)
  return m ? m[1] : '--:--'
})

const avgTemp = computed(() => (props.stations.length ? mean(props.stations, 't') : null))

/** 数据完整率：本轮成功点位 / 总点位 */
const completeness = computed(() => {
  const total = props.stations.length
  if (!total) return '—'
  const failed = Number(props.meta?.failCount || 0)
  return `${Math.round(((total - failed) / total) * 100)}%`
})

const weatherSummary = computed(() => {
  if (!props.stations.length) return { text: '—', count: 0 }
  const tally = new Map()
  props.stations.forEach((s) => tally.set(s.wx, (tally.get(s.wx) || 0) + 1))
  const [text, count] = [...tally.entries()].sort((a, b) => b[1] - a[1])[0]
  return { text, count }
})
</script>

<template>
  <header>
    <!-- 左：关键指标（无边框，竖线分隔，不抢标题焦点） -->
    <div class="h-left">
      <el-tooltip content="weather_location 表中启用的采集点位" placement="bottom" :show-after="200">
        <div class="m">
          <span class="m-dot cyan"></span>
          <div class="m-body">
            <span class="m-k">监测点位</span>
            <span class="m-v num">{{ stations.length || 21 }}<i>个</i></span>
          </div>
        </div>
      </el-tooltip>

      <span class="m-sep"></span>

      <el-tooltip content="weather_current 最新一档的观测时间（上游 15 分钟一档）" placement="bottom" :show-after="200">
        <div class="m">
          <span class="m-dot teal"></span>
          <div class="m-body">
            <span class="m-k">观测档位</span>
            <span class="m-v num">{{ observedAt }}<i>15min</i></span>
          </div>
        </div>
      </el-tooltip>

      <span class="m-sep"></span>

      <el-tooltip content="全部点位气温平均值" placement="bottom" :show-after="200">
        <div class="m">
          <span class="m-dot amber"></span>
          <div class="m-body">
            <span class="m-k">全市均温</span>
            <span class="m-v num">{{ avgTemp === null ? '—' : minus(avgTemp) }}<i>℃</i></span>
          </div>
        </div>
      </el-tooltip>

      <span class="m-sep"></span>

      <el-tooltip content="本轮成功点位占比 · 右侧为主导天气与站点数" placement="bottom" :show-after="200">
        <div class="m">
          <span class="m-dot green"></span>
          <div class="m-body">
            <span class="m-k">完整率 · {{ weatherSummary.text }}</span>
            <span class="m-v num" :class="{ ok: completeness === '100%' }">{{ completeness }}<i>{{ weatherSummary.count }}站</i></span>
          </div>
        </div>
      </el-tooltip>
    </div>

    <!-- 中：标题（在指标与时钟之间居中，无图标） -->
    <div class="brand-center">
      <div class="brand-line">
        <span class="deco deco-l"></span>
        <span class="brand-t">石家庄市气象监测与预警大屏</span>
        <span class="deco deco-r"></span>
      </div>
      <div class="brand-s">SHIJIAZHUANG METEOROLOGICAL MONITORING DASHBOARD</div>
    </div>

    <!-- 右：状态 + 时钟（时钟作为右侧视觉重心） -->
    <div class="h-right">
      <div class="live" :class="{ off: !live }">
        <span class="dot"></span>{{ live ? 'LIVE' : 'SNAPSHOT' }}
      </div>
      <div class="clock">
        <div class="t num">{{ clock }}</div>
        <div class="d">{{ dateText }}</div>
      </div>
    </div>

    <!-- 头部底部：当日时间进度 -->
    <div class="daybar"><i :style="{ width: dayProgress + '%' }"></i></div>
  </header>
</template>
