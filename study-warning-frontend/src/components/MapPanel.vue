<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import maplibregl from 'maplibre-gl'
import { Grid, FullScreen, Picture, RefreshLeft, Location, DataLine, Calendar } from '@element-plus/icons-vue'
import WeatherIcon from './WeatherIcon.vue'
import DistrictForecastDialog from './DistrictForecastDialog.vue'
import { tempColor, minus, bjHourLabel } from '../utils/format'
import { degToDir, loadGridFiles, loadGridSources, loadGridSteps } from '../api/weather'

const props = defineProps({
  stations: { type: Array, required: true },
  meta: { type: Object, required: true },
  /** 在地图上隐藏的站点 code（由「区县实况」列表的眼睛按钮控制） */
  hiddenCodes: { type: Array, default: () => [] },
  /** 地图着色口径：observed = 当前档位实况，forecast = 选中预报日的最高温 */
  mode: { type: String, default: 'observed' },
  /** 全区县逐日预报 { 'MM-DD': { code: { hi, lo, pp, wx } } } */
  districtDaily: { type: Object, default: () => ({}) },
  /** 选中的预报日（MM-DD） */
  forecastDay: { type: String, default: '' }
})

/** 地图上报自己的全屏状态与着色模式；模式状态由 App 持有，与右侧竖排栏按钮同源 */
const emit = defineEmits(['max-change', 'update:mode', 'grid-change', 'select-station'])

/** 矢量瓦片根地址：由 nginx 反代到 martin，形如 http://host/tiles/ */
const TILE_BASE = new URL('tiles/', window.location.href).href
const DISTRICT_SOURCE = 'county_boundary'

/**
 * 底图样式（Esri，全部免 key，URL 顺序 {z}/{y}/{x}）。
 * 不做自动兜底切换：选了哪个就是哪个，不可用就只显示背景 + 叠加层。
 */
const BASEMAPS = {
  dark: {
    label: '暗灰',
    url: 'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}',
    paint: {
      'raster-opacity': 1,
      'raster-saturation': 0.35,
      'raster-contrast': 0.18,
      'raster-brightness-min': 0.04,
      'raster-brightness-max': 0.78
    }
  },
  imagery: {
    label: '卫星',
    url: 'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}',
    paint: {
      'raster-opacity': 1,
      'raster-saturation': 0.2,
      'raster-contrast': 0.12,
      'raster-brightness-min': 0.06,
      'raster-brightness-max': 0.86
    }
  },
  light: {
    label: '浅灰',
    url: 'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/{z}/{y}/{x}',
    paint: {
      'raster-opacity': 0.96,
      'raster-saturation': 0.05,
      'raster-contrast': 0.1,
      'raster-brightness-min': 0.1,
      'raster-brightness-max': 0.62
    }
  }
}

// 默认卫星影像（暗灰、浅灰可在图层面板里切换）
const basemapKey = ref('imagery')

/**
 * 右侧竖排操作栏：原来所有操作都塞在「图层控制」一个按钮的弹层里，
 * 现在拆成 底图样式 / 叠加图层 / 复位视野 三个独立按钮，各开各的弹层。
 */
const basemapOpen = ref(false)
const layerOpen = ref(false)

// 同时只允许一个弹层展开
watch(basemapOpen, (v) => {
  if (v) {
    layerOpen.value = false
  }
})
watch(layerOpen, (v) => {
  if (v) {
    basemapOpen.value = false
  }
})

/** 叠加图层开关（el-checkbox-group 绑定数组）；点位开关已独立成按钮，不在这里 */
const layerChecks = ref(['fill', 'border'])

const layerOptions = [
  { key: 'fill', label: '区县气温' },
  { key: 'border', label: '区县边界' },
  { key: 'city', label: '市界轮廓' }
]

/** 监测点位总开关：从「叠加图层」弹层里移出来，做成竖排栏上的独立按钮 */
const stationsOn = ref(true)

/** 实际可见点位数 = 全部点位 - 「区县实况」列表里被单点隐藏的 */
const visibleStationCount = computed(
  () => props.stations.length - (props.hiddenCodes?.length || 0)
)

const stationsTitle = computed(() =>
  stationsOn.value
    ? `监测点位：已显示 ${visibleStationCount.value} 站（点击隐藏）`
    : `监测点位：已隐藏（点击显示 ${visibleStationCount.value} 站）`
)

/**
 * 石家庄市域 bbox（22 个区县并集的范围）。
 * 区县几何已不在前端，视野只能靠常量；数值来自 DataV 130100_full 的实测外框。
 */
const CITY_BBOX = { west: 113.525, south: 37.435, east: 115.483, north: 38.763 }

/**
 * 默认缩放等级 = 「市域刚好铺满可视区」的实测等级 + 偏移。
 *   负值 = 视野更宽：市域四周留白、能看到一点周边县市；
 *   正值 = 更聚焦：市域贴边，超过 +0.5 后轮廓会被裁掉。
 * 首屏、复位视野、全屏/窗口尺寸变化后统一走这一个值，改这里就是改默认视野。
 * 线上临时试算不用改代码：地址栏加 ?zoomBias=-0.8（范围 -3 ~ 3）。
 *
 * 实测参考（1920×953 视口，铺满档 ≈ 8.45 级）：
 *   -0.5  → ≈7.95，市域四周留白、露出周边县市（当前取值）
 *   0     → ≈8.45，市域顶到上下边缘，区县贴边显得拥挤
 *   +0.3  → ≈8.75，区县更聚焦，北侧行唐县开始贴顶
 */
const DEFAULT_ZOOM_BIAS = -0.5

/** 默认缩放偏移的落地区间（防止误调把市域整块挤出可视区） */
const ZOOM_BIAS_RANGE = { min: -3, max: 3 }

/** 取景完成后的绝对等级上下限：min 保住底图瓦片不糊，max 保住区县不被过度放大 */
const ZOOM_LIMIT = { min: 5, max: 10 }

/** 首屏中心（石家庄市中心），仅作 fitToCity 之前的落脚点 */
const INITIAL_CENTER = [114.514, 38.042]
const INITIAL_ZOOM = 9.2

/** 生效的缩放偏移：地址栏 ?zoomBias= 优先，其次 DEFAULT_ZOOM_BIAS */
const ZOOM_BIAS = (() => {
  const raw = new URLSearchParams(window.location.search).get('zoomBias')
  const parsed = Number.parseFloat(raw)
  if (!Number.isFinite(parsed)) return DEFAULT_ZOOM_BIAS
  return Math.min(ZOOM_BIAS_RANGE.max, Math.max(ZOOM_BIAS_RANGE.min, parsed))
})()

const mapEl = ref(null)
const map = shallowRef(null)
const markerEls = new Map()
const tip = ref({ show: false, x: 0, y: 0, name: '', code: '', temp: null, hasData: false })

const selected = ref(props.stations.find((s) => s.code === '130125') || props.stations[0])

/** 双击区县弹出的 7 天预报 */
const forecastOpen = ref(false)
const forecastTarget = ref(null)

/**
 * 地图全屏（默认态）：地图铺满整个大屏并沉到最底层，
 * 头部、左列、右列、时间轴的位置尺寸全部不变，照旧浮在地图之上。
 * 只影响地图的定位，不改动任何面板布局；由 App.vue 的 .screen.map-full 承接。
 */
const mapMax = ref(true)

function toggleMax() {
  mapMax.value = !mapMax.value
  emit('max-change', mapMax.value)
  // 容器尺寸变化后必须让 MapLibre 重新测量画布；再按新尺寸把市域重新铺满
  afterContainerResize()
}

/** Esc 退出全屏（全屏是默认态，需要一条键盘退路；预报弹窗打开时交给弹窗处理） */
function onKeydown(e) {
  if (e.key !== 'Escape' || e.repeat || !mapMax.value || forecastOpen.value) return
  toggleMax()
}

/**
 * 容器尺寸变化后的统一收尾：重测画布 → 重新取景。
 */
function afterContainerResize() {
  nextTick(() => {
    requestAnimationFrame(() => {
      const m = map.value
      if (!m) return
      m.resize()
      fitToCity(m)
    })
  })
}

const legend = computed(() => {
  const list = modeStations.value
  const cold = list.filter((s) => s.t < -0.5).length
  const near = list.filter((s) => s.t >= -0.5 && s.t < 0.5).length
  const warm = list.filter((s) => s.t >= 0.5).length
  return { cold, near, warm }
})

const windText = computed(() => {
  const s = selected.value
  return `${degToDir(s.wd)} ${s.w.toFixed(1)} km/h`
})

/** 当前预报日下、全部区县的预报值：{ code: { hi, lo, pp, wx } } */
const currentDayForecast = computed(() => props.districtDaily?.[props.forecastDay] || {})

/** 选区预报数据是否就绪（没抓到 daily 时地图只能沿用实况着色） */
const forecastReady = computed(() => Object.keys(currentDayForecast.value).length > 0)

/**
 * 地图着色口径：
 *   forecast —— 用选中预报日的最高温顶替 t，色块、点位标签、图例、KPI 一起跟着换；
 *   该区县缺预报时回退实况温度，避免色块出现空洞。
 */
const modeStations = computed(() => {
  if (props.mode !== 'forecast') return props.stations
  const day = currentDayForecast.value
  return props.stations.map((s) => {
    const d = day[s.code]
    if (!d || !Number.isFinite(d.hi)) return { ...s, fcMissing: true }
    return { ...s, t: d.hi, hi: d.hi, lo: d.lo, pp: d.pp, wx: d.wx || s.wx, fcMissing: false }
  })
})

const selectedForecast = computed(() => currentDayForecast.value[selected.value?.code] || null)

/** 预报温度显示：正值带 +，无数据给 -- */
const fmtT = (v) => (Number.isFinite(v) ? `${v > 0 ? '+' : ''}${v.toFixed(1)}` : '--')

/** 网格数据源面板是否展开：点「预报」才弹出，再点一次收起，切回实况自动收起 */
const gridOpen = ref(false)

/** 切换地图着色口径（与底部时间轴的实况/预报切换同源），同时控制网格面板的显隐 */
function switchMode(next) {
  if (next === 'forecast') {
    const entering = props.mode !== 'forecast'
    if (entering) emit('update:mode', 'forecast')
    // 首次进入预报就展开面板；已在预报模式时再点一次是开/关切换
    gridOpen.value = entering ? true : !gridOpen.value
    return
  }
  if (props.mode !== 'observed') emit('update:mode', 'observed')
  gridOpen.value = false
}

/* ── 预报模式的网格数据源选择：数据源 → 起报时间 → 要素 → 时效 ───────── */

const gridSources = ref([])
const gridFiles = ref([])
const gridSteps = ref([])
const gridSourceCode = ref('')
const gridFileId = ref(null)
const gridParam = ref('')
const gridLoading = ref(false)

/** 要素编码 → 中文名（表里是 GRIB 短名，直接展示太生硬） */
const PARAM_LABELS = {
  '2t': '2 米气温',
  '2d': '2 米露点',
  mn2t6: '6h 最低温',
  mx2t6: '6h 最高温',
  tp: '总降水',
  tprate: '降水率',
  '10u': '10 米 U 风',
  '10v': '10 米 V 风',
  '10fg6': '6h 最大阵风',
  msl: '海平面气压',
  mucape: '对流有效位能',
  ptype: '降水类型',
  tcc: '总云量',
  sf: '降雪'
}

const paramOptions = computed(() => {
  const src = gridSources.value.find((s) => s.sourceCode === gridSourceCode.value)
  const file = gridFiles.value.find((f) => f.id === gridFileId.value)
  const raw = (file?.paramCodes || src?.paramCodes || '').trim()
  if (!raw || raw === '*') return [{ value: '*', label: '全部要素' }]
  return raw.split(',').map((code) => {
    const key = code.trim()
    return { value: key, label: PARAM_LABELS[key] ? `${PARAM_LABELS[key]}（${key}）` : key }
  })
})

/** 起报时间展示：UTC → 北京时间 */
const initLabel = bjHourLabel

async function loadSourcesOnce() {
  if (gridSources.value.length) return
  gridSources.value = await loadGridSources()
  if (!gridSourceCode.value && gridSources.value.length) {
    gridSourceCode.value = gridSources.value[0].sourceCode
    await onSourceChange(gridSourceCode.value)
  }
}

async function onSourceChange(code) {
  gridLoading.value = true
  try {
    gridFiles.value = await loadGridFiles(code)
    gridFileId.value = gridFiles.value[0]?.id ?? null
    gridParam.value = paramOptions.value[0]?.value || ''
    await onFileChange(gridFileId.value)
  } finally {
    gridLoading.value = false
  }
}

async function onFileChange(fileId) {
  gridSteps.value = fileId ? await loadGridSteps(fileId) : []
  gridParam.value = paramOptions.value[0]?.value || gridParam.value
  emitGrid()
}

/** 三项都齐了才把时效推给时间轴 */
function emitGrid() {
  const src = gridSources.value.find((s) => s.sourceCode === gridSourceCode.value)
  const file = gridFiles.value.find((f) => f.id === gridFileId.value)
  if (!src || !file || !gridSteps.value.length) {
    emit('grid-change', null)
    return
  }
  emit('grid-change', {
    sourceCode: src.sourceCode,
    sourceName: src.sourceName,
    fileId: file.id,
    initTime: file.initTime,
    initLabel: initLabel(file.initTime),
    param: gridParam.value,
    paramLabel: paramOptions.value.find((p) => p.value === gridParam.value)?.label || gridParam.value,
    steps: gridSteps.value
  })
}

// 面板展开时按需拉一次数据源
watch(
  gridOpen,
  (open) => {
    if (open) loadSourcesOnce()
  },
  { immediate: true }
)

/** 气温自适应区间（固定 −2~+2 在温差小的时段用不出层次） */
const tempRange = computed(() => {
  const values = modeStations.value.map((s) => s.t)
  const min = Math.min(...values)
  const max = Math.max(...values)
  return { min, max, span: Math.max(0.4, max - min) }
})

function mixHex(a, b, k) {
  const pa = [1, 3, 5].map((i) => parseInt(a.substr(i, 2), 16))
  const pb = [1, 3, 5].map((i) => parseInt(b.substr(i, 2), 16))
  return '#' + pa.map((v, i) => Math.round(v + (pb[i] - v) * k).toString(16).padStart(2, '0')).join('')
}

/** 单个温度 → 颜色（与图例色阶一致） */
function adaptiveColor(t) {
  const { min, span } = tempRange.value
  const anchors = [
    [min, '#1e5aa8'],
    [min + span * 0.33, '#0e9aa7'],
    [min + span * 0.66, '#2fa05f'],
    [min + span, '#dd8a1c']
  ]
  if (t <= anchors[0][0]) return anchors[0][1]
  for (let i = 0; i < anchors.length - 1; i++) {
    const [t0, c0] = anchors[i]
    const [t1, c1] = anchors[i + 1]
    if (t <= t1) return mixHex(c0, c1, (t - t0) / (t1 - t0))
  }
  return anchors[anchors.length - 1][1]
}

/** 矢量瓦片里没有温度字段，按 adcode 生成 match 颜色表达式 */
const districtMatchColor = computed(() => {
  const expr = ['match', ['get', 'adcode']]
  modeStations.value.forEach((s) => expr.push(s.code, adaptiveColor(s.t)))
  expr.push('#5b7a92')
  return expr
})

const FILL_OPACITY = [
  'case',
  ['boolean', ['feature-state', 'selected'], false], 0.94,
  ['boolean', ['feature-state', 'hover'], false], 0.82,
  0.62
]

const LINE_WIDTH = ['case', ['boolean', ['feature-state', 'selected'], false], 2.6, 1.3]
const LINE_COLOR = ['case', ['boolean', ['feature-state', 'selected'], false], '#9ef0ff', 'rgba(150,214,244,.62)']
const LINE_OPACITY = ['case', ['boolean', ['feature-state', 'selected'], false], 1, 0.95]

let overlayDone = false
let alive = true
let hoveredCode = null
let selectedCode = null
let resizeObserver = null
let resizeRaf = 0

/**
 * 把市域装进可视区：用 map.project 量像素后迭代收敛，再套 ZOOM_BIAS。
 * （不用投影公式：MapLibre 的 fitBounds padding 在此版本会多算一倍，公式口径也容易偏）
 */
function fitToCity(m, padding = { top: 72, bottom: 68, left: 66, right: 66 }, maxZoom = ZOOM_LIMIT.max) {
  const { west, south, east, north } = CITY_BBOX
  const el = m.getContainer()
  const availW = Math.max(160, el.clientWidth - padding.left - padding.right)
  const availH = Math.max(160, el.clientHeight - padding.top - padding.bottom)

  m.jumpTo({ center: [(west + east) / 2, (south + north) / 2], zoom: 8.5 })

  // 迭代到 bbox 恰好占满可用区域（2~3 次即可收敛）
  for (let i = 0; i < 8; i++) {
    const nw = m.project([west, north])
    const se = m.project([east, south])
    const ratio = Math.max((se.x - nw.x) / availW, (se.y - nw.y) / availH)
    if (!Number.isFinite(ratio) || ratio <= 0) break
    if (Math.abs(ratio - 1) < 0.008) break
    m.jumpTo({ zoom: m.getZoom() - Math.log2(ratio) })
  }

  // 套用默认缩放偏移（负值 = 视野更宽），并夹在合理区间
  const fitted = m.getZoom()
  m.jumpTo({ zoom: Math.min(maxZoom, Math.max(ZOOM_LIMIT.min, fitted + ZOOM_BIAS)) })
}

/** 复位视野：把市域重新铺满可视区（等同首屏取景），并清掉旋转/俯仰 */
function resetView() {
  const m = map.value
  if (!m) return
  m.easeTo({ bearing: 0, pitch: 0, duration: 0 })
  fitToCity(m)
}

function addDistrictLayers(m) {
  m.addSource('districts', {
    type: 'vector',
    tiles: [`${TILE_BASE}${DISTRICT_SOURCE}/{z}/{x}/{y}`],
    minzoom: 0,
    maxzoom: 14,
    promoteId: 'adcode'
  })
  m.addLayer({
    id: 'districts-fill',
    type: 'fill',
    source: 'districts',
    'source-layer': DISTRICT_SOURCE,
    paint: {
      'fill-color': districtMatchColor.value,
      'fill-opacity': FILL_OPACITY,
      'fill-outline-color': 'rgba(0,0,0,0)'
    }
  })
  m.addLayer({
    id: 'districts-line',
    type: 'line',
    source: 'districts',
    'source-layer': DISTRICT_SOURCE,
    paint: {
      'line-color': LINE_COLOR,
      'line-width': LINE_WIDTH,
      'line-opacity': LINE_OPACITY
    }
  })

  // 市界（city_boundary 只有 1 条，默认关闭）
  m.addSource('city', {
    type: 'vector',
    tiles: [`${TILE_BASE}city_boundary/{z}/{x}/{y}`],
    minzoom: 0,
    maxzoom: 14,
    promoteId: 'adcode'
  })
  m.addLayer({
    id: 'city-line',
    type: 'line',
    source: 'city',
    'source-layer': 'city_boundary',
    layout: { visibility: 'none' },
    paint: { 'line-color': '#9ef0ff', 'line-width': 2.2, 'line-opacity': 0.9, 'line-blur': 0.3 }
  })
}

/** 切换底图样式：只改 source tiles 与 raster paint，不重建地图 */
function setBasemap(key) {
  const cfg = BASEMAPS[key]
  const m = map.value
  if (!cfg || !m) return
  basemapKey.value = key
  try {
    m.getSource('base')?.setTiles([cfg.url])
    Object.entries(cfg.paint).forEach(([prop, value]) => m.setPaintProperty('base', prop, value))
  } catch (e) {
    console.error('[map] 切换底图失败：', e?.message || e)
  }
}

/** 应用叠加层开关 */
function applyLayerState() {
  const m = map.value
  if (!m) return
  const on = (k) => layerChecks.value.includes(k)
  const setVis = (id, visible) => {
    if (m.getLayer(id)) m.setLayoutProperty(id, 'visibility', visible ? 'visible' : 'none')
  }
  setVis('districts-fill', on('fill'))
  setVis('districts-line', on('border'))
  setVis('city-line', on('city'))
  syncMarkerVisibility()
}

/** 点位显隐 = 独立总开关 + 单站点隐藏列表 */
function syncMarkerVisibility() {
  const master = stationsOn.value
  const hidden = new Set(props.hiddenCodes || [])
  markerEls.forEach((el, code) => {
    el.style.display = master && !hidden.has(code) ? '' : 'none'
  })
}

watch(layerChecks, applyLayerState, { deep: true })

watch(() => props.hiddenCodes, syncMarkerVisibility, { deep: true })

watch(stationsOn, syncMarkerVisibility)

/** 时间轴切换档位、工具条切换实况/预报后，点位数值、区县填色、选中卡都要跟着换 */
watch(
  modeStations,
  (list) => {
    if (!list?.length || !map.value) return
    list.forEach((s) => {
      const el = markerEls.get(s.code)
      if (!el) return
      el.style.setProperty('--c', tempColor(s.t))
      const tag = el.querySelector('.tag')
      if (tag) tag.innerHTML = `${fmtT(s.t)}°<i>${s.name}</i>`
    })
    try {
      if (map.value.getLayer('districts-fill')) {
        map.value.setPaintProperty('districts-fill', 'fill-color', districtMatchColor.value)
      }
    } catch (e) {
      /* 图层未就绪 */
    }
    const cur = props.stations.find((x) => x.code === selected.value.code)
    if (cur) selected.value = cur
  },
  { deep: true }
)

/** 选中高亮走 feature-state，不需要额外几何 */
function applySelectedState(code) {
  const m = map.value
  if (!m?.getSource('districts')) return
  if (selectedCode && selectedCode !== code) {
    m.setFeatureState({ source: 'districts', sourceLayer: DISTRICT_SOURCE, id: selectedCode }, { selected: false })
  }
  selectedCode = code
  m.setFeatureState({ source: 'districts', sourceLayer: DISTRICT_SOURCE, id: code }, { selected: true })
}

function bindDistrictInteraction(m) {
  m.on('mousemove', 'districts-fill', (e) => {
    if (!e.features?.length) return
    const p = e.features[0].properties || {}
    const code = p.adcode
    if (hoveredCode && hoveredCode !== code) {
      m.setFeatureState({ source: 'districts', sourceLayer: DISTRICT_SOURCE, id: hoveredCode }, { hover: false })
    }
    hoveredCode = code
    m.setFeatureState({ source: 'districts', sourceLayer: DISTRICT_SOURCE, id: code }, { hover: true })
    m.getCanvas().style.cursor = 'pointer'

    const station = modeStations.value.find((s) => s.code === code)
    tip.value = {
      show: true,
      x: e.point.x,
      y: e.point.y,
      name: p.name || station?.name || code,
      code,
      temp: station ? station.t : null,
      hasData: !!station
    }
  })

  m.on('mouseleave', 'districts-fill', () => {
    if (hoveredCode) m.setFeatureState({ source: 'districts', sourceLayer: DISTRICT_SOURCE, id: hoveredCode }, { hover: false })
    hoveredCode = null
    m.getCanvas().style.cursor = ''
    tip.value.show = false
  })

  m.on('click', 'districts-fill', (e) => {
    const code = e.features?.[0]?.properties?.adcode
    const station = props.stations.find((s) => s.code === code)
    if (station) focusStation(station)
  })

  // 双击区县：弹窗展示该区县 7 天预报
  m.on('dblclick', 'districts-fill', (e) => {
    const props0 = e.features?.[0]?.properties || {}
    if (!props0.adcode) return
    forecastTarget.value = { code: props0.adcode, name: props0.name || props0.adcode }
    forecastOpen.value = true
  })
}

function renderMarkers() {
  const m = map.value
  if (!m) return
  modeStations.value.forEach((s) => {
    const el = document.createElement('div')
    el.className = `mk${s.minor ? ' minor' : ''}${s.code === selected.value.code ? ' active' : ''}`
    el.style.setProperty('--c', tempColor(s.t))
    el.innerHTML = `<span class="ring"></span><span class="core"></span>
      <span class="tag">${fmtT(s.t)}°<i>${s.name}</i></span>`
    el.addEventListener('click', () => focusStation(s))
    new maplibregl.Marker({ element: el, anchor: 'center' }).setLngLat([s.lon, s.lat]).addTo(m)
    markerEls.set(s.code, el)
  })
}

function focusStation(station) {
  // 预报模式下的站点对象是着色用的临时拷贝（t 被换成了最高温），
  // 选中态要回到实况原始对象，否则切回实况会显示成预报值
  const base = props.stations.find((s) => s.code === station.code) || station
  selected.value = base
  markerEls.forEach((el, code) => el.classList.toggle('active', code === base.code))
  applySelectedState(base.code)
  // 通知外部：右侧「七日预报」跟着切到这个区县
  emit('select-station', base.code)
}

function buildOverlay() {
  if (overlayDone || !map.value || !alive) return
  // style 还没加载完时 addSource/addLayer 会直接抛错：等下一步 style.load 再建
  if (!map.value.isStyleLoaded()) {
    map.value.once('style.load', buildOverlay)
    return
  }
  overlayDone = true
  const m = map.value

  try {
    addDistrictLayers(m)
    bindDistrictInteraction(m)
    applySelectedState(selected.value.code)
  } catch (err) {
    console.error('[map] 区县图层初始化失败：', err?.message || err)
  }

  renderMarkers()
  applyLayerState()
  fitToCity(m)
}

onMounted(() => {
  map.value = new maplibregl.Map({
    container: mapEl.value,
    style: {
      version: 8,
      sources: {
        base: {
          type: 'raster',
          tiles: [BASEMAPS[basemapKey.value].url],
          tileSize: 256,
          attribution: '© Esri'
        }
      },
      layers: [
        { id: 'bg', type: 'background', paint: { 'background-color': '#061019' } },
        { id: 'base', type: 'raster', source: 'base', paint: BASEMAPS[basemapKey.value].paint }
      ]
    },
    center: INITIAL_CENTER,
    zoom: INITIAL_ZOOM,
    attributionControl: false
  })

  // 比例尺：用 MapLibre 原生控件（随缩放自动换 m/km 并显示数值），
  // 不再用装饰性横线。右下角定位由 .maplibregl-ctrl-bottom-right 的 CSS 接管。
  map.value.addControl(new maplibregl.ScaleControl({ maxWidth: 110, unit: 'metric' }), 'bottom-right')

  map.value.on('load', buildOverlay)
  map.value.on('style.load', buildOverlay)
  setTimeout(buildOverlay, 1200)

  // 双击用于弹预报，关掉地图自带的双击缩放免得抢事件
  map.value.doubleClickZoom.disable()

  // 舞台宽度随窗口自适应 -> 容器尺寸变化时必须让 MapLibre 重新测量
  resizeObserver = new ResizeObserver(() => {
    cancelAnimationFrame(resizeRaf)
    resizeRaf = requestAnimationFrame(() => map.value?.resize())
  })
  resizeObserver.observe(mapEl.value)

  // 运维/排障句柄
  window.__meteoMap = map.value

  window.addEventListener('keydown', onKeydown)
})

onBeforeUnmount(() => {
  alive = false
  cancelAnimationFrame(resizeRaf)
  resizeObserver?.disconnect()
  window.removeEventListener('keydown', onKeydown)
  map.value?.remove()
  map.value = null
})
</script>

<template>
  <div class="mapwrap" :class="{ 'is-max': mapMax }">
    <div id="map" ref="mapEl"></div>
    <div class="map-grid"></div>
    <div class="map-veil"></div>

    <div class="map-tools" @click.stop>
      <el-button
        class="map-tool"
        :class="{ 'is-on': mapMax }"
        circle
        :title="mapMax ? '退出全屏（回到三列布局，Esc）' : '地图全屏：铺满整个大屏背景'"
        @click="toggleMax"
      >
        <el-icon><FullScreen /></el-icon>
      </el-button>
    </div>

    <!-- 右侧竖排操作栏：底图 / 图层 / 实况·预报 / 点位 / 复位，图标 + 文字，各自独立 -->
    <div class="map-rail" @click.stop>
      <el-popover
        v-model:visible="basemapOpen"
        placement="left"
        :width="186"
        trigger="click"
        popper-class="map-layer-pop"
      >
        <template #reference>
          <el-button
            class="map-tool has-lbl"
            :class="{ 'is-on': basemapOpen }"
            :title="`底图样式：${BASEMAPS[basemapKey].label}`"
          >
            <el-icon><Picture /></el-icon>
            <span class="mt-t">底图</span>
          </el-button>
        </template>

        <div class="lp-h">底图样式</div>
        <el-radio-group v-model="basemapKey" class="lp-radios" @change="setBasemap">
          <el-radio v-for="(cfg, key) in BASEMAPS" :key="key" :value="key">{{ cfg.label }}</el-radio>
        </el-radio-group>
      </el-popover>

      <el-popover
        v-model:visible="layerOpen"
        placement="left"
        :width="186"
        trigger="click"
        popper-class="map-layer-pop"
      >
        <template #reference>
          <el-button class="map-tool has-lbl" :class="{ 'is-on': layerOpen }" title="叠加图层">
            <el-icon><Grid /></el-icon>
            <span class="mt-t">图层</span>
          </el-button>
        </template>

        <div class="lp-h">叠加图层</div>
        <el-checkbox-group v-model="layerChecks" class="lp-checks">
          <el-checkbox v-for="opt in layerOptions" :key="opt.key" :value="opt.key">{{ opt.label }}</el-checkbox>
        </el-checkbox-group>
      </el-popover>

      <div class="rail-sep"></div>
      <el-button
        class="map-tool has-lbl"
        :class="{ 'is-on': mode === 'observed' }"
        title="地图按当前档位的实况气温着色"
        @click="switchMode('observed')"
      >
        <el-icon><DataLine /></el-icon>
        <span class="mt-t">实况</span>
      </el-button>
      <el-button
        class="map-tool has-lbl"
        :class="{ 'is-on': mode === 'forecast' }"
        title="地图按选中预报日的最高温着色（预报数据未就绪时沿用实况）"
        @click="switchMode('forecast')"
      >
        <el-icon><Calendar /></el-icon>
        <span class="mt-t">预报</span>
      </el-button>
      <div class="rail-sep"></div>

      <el-button
        class="map-tool has-lbl"
        :class="{ 'is-on': stationsOn, 'is-dim': !stationsOn }"
        :title="stationsTitle"
        @click="stationsOn = !stationsOn"
      >
        <el-icon><Location /></el-icon>
        <span class="mt-t">点位</span>
      </el-button>

      <el-button class="map-tool has-lbl" title="复位视野（市域铺满）" @click="resetView">
        <el-icon><RefreshLeft /></el-icon>
        <span class="mt-t">复位</span>
      </el-button>
    </div>

    <div
      v-if="tip.show"
      class="map-tip"
      :style="{ left: tip.x + 14 + 'px', top: tip.y + 10 + 'px' }"
    >
      <b>{{ tip.name }}</b>
      <span>{{ tip.code }}</span>
      <div v-if="tip.hasData">{{ mode === 'forecast' ? '最高温' : '气温' }} {{ tip.temp > 0 ? '+' : '' }}{{ tip.temp?.toFixed(1) }} ℃</div>
      <div v-else class="na">无监测点</div>
    </div>

    <div class="map-card">
      <div class="cap">{{ mode === 'forecast' ? `FORECAST · ${forecastDay || '--'}` : 'SELECTED STATION' }}</div>
      <div class="nm">{{ selected.name }} · {{ selected.code }}</div>
      <template v-if="mode === 'forecast'">
        <div class="big">
          <span class="v num">{{ fmtT(selectedForecast?.hi) }}</span><span class="u">℃ 最高</span>
          <span class="w"><WeatherIcon :type="selectedForecast?.wx || selected.wx" :size="34" /></span>
        </div>
        <div class="grid">
          <div>最低气温<b>{{ fmtT(selectedForecast?.lo) }} ℃</b></div>
          <div>降水概率<b>{{ selectedForecast?.pp ?? '--' }} %</b></div>
          <div>天气现象<b>{{ selectedForecast?.wx || '--' }}</b></div>
          <div>预报日期<b>{{ forecastDay || '--' }}</b></div>
        </div>
      </template>
      <template v-else>
        <div class="big">
          <span class="v num">{{ minus(selected.t) }}</span><span class="u">℃</span>
          <span class="w"><WeatherIcon :type="selected.wx" :size="34" /></span>
        </div>
        <div class="grid">
          <div>体感温度<b>{{ minus(selected.at) }} ℃</b></div>
          <div>相对湿度<b>{{ selected.h }} %</b></div>
          <div>风向风速<b>{{ windText }}</b></div>
          <div>海平面气压<b>{{ selected.p.toFixed(1) }} hPa</b></div>
        </div>
      </template>
    </div>

    <!-- 预报模式：网格数据源三级选择，选完把时效推给底部时间轴 -->
    <div v-if="mode === 'forecast' && gridOpen" class="grid-fc" @click.stop>
      <div class="cap">
        GRID FORECAST
        <button class="gx" title="收起" @click="gridOpen = false">×</button>
      </div>
      <div class="row">
        <span class="k">数据源</span>
        <el-select
          :model-value="gridSourceCode"
          size="small"
          placeholder="选择数据源"
          popper-class="grid-select-popper"
          @update:model-value="gridSourceCode = $event; onSourceChange($event)"
        >
          <el-option v-for="s in gridSources" :key="s.sourceCode" :label="s.sourceName" :value="s.sourceCode" />
        </el-select>
      </div>
      <div class="row">
        <span class="k">起报时间</span>
        <el-select
          :model-value="gridFileId"
          size="small"
          placeholder="选择起报"
          :disabled="!gridFiles.length"
          popper-class="grid-select-popper"
          @update:model-value="gridFileId = $event; onFileChange($event)"
        >
          <el-option v-for="f in gridFiles" :key="f.id" :label="initLabel(f.initTime)" :value="f.id" />
        </el-select>
      </div>
      <div class="row">
        <span class="k">要素</span>
        <el-select v-model="gridParam" size="small" popper-class="grid-select-popper" @change="emitGrid">
          <el-option v-for="p in paramOptions" :key="p.value" :label="p.label" :value="p.value" />
        </el-select>
      </div>
    </div>

    <div class="map-legend">
      <div class="h">
        {{ mode === 'forecast'
            ? `区县最高温预报 · ${forecastReady ? Object.keys(currentDayForecast).length + ' 站' : '数据未就绪'}`
            : `区县气温色阶 · ${stations.length} 站` }}
      </div>
      <div class="grad"></div>
      <div class="sc">
        <span>{{ minus(tempRange.min) }} ℃</span>
        <span>{{ minus((tempRange.min + tempRange.max) / 2) }} ℃</span>
        <span>{{ minus(tempRange.max) }} ℃</span>
      </div>
      <div class="row">
        <span class="sw" style="background:#38bdf8;color:#38bdf8"></span>偏冷 {{ legend.cold }}
        <span class="sw" style="background:#22d3ee;color:#22d3ee;margin-left:10px"></span>接近 0℃ {{ legend.near }}
        <span class="sw" style="background:#fbbf24;color:#fbbf24;margin-left:10px"></span>偏暖 {{ legend.warm }}
      </div>
    </div>

    <DistrictForecastDialog v-model="forecastOpen" :district="forecastTarget" />
  </div>
</template>
