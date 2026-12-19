<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import 'cesium/Build/Cesium/Widgets/widgets.css'
import './cesium.css'
import { loadSnapshot } from '../api/weather'
import { META, STATIONS } from '../data/mock'
import { formatElementValue } from '../config/elements'
import districtGeoJson from '../../build/districts/shijiazhuang-districts.geojson?raw'
import { createCesiumScene } from './cesiumScene'
import { buildWeatherLayer } from './weatherLayer'

const REFRESH_MS = 60_000
const GEOJSON = JSON.parse(districtGeoJson)

const containerEl = ref(null)
const creditEl = ref(null)
const weatherLayer = ref(buildWeatherLayer(STATIONS))
const observedAt = ref(META.updatedAt)
const dataMode = ref('loading')
const dataLoading = ref(false)
const initializing = ref(true)
const fatalError = ref('')
const contextLost = ref(false)
const refreshNotice = ref('')
const sceneNotice = ref('')
const selectedCode = ref(null)

const notice = computed(() => refreshNotice.value || sceneNotice.value)

let cesiumScene = null
let disposed = false
let hasLive = false
let inFlight = false
let refreshTimer = null

const selectedInfo = computed(() => {
  const code = selectedCode.value
  if (!code) return null
  const station = weatherLayer.value.stations.find((row) => row.code === code)
  const district = weatherLayer.value.districts.find((row) => row.code === code)
  if (!station && !district) return null
  const temperature = station ? station.temperature : district.temperature
  return {
    code,
    name: station?.name || district?.name || code,
    temperature: formatElementValue(temperature, 'temperature'),
    weather: station?.weather || '暂无天气现象',
    color: station?.color || district.color
  }
})

function useSnapshot() {
  if (hasLive) return
  weatherLayer.value = buildWeatherLayer(STATIONS)
  observedAt.value = META.updatedAt
  dataMode.value = 'snapshot'
  refreshNotice.value = '实况接口暂不可用，当前显示内置快照数据'
}

function applyLayer(next) {
  weatherLayer.value = next
  if (selectedCode.value && !next.districts.some((row) => row.code === selectedCode.value)) {
    selectCode(null)
  }
  cesiumScene?.setWeather(next)
  if (selectedCode.value) cesiumScene?.setSelected(selectedCode.value)
}

async function refresh() {
  if (inFlight || disposed || contextLost.value) return
  inFlight = true
  dataLoading.value = true
  try {
    const snap = await loadSnapshot()
    if (disposed) return
    if (snap?.stations?.length) {
      const next = buildWeatherLayer(snap.stations)
      if (!next.stations.length) throw new Error('快照中没有坐标有效的站点')
      hasLive = true
      applyLayer(next)
      observedAt.value = snap.meta.updatedAt || ''
      dataMode.value = 'live'
      refreshNotice.value = ''
    } else if (!hasLive) {
      useSnapshot()
    } else {
      refreshNotice.value = '实时数据刷新失败，继续显示上一次成功的数据'
    }
  } catch (error) {
    if (disposed) return
    console.warn('[cesium] 实况数据刷新失败：', error?.message || error)
    if (!hasLive) useSnapshot()
    else refreshNotice.value = '实时数据刷新失败，继续显示上一次成功的数据'
  } finally {
    inFlight = false
    if (!disposed) dataLoading.value = false
  }
}

function scheduleRefresh() {
  clearInterval(refreshTimer)
  if (disposed || !cesiumScene || contextLost.value || document.visibilityState !== 'visible') return
  refreshTimer = window.setInterval(refresh, REFRESH_MS)
}

function onVisibilityChange() {
  if (document.visibilityState === 'visible') {
    if (contextLost.value) return
    refresh()
    scheduleRefresh()
  } else {
    clearInterval(refreshTimer)
    refreshTimer = null
  }
}

function selectCode(code) {
  selectedCode.value = code || null
  cesiumScene?.setSelected(selectedCode.value)
}

function resetView() {
  cesiumScene?.resetView()
}

function dismissNotice() {
  refreshNotice.value = ''
  sceneNotice.value = ''
}

function reloadPage() {
  window.location.reload()
}

onMounted(async () => {
  window.addEventListener('visibilitychange', onVisibilityChange)
  refresh()

  try {
    const scene = await createCesiumScene({
      container: containerEl.value,
      creditContainer: creditEl.value,
      geoJson: GEOJSON,
      onSelect: selectCode,
      onWarning: (message) => {
        sceneNotice.value = message
      },
      onContextLost: () => {
        clearInterval(refreshTimer)
        contextLost.value = true
      }
    })
    if (disposed) {
      scene.destroy()
      return
    }
    cesiumScene = scene
    window.__cesiumWeatherScene = scene
    cesiumScene.setWeather(weatherLayer.value)
    if (selectedCode.value) cesiumScene.setSelected(selectedCode.value)
    initializing.value = false
    scheduleRefresh()
  } catch (error) {
    if (disposed) return
    console.error('[cesium] 三维地球初始化失败：', error)
    initializing.value = false
    fatalError.value = '当前浏览器未能初始化 WebGL 三维地球。请确认浏览器支持并已开启 WebGL 硬件加速，然后重新加载页面。'
  }
})

onBeforeUnmount(() => {
  disposed = true
  clearInterval(refreshTimer)
  window.removeEventListener('visibilitychange', onVisibilityChange)
  cesiumScene?.destroy()
  cesiumScene = null
  delete window.__cesiumWeatherScene
})
</script>

<template>
  <div class="cesium-page">
    <div ref="containerEl" class="globe"></div>
    <div ref="creditEl" class="credit-host" aria-hidden="true"></div>

    <header class="topbar">
      <div class="brand">
        <span class="brand-mark"></span>
        <div>
          <h1>石家庄气象三维地图</h1>
          <p>Cesium 三维实景 · 全市区县实况</p>
        </div>
      </div>
      <div class="top-actions">
        <span
          class="data-pill"
          :class="{ 'is-live': dataMode === 'live', 'is-loading': dataMode === 'loading' }"
        >
          {{ dataMode === 'live' ? '实时' : dataMode === 'snapshot' ? '快照' : '加载中' }}
        </span>
        <span class="time-pill">观测时间 {{ observedAt || '--' }}</span>
        <span v-if="dataLoading" class="data-loading" title="正在更新数据"></span>
        <button type="button" class="text-button" @click="resetView">回到全市</button>
        <RouterLink class="text-button" :to="{ name: 'dashboard' }">返回大屏</RouterLink>
      </div>
    </header>

    <aside class="legend-card glass-card">
      <p class="card-kicker">区县气温 · {{ weatherLayer.legend.min }} — {{ weatherLayer.legend.max }}</p>
      <div class="legend-gradient" :style="{ background: weatherLayer.legend.gradient }"></div>
      <div class="legend-ticks" aria-hidden="true">
        <span
          v-for="tick in weatherLayer.legend.ticks"
          :key="tick.value + tick.percent"
          :style="{ left: tick.percent + '%' }"
        >
          {{ tick.value }}
        </span>
      </div>
      <div class="legend-foot">
        <span>点击区县或站点查看详情</span>
        <span class="no-data-key">
          <span
            class="no-data-chip"
            :style="{ background: weatherLayer.legend.noDataColor }"
          ></span>
          无数据
        </span>
      </div>
    </aside>

    <aside v-if="selectedInfo" class="info-card glass-card">
      <header>
        <div>
          <h2>{{ selectedInfo.name }}</h2>
          <div class="code">{{ selectedInfo.code }}</div>
        </div>
        <button type="button" class="icon-button" aria-label="关闭站点详情" @click="selectCode(null)">
          ×
        </button>
      </header>
      <div class="temperature-row">
        <strong>{{ selectedInfo.temperature }}</strong>
        <span class="temperature-dot" :style="{ background: selectedInfo.color, color: selectedInfo.color }"></span>
      </div>
      <dl class="detail-grid">
        <dt>天气现象</dt>
        <dd>{{ selectedInfo.weather }}</dd>
        <dt>观测时间</dt>
        <dd>{{ observedAt || '--' }}</dd>
      </dl>
    </aside>

    <div v-if="notice" class="notice" role="status">
      <span>{{ notice }}</span>
      <button type="button" class="icon-button" aria-label="关闭提示" @click="dismissNotice">×</button>
    </div>

    <div v-if="initializing" class="loading-layer">
      <div class="loading-card">
        <span class="spinner"></span>
        <span>正在初始化三维地球</span>
      </div>
    </div>

    <div v-if="fatalError" class="loading-layer">
      <div class="fatal-card glass-card">
        <h2>三维地球初始化失败</h2>
        <p>{{ fatalError }}</p>
        <button type="button" class="text-button" @click="reloadPage">重新加载</button>
      </div>
    </div>

    <div v-if="contextLost" class="loading-layer">
      <div class="fatal-card glass-card">
        <h2>三维地球已停止绘制</h2>
        <p>WebGL 绘图上下文已丢失，重新加载页面即可恢复。</p>
        <button type="button" class="text-button" @click="reloadPage">重新加载</button>
      </div>
    </div>
  </div>
</template>
