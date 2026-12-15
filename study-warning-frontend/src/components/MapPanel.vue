<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import maplibregl from 'maplibre-gl'
import { Grid, FullScreen, Picture, Histogram, RefreshLeft, Location, Expand, Fold } from '@element-plus/icons-vue'
import WeatherIcon from './WeatherIcon.vue'
import DistrictForecastDialog from './DistrictForecastDialog.vue'
import GridLegend from './GridLegend.vue'
import GridOverlay from '../layers/GridOverlay'
import { tempColor, minus } from '../utils/format'
import { GRID_FIELDS } from '../utils/gridScale'
import { degToDir } from '../api/weather'
import { loadGrid } from '../api/grid'

const props = defineProps({
  stations: { type: Array, required: true },
  meta: { type: Object, required: true },
  /** 在地图上隐藏的站点 code（由「区县实况」列表的眼睛按钮控制） */
  hiddenCodes: { type: Array, default: () => [] },
  /** 外部模式控制：observed（实况）| forecast（预报），由底部时间轴切换按钮传入 */
  extMode: { type: String, default: '' }
})

/**
 * 地图展示模式上报：色斑开启 = 看的是格点预报场，底部时间轴相应切成预报档位。
 * 取值 'forecast' | 'observed'。
 */
const emit = defineEmits(['mode-change', 'max-change'])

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
 * 现在拆成 底图样式 / 叠加图层 / 格点要素 / 复位视野 四个独立按钮，各开各的弹层。
 */
const basemapOpen = ref(false)
const layerOpen = ref(false)
const fieldOpen = ref(false)

// 同时只允许一个弹层展开
watch(basemapOpen, (v) => {
  if (v) {
    layerOpen.value = false
    fieldOpen.value = false
  }
})
watch(layerOpen, (v) => {
  if (v) {
    basemapOpen.value = false
    fieldOpen.value = false
  }
})
watch(fieldOpen, (v) => {
  if (v) {
    basemapOpen.value = false
    layerOpen.value = false
  }
})

/** 叠加图层开关（el-checkbox-group 绑定数组）；点位开关已独立成按钮，不在这里 */
const layerChecks = ref(['grid', 'fill', 'border'])

const layerOptions = [
  { key: 'grid', label: '格点色斑' },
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
 * 默认缩放微调（相对「市域刚好铺满可视区」的等级）：
 *   负值 = 视野更宽，市域四周留出边距、能看到一点周边；正值 = 更聚焦市域。
 * 取 -0.55：铺满时区县会贴边，退半级后四周有呼吸空间。
 */
const ZOOM_BIAS = -0.1

const mapEl = ref(null)
const map = shallowRef(null)
const markerEls = new Map()
const tip = ref({ show: false, x: 0, y: 0, name: '', code: '', temp: null, hasData: false })

const selected = ref(props.stations.find((s) => s.code === '130125') || props.stations[0])

/** 双击区县弹出的 7 天预报 */
const forecastOpen = ref(false)
const forecastTarget = ref(null)

/** 地图最大化：铺满大屏主区域（保留头部与底栏），再点恢复 */
const expanded = ref(false)

function toggleExpand() {
  // 放大态下点「全屏」视为退出放大，避免出现「点了没反应」
  if (maxed.value) {
    toggleMax()
    return
  }
  expanded.value = !expanded.value
  // 容器尺寸变化后必须让 MapLibre 重新测量画布；再按新尺寸把市域重新铺满
  afterContainerResize()
}

/**
 * 容器尺寸变化后的统一收尾：重测画布 → 重新取景 → 作废格点遮罩并重绘。
 * 只 resize 不重绘制的话，格点色斑会保留「无遮罩矩形」的旧图。
 */
function afterContainerResize() {
  nextTick(() => {
    requestAnimationFrame(() => {
      const m = map.value
      if (!m) return
      m.resize()
      fitToCity(m)
      gridOverlay?.invalidateClip()
      // 新视口会补拉一批瓦片，装载完成后 idle 会再补一次遮罩
      setTimeout(() => {
        gridOverlay?.invalidateClip()
        m.triggerRepaint()
      }, 600)
    })
  })
}

/**
 * 放大地图：只把地图撑满中间这一列（占掉下方时间轴那 94px），
 * 头部、左侧面板、右侧面板全部原样不动 —— 布局由 App 调整，这里只上报状态。
 */
const maxed = ref(false)

function toggleMax() {
  // 全屏背景态与「铺满主区域」互斥，避免两套定位打架
  if (!maxed.value && expanded.value) expanded.value = false
  maxed.value = !maxed.value
  emit('max-change', maxed.value)
  afterContainerResize()
}

function onKeydown(e) {
  if (e.key === 'Escape' && maxed.value) toggleMax()
}

const legend = computed(() => {
  const cold = props.stations.filter((s) => s.t < -0.5).length
  const near = props.stations.filter((s) => s.t >= -0.5 && s.t < 0.5).length
  const warm = props.stations.filter((s) => s.t >= 0.5).length
  return { cold, near, warm }
})

const windText = computed(() => {
  const s = selected.value
  return `${degToDir(s.wd)} ${s.w.toFixed(1)} km/h`
})

/** 气温自适应区间（固定 −2~+2 在温差小的时段用不出层次） */
const tempRange = computed(() => {
  const values = props.stations.map((s) => s.t)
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
  props.stations.forEach((s) => expr.push(s.code, adaptiveColor(s.t)))
  expr.push('#5b7a92')
  return expr
})

const FILL_OPACITY = [
  'case',
  ['boolean', ['feature-state', 'selected'], false], 0.94,
  ['boolean', ['feature-state', 'hover'], false], 0.82,
  0.62
]

/**
 * 格点色斑开启时，区县填色要退成「薄薄一层」：
 * 色斑负责表达连续分布，区县填色只保留选中/hover 的强调，否则两套色阶互相污染。
 */
const FILL_OPACITY_DIM = [
  'case',
  ['boolean', ['feature-state', 'selected'], false], 0.42,
  ['boolean', ['feature-state', 'hover'], false], 0.34,
   0.1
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

/* ───────────────── 格点场（网格数据） ─────────────────
   点位是「21 个区县各一个值」，格点是「每 5km 一个值」：
   后者用来画连续色斑，两者叠在同一张图上，所以格点开启时要把区县填色压薄。 */
const gridField = ref('temperature_2m')
const gridData = ref(null)
const gridLoading = ref(false)
const gridError = ref('')
let gridOverlay = null

const gridOn = computed(() => layerChecks.value.includes('grid'))

// 色斑开关即模式开关：开 → 预报档位，关 → 实况档位
watch(gridOn, (on) => emit('mode-change', on ? 'forecast' : 'observed'), { immediate: true })

// 外部模式变更（底部时间轴切换按钮） → 同步色斑开关状态
watch(() => props.extMode, (m) => {
  if (!m) return
  const wantGrid = m === 'forecast'
  if (gridOn.value !== wantGrid) gridVisible.value = wantGrid
})

/** 格点色斑总开关（「格点要素」弹层里的快捷勾选，与叠加图层的 grid 项同步） */
const gridVisible = computed({
  get: () => layerChecks.value.includes('grid'),
  set: (v) => {
    const picked = new Set(layerChecks.value)
    if (v) picked.add('grid')
    else picked.delete('grid')
    // 按 layerOptions 的顺序回写，避免数组顺序抖动
    layerChecks.value = layerOptions.map((o) => o.key).filter((k) => picked.has(k))
  }
})
const gridFieldLabel = computed(
  () => GRID_FIELDS.find((f) => f.code === gridField.value)?.label || gridField.value
)

/** 区县填色透明度：格点在场时退成薄层，只保留选中/hover 强调 */
function syncDistrictFillOpacity() {
  const m = map.value
  if (!m || !m.getLayer('districts-fill')) return
  const dim = gridOn.value && !!gridData.value
  try {
    m.setPaintProperty('districts-fill', 'fill-opacity', dim ? FILL_OPACITY_DIM : FILL_OPACITY)
  } catch (e) {
    /* 图层未就绪 */
  }
}

/** 拉一场格点数据；失败只置错误标记，不影响点位展示 */
let gridReqSeq = 0
async function loadGridField() {
  // 快速切换要素时会有并发请求，只认最后一次
  const seq = ++gridReqSeq
  gridLoading.value = true
  gridError.value = ''
  const data = await loadGrid(gridField.value)
  if (seq !== gridReqSeq || !alive) return
  gridLoading.value = false
  gridData.value = data
  if (!data) {
    gridError.value = '格点接口暂不可用'
    syncDistrictFillOpacity()
    return
  }
  gridOverlay?.setData(data)
  gridOverlay?.setVisible(gridOn.value)
  syncDistrictFillOpacity()
}

watch(gridField, loadGridField)

/**
 * 把市域装进可视区：用 map.project 量像素后迭代收敛，再套 ZOOM_BIAS。
 * （不用投影公式：MapLibre 的 fitBounds padding 在此版本会多算一倍，公式口径也容易偏）
 */
function fitToCity(m, padding = { top: 72, bottom: 68, left: 66, right: 66 }, maxZoom = 10) {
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

  // 套用默认缩放微调（负值 = 视野更宽），并夹在合理区间
  const fitted = m.getZoom()
  m.jumpTo({ zoom: Math.min(maxZoom, Math.max(5, fitted + ZOOM_BIAS)) })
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
  gridOverlay?.setVisible(on('grid'))
  syncDistrictFillOpacity()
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

/** 时间轴/下拉切换档位后，点位数值、区县填色、选中卡都要跟着换 */
watch(
  () => props.stations,
  (list) => {
    if (!list?.length || !map.value) return
    list.forEach((s) => {
      const el = markerEls.get(s.code)
      if (!el) return
      el.style.setProperty('--c', tempColor(s.t))
      const tag = el.querySelector('.tag')
      if (tag) tag.innerHTML = `${s.t > 0 ? '+' : ''}${s.t.toFixed(1)}°<i>${s.name}</i>`
    })
    try {
      if (map.value.getLayer('districts-fill')) {
        map.value.setPaintProperty('districts-fill', 'fill-color', districtMatchColor.value)
      }
    } catch (e) {
      /* 图层未就绪 */
    }
    const cur = list.find((x) => x.code === selected.value.code)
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

    const station = props.stations.find((s) => s.code === code)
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
  props.stations.forEach((s) => {
    const el = document.createElement('div')
    el.className = `mk${s.minor ? ' minor' : ''}${s.code === selected.value.code ? ' active' : ''}`
    el.style.setProperty('--c', tempColor(s.t))
    el.innerHTML = `<span class="ring"></span><span class="core"></span>
      <span class="tag">${s.t > 0 ? '+' : ''}${s.t.toFixed(1)}°<i>${s.name}</i></span>`
    el.addEventListener('click', () => focusStation(s))
    new maplibregl.Marker({ element: el, anchor: 'center' }).setLngLat([s.lon, s.lat]).addTo(m)
    markerEls.set(s.code, el)
  })
}

function focusStation(station) {
  selected.value = station
  markerEls.forEach((el, code) => el.classList.toggle('active', code === station.code))
  applySelectedState(station.code)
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

  // 格点色斑：叠在区县填色之上、区县边界之下
  gridOverlay = new GridOverlay(m, {
    beforeId: 'districts-line',
    districtSource: 'districts',
    districtSourceLayer: DISTRICT_SOURCE,
    opacity: 0.75
  })
  if (gridData.value) {
    gridOverlay.setData(gridData.value)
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
    center: [114.514, 38.042],
    zoom: 9.2,
    attributionControl: false
  })

  map.value.on('load', buildOverlay)
  map.value.on('style.load', buildOverlay)
  setTimeout(buildOverlay, 1200)

  // 区县瓦片是异步加载的：首帧可能还没拿到几何，等地图 idle 再补一次市域裁剪
  map.value.on('idle', () => gridOverlay?.refreshClip())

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

  // 沉浸模式下按 Esc 退出
  window.addEventListener('keydown', onKeydown)

  loadGridField()
})

onBeforeUnmount(() => {
  alive = false
  window.removeEventListener('keydown', onKeydown)
  cancelAnimationFrame(resizeRaf)
  resizeObserver?.disconnect()
  gridOverlay?.remove()
  gridOverlay = null
  map.value?.remove()
  map.value = null
})
</script>

<template>
  <div class="mapwrap" :class="{ 'is-full': expanded, 'is-max': maxed }">
    <div id="map" ref="mapEl"></div>
    <div class="map-grid"></div>
    <div class="map-veil"></div>

    <div class="map-title">
      <span class="t">区县气温分布 · 石家庄市</span>
      <span class="c">MARTIN TILES</span>
      <span v-if="gridOn" class="c grid-tag" :class="{ 'is-off': !gridData }">
        格点 · {{ gridFieldLabel }}{{ gridLoading ? ' 加载中' : gridData ? '' : ' 无数据' }}
      </span>
    </div>

    <div class="map-tools" @click.stop>
      <el-button
        class="map-tool"
        :class="{ 'is-on': expanded }"
        circle
        :title="expanded ? '退出全屏' : '全屏查看'"
        @click="toggleExpand"
      >
        <el-icon><FullScreen /></el-icon>
      </el-button>
    </div>

    <!-- 右侧竖排操作栏：底图 / 图层 / 格点 / 复位，各自独立 -->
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
            class="map-tool"
            :class="{ 'is-on': basemapOpen }"
            circle
            :title="`底图样式：${BASEMAPS[basemapKey].label}`"
          >
            <el-icon><Picture /></el-icon>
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
          <el-button class="map-tool" :class="{ 'is-on': layerOpen }" circle title="叠加图层">
            <el-icon><Grid /></el-icon>
          </el-button>
        </template>

        <div class="lp-h">叠加图层</div>
        <el-checkbox-group v-model="layerChecks" class="lp-checks">
          <el-checkbox v-for="opt in layerOptions" :key="opt.key" :value="opt.key">{{ opt.label }}</el-checkbox>
        </el-checkbox-group>
      </el-popover>

      <el-popover
        v-model:visible="fieldOpen"
        placement="left"
        :width="186"
        trigger="click"
        popper-class="map-layer-pop"
      >
        <template #reference>
          <el-button
            class="map-tool"
            :class="{ 'is-on': fieldOpen, 'is-dim': !gridOn }"
            circle
            :title="`格点要素：${gridOn ? gridFieldLabel : '色斑已关闭'}`"
          >
            <el-icon><Histogram /></el-icon>
          </el-button>
        </template>

        <div class="lp-h">格点色斑</div>
        <el-checkbox v-model="gridVisible" class="lp-solo">显示色斑</el-checkbox>
        <div v-if="gridOn" class="lp-tip">色斑开启时底部时间轴可切换为预报档位</div>
        <div class="lp-h lp-h-gap">格点要素</div>
        <el-radio-group v-model="gridField" class="lp-radios" :disabled="!gridOn">
          <el-radio v-for="f in GRID_FIELDS" :key="f.code" :value="f.code">{{ f.label }}</el-radio>
        </el-radio-group>
        <div v-if="!gridOn" class="lp-tip">先勾选「显示色斑」再选要素</div>
      </el-popover>

      <el-button
        class="map-tool"
        :class="{ 'is-on': stationsOn, 'is-dim': !stationsOn }"
        circle
        :title="stationsTitle"
        @click="stationsOn = !stationsOn"
      >
        <el-icon><Location /></el-icon>
      </el-button>

      <span class="rail-sep"></span>

      <el-button
        class="map-tool"
        :class="{ 'is-on': maxed }"
        circle
        :title="maxed ? '还原地图（Esc）' : '放大地图：铺满中间一列（左右面板不动）'"
        @click="toggleMax"
      >
        <el-icon>
          <Fold v-if="maxed" />
          <Expand v-else />
        </el-icon>
      </el-button>

      <el-button class="map-tool" circle title="复位视野（市域铺满）" @click="resetView">
        <el-icon><RefreshLeft /></el-icon>
      </el-button>
    </div>

    <div
      v-if="tip.show"
      class="map-tip"
      :style="{ left: tip.x + 14 + 'px', top: tip.y + 10 + 'px' }"
    >
      <b>{{ tip.name }}</b>
      <span>{{ tip.code }}</span>
      <div v-if="tip.hasData">气温 {{ tip.temp > 0 ? '+' : '' }}{{ tip.temp?.toFixed(1) }} ℃</div>
      <div v-else class="na">无监测点</div>
    </div>

    <div class="map-card">
      <div class="cap">SELECTED STATION</div>
      <div class="nm">{{ selected.name }} · {{ selected.code }}</div>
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
    </div>

    <div class="map-legend">
      <GridLegend v-if="gridOn && gridData" :field="gridField" :data="gridData" />
      <template v-else>
        <div class="h">区县气温色阶 · {{ stations.length }} 站</div>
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
      </template>
      <div v-if="gridError && gridOn" class="row err">{{ gridError }}</div>
    </div>

    <div class="map-clock">
      数据更新时间 <b>{{ meta.updatedAt }}</b>
    </div>
    <div class="map-scale"></div>

    <DistrictForecastDialog v-model="forecastOpen" :district="forecastTarget" />
  </div>
</template>
