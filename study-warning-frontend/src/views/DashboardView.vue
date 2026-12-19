<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import HeaderBar from '../components/HeaderBar.vue'
import KpiPanel from '../components/KpiPanel.vue'
import StationList from '../components/StationList.vue'
import TrendChart from '../components/TrendChart.vue'
import MapPanel from '../components/MapPanel.vue'
import TimelineBar from '../components/TimelineBar.vue'
import ForecastPanel from '../components/ForecastPanel.vue'
import RankPanel from '../components/RankPanel.vue'
import PipelinePanel from '../components/PipelinePanel.vue'
import ColorScaleDialog from '../components/ColorScaleDialog.vue'
import { FORECAST, META, SERIES, STATIONS } from '../data/mock'
import { loadColorScales, loadSnapshot } from '../api/weather'
import {
  ELEMENTS,
  availableElementsFor,
  createDefaultColorScales,
  defaultScaleFor,
  readElementValue,
  resolveElement
} from '../config/elements'
import { cloneScale, normalizeScale, resolveDomain, validateScale } from '../utils/colorScale'

const stations = ref(STATIONS)
const stationsByTime = ref({})
const times = ref([])
const selectedTime = ref('')
const series = ref(SERIES)
/** 趋势图只画最近 8 档，避免点太密 */
const trendSeries = computed(() => series.value.slice(-8))
const forecast = ref(FORECAST)
/** 全区县逐日预报：{ 'MM-DD': { code: { hi, lo, pp, wx } } }，地图「预报」模式按它着色 */
const districtDaily = ref({})
/** 选中的网格文件（含时效列表），选完预报时间轴按它排档 */
const gridForecast = ref(null)
/** 选中的网格时效（小时） */
const gridStep = ref(null)
/** 七日预报当前跟随的区县（点地图区县或点位时切换），默认长安区 */
const forecastCode = ref('130102')
const meta = ref({ ...META, live: false })
/** 在地图上隐藏的点位（code 列表） */
const hiddenStations = ref([])
/** 预报模式下选中的预报日（MM-DD） */
const forecastDay = ref('')
/** 地图全屏（默认开启）：地图铺满整屏当背景，其余面板位置尺寸不变 */
const mapFull = ref(true)
/** 当前展示模式：observed（实况）| forecast（预报），由底部时间轴的切换按钮控制 */
const mapMode = ref('observed')
const ready = ref(false)
const scale = ref(1)
const stageWidth = ref(1920)
/** 地图当前着色要素 */
const activeElementKey = ref('temperature')
/** 各要素已保存的色卡（按 element key 存放） */
const colorScales = ref(createDefaultColorScales())
/** 管理弹窗编辑中的草稿预览（只作用于当前着色要素） */
const colorPreview = ref(null)
const colorScaleOpen = ref(false)

let refreshTimer = null

/** 「区县实况」列表当前展示的档位数据；未选或该档缺失时退回最新一档 */
const viewStations = computed(() => stationsByTime.value[selectedTime.value] || stations.value)

/** 当前预报日的全区县预报数据（与地图预报口径一致） */
const currentDayData = computed(() => districtDaily.value[forecastDay.value] || {})

/** 当前模式可用要素：预报模式只列有对应预报字段的要素 */
const availableElements = computed(() => availableElementsFor(mapMode.value))

/** 当前着色要素：当前模式下不可用时自动回落第一个可用要素 */
const activeElement = computed(() => {
  const list = availableElements.value
  return list.find((e) => e.key === activeElementKey.value) || list[0] || ELEMENTS[0]
})

/** 当前要素生效的色卡：管理弹窗预览草稿优先于已保存配置 */
const activeScale = computed(() => {
  const key = activeElement.value.key
  if (colorPreview.value?.element === key) return colorPreview.value.scale
  return colorScales.value[key] || defaultScaleFor(activeElement.value)
})

/** 当前要素着色区间：按当前档位/预报日的全部站点计算，点位显隐不影响 */
const activeDomain = computed(() => {
  const values = viewStations.value.map((s) =>
    readElementValue(s, activeElement.value, mapMode.value, currentDayData.value)
  )
  return resolveDomain(values, activeScale.value, activeElement.value)
})

function onScalePreview(payload) {
  if (payload && payload.element === activeElement.value.key) {
    const err = validateScale(payload.scale, activeElement.value)
    colorPreview.value = err ? null : { element: payload.element, scale: cloneScale(payload.scale) }
  } else {
    colorPreview.value = null
  }
}

function onScaleSaved(payload) {
  if (!payload?.element) return
  const el = resolveElement(payload.element)
  colorScales.value = {
    ...colorScales.value,
    [payload.element]: normalizeScale(payload.scale, el)
  }
  if (colorPreview.value?.element === payload.element) colorPreview.value = null
}

async function refreshColorScales() {
  const data = await loadColorScales()
  if (!data) return
  const next = { ...colorScales.value }
  ELEMENTS.forEach((el) => {
    if (data[el.key] !== undefined) next[el.key] = normalizeScale(data[el.key], el)
  })
  colorScales.value = next
}

/** 当前查看档位的 HH:mm（头部/KPI/时间轴共用） */
const viewTimeLabel = computed(() => {
  const t = selectedTime.value || ''
  return t ? String(t).slice(11, 16) : String(meta.value.updatedAt || '').slice(11, 16)
})

function selectTime(iso) {
  if (iso) selectedTime.value = iso
}

/** 预报轴默认停在第一条（今天） */
function ensureForecastDay() {
  if (!forecastDay.value) forecastDay.value = forecast.value[0]?.date || ''
}

function toggleStationVisibility(code) {
  const list = hiddenStations.value
  hiddenStations.value = list.includes(code) ? list.filter((c) => c !== code) : [...list, code]
}

function onGridChange(payload) {
  const previousFileId = gridForecast.value?.fileId
  gridForecast.value = payload
  const steps = payload?.steps || []
  if (!steps.length) {
    gridStep.value = null
    return
  }
  const keep = previousFileId === payload.fileId && steps.some((item) => item.step === gridStep.value)
  if (!keep) gridStep.value = steps[0].step
}

/**
 * 七日预报面板展示的数据：日期与星期沿用代表站那 7 条，
 * 高低温换成本区县当天的值（districtDaily 里已经按区县存好了，不用再请求）。
 */
const displayForecast = computed(() => {
  const dayMap = districtDaily.value
  const code = forecastCode.value
  return forecast.value.map((f) => {
    const d = dayMap?.[f.date]?.[code]
    return d ? { ...f, hi: d.hi, lo: d.lo, pp: d.pp, wx: d.wx || f.wx } : f
  })
})

/** 七日预报当前展示的区县名（点地图区县时跟着变），找不到就留空不渲染 */
const forecastDistrictName = computed(
  () => stations.value.find((s) => s.code === forecastCode.value)?.name || ''
)

async function refresh() {
  const snap = await loadSnapshot()
  if (snap && snap.stations?.length) {
    stations.value = snap.stations
    stationsByTime.value = snap.stationsByTime || {}
    times.value = snap.times || []
    // 默认最新档（times 已按时间倒序）；所选档位失效时回退
    if (!selectedTime.value || !stationsByTime.value[selectedTime.value]) {
      selectedTime.value = times.value[0] || ''
    }
    if (snap.series?.length) series.value = snap.series
    if (snap.districtDaily) districtDaily.value = snap.districtDaily
    if (snap.forecast?.length === 7) {
      forecast.value = snap.forecast
      // 预报数据刷新后，若之前选中的日期还在则保留，否则退回首日
      if (!forecast.value.some((f) => f.date === forecastDay.value)) {
        forecastDay.value = forecast.value[0]?.date || ''
      }
    }
    meta.value = { ...META, ...snap.meta }
    ensureForecastDay()
  }
  if (!ready.value) ready.value = true
}

/**
 * 大屏适配策略：
 *  - 高度固定 1080，按窗口高度算缩放比，保证纵向永远铺满；
 *  - 舞台宽度按「窗口宽 / 缩放比」反算，于是横向也永远铺满，
 *    多出来的宽度全部给中间列（左右两列固定 400），不会出现左右黑边；
 *  - 宽度限制在 1366~3840，竖屏等极端比例退化为居中留边，避免左列被压塌。
 */
function fit() {
  const raw = window.innerHeight / 1080
  const s = Math.max(0.3, Math.min(4, raw))
  let width = window.innerWidth / s
  let scaleToUse = s
  // 窗口过窄（竖屏/小窗）时按高度缩放会把左列挤塌，这时改为以最小宽度 1366 反算缩放
  if (width < 1366) {
    width = 1366
    scaleToUse = window.innerWidth / 1366
  }
  // 超宽屏不超过 3840，避免中间列被拉得过于扁平
  width = Math.min(width, 3840)
  if (width === 3840 && window.innerWidth / scaleToUse > 3840) {
    scaleToUse = window.innerWidth / 3840
  }
  scale.value = Number(scaleToUse.toFixed(4))
  stageWidth.value = Math.round(width)
}

onMounted(() => {
  fit()
  window.addEventListener('resize', fit)
  refresh()
  refreshColorScales()
  refreshTimer = setInterval(refresh, 60_000)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', fit)
  clearInterval(refreshTimer)
})
</script>

<template>
  <div class="viewport">
    <div class="stage" :style="{ width: stageWidth + 'px', transform: `scale(${scale})` }">
      <div class="bg"></div>

      <div class="screen" :class="{ 'map-full': mapFull }">
        <HeaderBar :meta="meta" :stations="viewStations" :live="!!meta.live" />

        <div class="body">
          <div class="col left">
            <KpiPanel :stations="viewStations" :meta="meta" :time-label="viewTimeLabel" />
            <StationList
              v-model:selected-time="selectedTime"
              :stations="viewStations"
              :times="times"
              :hidden-codes="hiddenStations"
              :active-element="activeElement"
              :color-scale="activeScale"
              :color-domain="activeDomain"
              :mode="mapMode"
              :forecast-data="currentDayData"
              @toggle-visibility="toggleStationVisibility"
            />
            <TrendChart :series="trendSeries" />
          </div>

          <div class="col mid">
            <MapPanel
              v-if="ready"
              :stations="viewStations"
              :meta="meta"
              :hidden-codes="hiddenStations"
              :mode="mapMode"
              :district-daily="districtDaily"
              :forecast-day="forecastDay"
              :active-element="activeElement"
              :color-scale="activeScale"
              :color-domain="activeDomain"
              :available-elements="availableElements"
              :grid-step="gridStep"
              @max-change="mapFull = $event"
              @update:mode="mapMode = $event"
              @update:active-element="activeElementKey = $event"
              @grid-change="onGridChange"
              @update:grid-step="gridStep = $event"
              @open-color-scale="colorScaleOpen = true"
              @select-station="forecastCode = $event"
            />
            <TimelineBar
              :series="series"
              :times="times"
              :selected-time="selectedTime"
              :meta="meta"
              :forecast="displayForecast"
              :selected-day="forecastDay"
              :mode="mapMode"
              :grid="gridForecast"
              :grid-step="gridStep"
              @select="selectTime"
              @select-day="forecastDay = $event"
              @update:mode="mapMode = $event"
              @select-step="gridStep = $event"
            />
          </div>

          <div class="col right">
            <ForecastPanel
              :forecast="displayForecast"
              :active-date="forecastDay"
              :district-name="forecastDistrictName"
              @select-date="forecastDay = $event"
            />
            <RankPanel :stations="viewStations" />
            <PipelinePanel :meta="meta" :live="!!meta.live" :station-count="stations.length" />
          </div>
        </div>

        <ColorScaleDialog
          v-model="colorScaleOpen"
          :scales="colorScales"
          :elements="ELEMENTS"
          :active-element-key="activeElement.key"
          :active-domain="activeDomain"
          @preview="onScalePreview"
          @saved="onScaleSaved"
        />
      </div>
    </div>
  </div>
</template>
