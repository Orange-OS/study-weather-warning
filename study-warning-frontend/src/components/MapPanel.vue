<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import maplibregl from 'maplibre-gl'
import {
  Grid,
  FullScreen,
  Picture,
  RefreshLeft,
  Location,
  DataLine,
  Calendar,
  Brush,
  Odometer,
  Histogram,
  PieChart,
  Camera,
  Guide
} from '@element-plus/icons-vue'
import WeatherIcon from './WeatherIcon.vue'
import DistrictForecastDialog from './DistrictForecastDialog.vue'
import GridSelectFields from './GridSelectFields.vue'
import { minus, bjHourLabel } from '../utils/format'
import { colorAt, gradientCss, legendTicks } from '../utils/colorScale'
import { formatElementTick, formatElementValue, readElementValue } from '../config/elements'
import { GRID_PARAM_CODES, gridDomain, gridPalette } from '../config/gridParams'
import { GridOverlay } from '../layers/GridOverlay'
import { degToDir, loadGridField, loadGridFiles, loadGridSources, loadGridSteps } from '../api/weather'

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
  forecastDay: { type: String, default: '' },
  /** 当前地图着色要素（来自要素注册表） */
  activeElement: { type: Object, required: true },
  /** 当前要素生效的色卡 */
  colorScale: { type: Object, required: true },
  /** 当前要素的着色区间 */
  colorDomain: { type: Object, required: true },
  /** 当前模式可选的着色要素 */
  availableElements: { type: Array, default: () => [] },
  /** 当前网格时效（小时），与底部时间轴共用 */
  gridStep: { type: Number, default: null }
})

/** 地图上报自己的全屏状态与着色模式；模式状态由 App 持有，与右侧竖排栏按钮同源 */
const emit = defineEmits([
  'max-change',
  'update:mode',
  'update:activeElement',
  'open-color-scale',
  'grid-change',
  'update:grid-step',
  'select-station'
])

/** 矢量瓦片根地址：由 nginx 反代到 martin，形如 http://host/tiles/ */
const TILE_BASE = new URL('tiles/', `${window.location.origin}${import.meta.env.BASE_URL}`).href
const DISTRICT_SOURCE = 'county_boundary'
const ROAD_DATA_URL = new URL(
  'data/shijiazhuang-roads.geojson',
  `${window.location.origin}${import.meta.env.BASE_URL}`
).href
const ROAD_SOURCE = 'roads_osm'
const router = useRouter()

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
const elementOpen = ref(false)
const roadOpen = ref(false)

function openCesium() {
  window.open(router.resolve({ name: 'weather-3d' }).href, '_blank', 'noopener')
}

// 同时只允许一个弹层展开
watch(basemapOpen, (v) => {
  if (v) {
    layerOpen.value = false
    elementOpen.value = false
    gridOpen.value = false
    roadOpen.value = false
  }
})
watch(layerOpen, (v) => {
  if (v) {
    basemapOpen.value = false
    elementOpen.value = false
    gridOpen.value = false
    roadOpen.value = false
  }
})
watch(elementOpen, (v) => {
  if (v) {
    basemapOpen.value = false
    layerOpen.value = false
    gridOpen.value = false
    roadOpen.value = false
  }
})
watch(roadOpen, (v) => {
  if (!v) return
  basemapOpen.value = false
  layerOpen.value = false
  elementOpen.value = false
  gridOpen.value = false
  roadEnabled.value = true
  ensureRoadsLoaded()
})

/** 叠加图层开关（el-checkbox-group 绑定数组）；点位开关已独立成按钮，不在这里 */
const layerChecks = ref(['named'])

const layerOptions = [
  { key: 'border', label: '区县边界' },
  { key: 'city', label: '市界轮廓' },
  { key: 'named', label: '市界/区县界/名称' }
]

/* ── 公路叠加：数据由 scripts/prepare-roads.mjs 从 OpenStreetMap 生成 ── */
const ROAD_OPTIONS = [
  {
    key: 'expressway',
    label: '高速',
    color: '#ff5c7a',
    priority: 0,
    width: ['interpolate', ['linear'], ['zoom'], 7, 2.2, 10, 3.2],
    casingWidth: ['interpolate', ['linear'], ['zoom'], 7, 3.6, 10, 5.8],
    opacity: 0.97
  },
  {
    key: 'national',
    label: '国道',
    color: '#ffb347',
    priority: 1,
    width: ['interpolate', ['linear'], ['zoom'], 7, 1.8, 10, 2.8],
    casingWidth: ['interpolate', ['linear'], ['zoom'], 7, 3.2, 10, 5.2],
    opacity: 0.96
  },
  {
    key: 'provincial',
    label: '省道',
    color: '#5aa7ff',
    priority: 2,
    width: ['interpolate', ['linear'], ['zoom'], 7, 1.4, 10, 2.3],
    casingWidth: ['interpolate', ['linear'], ['zoom'], 7, 2.8, 10, 4.6],
    opacity: 0.92
  },
  {
    key: 'county',
    label: '县道',
    color: '#a3e635',
    priority: 3,
    width: ['interpolate', ['linear'], ['zoom'], 7, 1, 10, 1.8],
    casingWidth: ['interpolate', ['linear'], ['zoom'], 7, 2.2, 10, 3.6],
    opacity: 0.9
  },
  {
    key: 'township',
    label: '乡道',
    color: '#e879f9',
    priority: 4,
    width: ['interpolate', ['linear'], ['zoom'], 7, 0.8, 10, 1.4],
    casingWidth: ['interpolate', ['linear'], ['zoom'], 7, 1.8, 10, 3],
    opacity: 0.85
  }
]
const ROAD_COLORS = Object.fromEntries(ROAD_OPTIONS.map((option) => [option.key, option.color]))
const ROAD_BY_KEY = new Map(ROAD_OPTIONS.map((option) => [option.key, option]))
const roadChecks = ref(ROAD_OPTIONS.map((option) => option.key))
/** 首次点开「公路」按钮后才把数据挂到地图上 */
const roadEnabled = ref(false)
const roadState = ref('idle')
const roadError = ref('')
const roadCounts = ref(Object.fromEntries(ROAD_OPTIONS.map((option) => [option.key, 0])))
const roadVisible = computed(() => roadEnabled.value && roadChecks.value.length > 0)
const roadShown = computed(() => roadVisible.value && roadState.value === 'ready')

/** 监测点位总开关：从「叠加图层」弹层里移出来，做成竖排栏上的独立按钮 */
const stationsOn = ref(false)

/** 实际可见点位数 = 全部点位 - 「区县实况」列表里被单点隐藏的 */
const visibleStationCount = computed(
  () => props.stations.length - (props.hiddenCodes?.length || 0)
)

const stationsTitle = computed(() =>
  stationsOn.value
    ? `监测站点：已显示 ${visibleStationCount.value} 站（点击隐藏）`
    : `监测站点：已隐藏（点击显示 ${visibleStationCount.value} 站）`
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
const tip = ref({
  show: false,
  x: 0,
  y: 0,
  name: '',
  code: '',
  value: null,
  hasData: false,
  hasStation: false
})
const coordLonEl = ref(null)
const coordLatEl = ref(null)

function formatLon(value) {
  return `${Math.abs(value).toFixed(4)}°${value >= 0 ? 'E' : 'W'}`
}

function formatLat(value) {
  return `${Math.abs(value).toFixed(4)}°${value >= 0 ? 'N' : 'S'}`
}

function updateCursorCoord(e) {
  if (coordLonEl.value) coordLonEl.value.textContent = formatLon(e.lngLat.lng)
  if (coordLatEl.value) coordLatEl.value.textContent = formatLat(e.lngLat.lat)
}

function clearCursorCoord() {
  if (coordLonEl.value) coordLonEl.value.textContent = '--'
  if (coordLatEl.value) coordLatEl.value.textContent = '--'
}

function roundedPath(ctx, x, y, w, h, r) {
  const rr = Math.min(r, w / 2, h / 2)
  ctx.beginPath()
  ctx.moveTo(x + rr, y)
  ctx.lineTo(x + w - rr, y)
  ctx.quadraticCurveTo(x + w, y, x + w, y + rr)
  ctx.lineTo(x + w, y + h - rr)
  ctx.quadraticCurveTo(x + w, y + h, x + w - rr, y + h)
  ctx.lineTo(x + rr, y + h)
  ctx.quadraticCurveTo(x, y + h, x, y + h - rr)
  ctx.lineTo(x, y + rr)
  ctx.quadraticCurveTo(x, y, x + rr, y)
  ctx.closePath()
}

function drawCaptureMarkers(ctx, m, out, containerRect) {
  const ratio = out.width / Math.max(1, containerRect.width)
  const font = (size, weight = 600) =>
    `${weight} ${size * ratio}px MiSans, "PingFang SC", "Microsoft YaHei", sans-serif`
  m.getContainer()
    .querySelectorAll('.maplibregl-marker')
    .forEach((el) => {
      const style = getComputedStyle(el)
      if (style.display === 'none' || style.visibility === 'hidden') return
      const rect = el.getBoundingClientRect()
      const cx = (rect.left + rect.width / 2 - containerRect.left) * ratio
      const cy = (rect.top + rect.height / 2 - containerRect.top) * ratio
      if (cx < -80 || cy < -80 || cx > out.width + 80 || cy > out.height + 80) return

      if (el.classList.contains('district-name-label')) {
        ctx.save()
        ctx.font = font(12)
        ctx.textAlign = 'center'
        ctx.textBaseline = 'middle'
        ctx.shadowColor = 'rgba(0,0,0,.9)'
        ctx.shadowBlur = 3 * ratio
        ctx.fillStyle = '#eafcff'
        ctx.fillText(el.textContent.trim(), cx, cy)
        ctx.restore()
        return
      }

      if (el.classList.contains('road-ref-label')) {
        const text = el.textContent.trim()
        const color = style.getPropertyValue('--c').trim() || '#8ef0dd'
        ctx.save()
        ctx.font = font(10)
        ctx.textAlign = 'center'
        ctx.textBaseline = 'middle'
        const w = ctx.measureText(text).width + 10 * ratio
        const h = 15 * ratio
        roundedPath(ctx, cx - w / 2, cy - h / 2, w, h, 3 * ratio)
        ctx.fillStyle = 'rgba(4,13,22,.84)'
        ctx.fill()
        ctx.strokeStyle = color
        ctx.lineWidth = Math.max(1, ratio * 0.8)
        ctx.stroke()
        ctx.fillStyle = color
        ctx.fillText(text, cx, cy)
        ctx.restore()
        return
      }

      if (el.classList.contains('grid-point-label')) {
        const text = el.textContent.trim()
        ctx.save()
        ctx.font = font(10)
        ctx.textAlign = 'center'
        ctx.textBaseline = 'middle'
        const w = ctx.measureText(text).width + 6 * ratio
        const h = 14 * ratio
        roundedPath(ctx, cx - w / 2, cy - h / 2, w, h, 3 * ratio)
        ctx.fillStyle = 'rgba(4,13,22,.62)'
        ctx.fill()
        ctx.strokeStyle = 'rgba(94,234,212,.28)'
        ctx.lineWidth = Math.max(1, ratio)
        ctx.stroke()
        ctx.fillStyle = '#f2fbff'
        ctx.fillText(text, cx, cy)
        ctx.restore()
        return
      }

      if (el.classList.contains('mk')) {
        ctx.save()
        ctx.beginPath()
        ctx.arc(cx, cy, 4 * ratio, 0, Math.PI * 2)
        ctx.fillStyle = style.getPropertyValue('--c') || '#5eead4'
        ctx.fill()
        ctx.strokeStyle = 'rgba(255,255,255,.85)'
        ctx.lineWidth = ratio
        ctx.stroke()
        const tag = el.querySelector('.tag')
        const text = tag?.textContent?.trim()
        if (text) {
          const tagRect = tag.getBoundingClientRect()
          const tx = (tagRect.left + tagRect.width / 2 - containerRect.left) * ratio
          const ty = (tagRect.top + tagRect.height / 2 - containerRect.top) * ratio
          ctx.font = font(11)
          ctx.textAlign = 'center'
          ctx.textBaseline = 'middle'
          const tw = ctx.measureText(text).width + 8 * ratio
          const th = 16 * ratio
          roundedPath(ctx, tx - tw / 2, ty - th / 2, tw, th, 4 * ratio)
          ctx.fillStyle = 'rgba(6,17,27,.82)'
          ctx.fill()
          ctx.fillStyle = '#e6f8ff'
          ctx.fillText(text, tx, ty)
        }
        ctx.restore()
      }
    })
}

function drawCaptureHeader(ctx, out, px) {
  const header = document.querySelector('header')
  const headerHeight = header?.offsetHeight || 78
  const bandH = Math.round(headerHeight * px)
  const bg = ctx.createLinearGradient(0, 0, 0, bandH)
  bg.addColorStop(0, 'rgba(4,12,20,.95)')
  bg.addColorStop(0.72, 'rgba(5,16,25,.78)')
  bg.addColorStop(1, 'rgba(5,16,25,.12)')
  ctx.fillStyle = bg
  ctx.fillRect(0, 0, out.width, bandH)

  const line = ctx.createLinearGradient(0, 0, out.width, 0)
  line.addColorStop(0, 'rgba(94,234,212,0)')
  line.addColorStop(0.22, 'rgba(94,234,212,.55)')
  line.addColorStop(0.5, 'rgba(94,234,212,.3)')
  line.addColorStop(0.78, 'rgba(94,234,212,.55)')
  line.addColorStop(1, 'rgba(94,234,212,0)')
  ctx.fillStyle = line
  ctx.fillRect(0, bandH - Math.max(1, px * 0.8), out.width, Math.max(1, px * 0.8))

  const title = '石家庄市气象监测与预警大屏'
  const titleFont = `700 ${26 * px}px MiSans, "PingFang SC", "Microsoft YaHei", sans-serif`
  ctx.textBaseline = 'middle'
  ctx.textAlign = 'left'
  ctx.font = titleFont
  const titleW = ctx.measureText(title).width
  const startX = (out.width - titleW) / 2
  const titleY = bandH * 0.43

  const gradient = ctx.createLinearGradient(0, titleY - 14 * px, 0, titleY + 14 * px)
  gradient.addColorStop(0, '#ffffff')
  gradient.addColorStop(0.55, '#a9e6ff')
  gradient.addColorStop(1, '#5eead4')
  ctx.fillStyle = gradient
  ctx.font = titleFont
  ctx.shadowColor = 'rgba(45,212,191,.35)'
  ctx.shadowBlur = 18 * px
  ctx.fillText(title, startX, titleY)
  ctx.shadowBlur = 0

  ctx.strokeStyle = 'rgba(94,234,212,.65)'
  ctx.lineWidth = Math.max(1, px)
  const leftLineEnd = startX - 18 * px
  const rightLineStart = startX + titleW + 18 * px
  ctx.beginPath()
  ctx.moveTo(leftLineEnd - 40 * px, titleY)
  ctx.lineTo(leftLineEnd, titleY)
  ctx.moveTo(rightLineStart, titleY)
  ctx.lineTo(rightLineStart + 40 * px, titleY)
  ctx.stroke()
  ctx.fillStyle = '#a9f3ff'
  ;[leftLineEnd, rightLineStart].forEach((x) => {
    ctx.beginPath()
    ctx.moveTo(x, titleY - 3 * px)
    ctx.lineTo(x + 3 * px, titleY)
    ctx.lineTo(x, titleY + 3 * px)
    ctx.lineTo(x - 3 * px, titleY)
    ctx.closePath()
    ctx.fill()
  })

  const subtitle = 'SHIJIAZHUANG METEOROLOGICAL MONITORING DASHBOARD'
  ctx.font = `600 ${9 * px}px MiSans, "PingFang SC", "Microsoft YaHei", sans-serif`
  ctx.textAlign = 'center'
  ctx.fillStyle = '#6f9db2'
  if ('letterSpacing' in ctx) ctx.letterSpacing = `${3 * px}px`
  ctx.fillText(subtitle, out.width / 2, bandH * 0.75)
  if ('letterSpacing' in ctx) ctx.letterSpacing = '0px'
  ctx.textAlign = 'left'
}

function drawCaptureLegend(ctx, out, px) {
  const forecastLegend =
    props.mode === 'forecast' && gridDataActive.value && gridField.value && gridLegend.value
  let title
  let scale
  let ticks
  let format
  let footer = ''
  let footerDot = ''
  if (forecastLegend) {
    const palette = gridPalette(gridField.value.param)
    if (!palette) return
    title = gridLegendTitle.value
    scale = palette.scale
    ticks = gridLegend.value.ticks
    format = gridTick
    footer = `起报 ${bjHourLabel(gridField.value.initTime)} · 有效 ${bjHourLabel(gridField.value.validTime)} · ${gridField.value.validCount} 点`
  } else {
    title = `${props.activeElement.label}色阶 · ${legendModel.value.valid} 站 · ${props.activeElement.unit}`
    scale = props.colorScale
    ticks = legendModel.value.ticks
    format = (value) => formatElementTick(value, props.activeElement)
    if (legendModel.value.missing) {
      footer = `无数据 ${legendModel.value.missing} 站`
      footerDot = props.colorScale.noDataColor || '#5b7a92'
    }
  }

  const width = 226 * px
  const height = (footer ? 82 : 62) * px
  const x = 24 * px
  const y = out.height - height - 22 * px
  const padX = 12 * px
  ctx.save()
  roundedPath(ctx, x, y, width, height, 8 * px)
  ctx.fillStyle = 'rgba(7,20,32,.92)'
  ctx.fill()
  ctx.strokeStyle = 'rgba(94,234,212,.28)'
  ctx.lineWidth = Math.max(1, px)
  ctx.stroke()

  ctx.textAlign = 'left'
  ctx.textBaseline = 'middle'
  ctx.font = `600 ${11 * px}px MiSans, "PingFang SC", "Microsoft YaHei", sans-serif`
  ctx.fillStyle = '#86a3b5'
  if ('letterSpacing' in ctx) ctx.letterSpacing = `${0.6 * px}px`
  ctx.fillText(title, x + padX, y + 18 * px, width - padX * 2)
  if ('letterSpacing' in ctx) ctx.letterSpacing = '0px'

  const barX = x + padX
  const barY = y + 29 * px
  const barW = width - padX * 2
  const barH = 9 * px
  const stops = scale.stops || []
  if (stops.length) {
    ctx.save()
    roundedPath(ctx, barX, barY, barW, barH, barH / 2)
    ctx.clip()
    const min = Number(stops[0].value)
    const max = Number(stops[stops.length - 1].value)
    const span = max - min || 1
    if (scale.interpolation === 'step') {
      stops.forEach((stop, index) => {
        const start = Math.max(0, Math.min(1, (Number(stop.value) - min) / span))
        const end =
          index < stops.length - 1
            ? Math.max(start, Math.min(1, (Number(stops[index + 1].value) - min) / span))
            : 1
        ctx.fillStyle = stop.color
        ctx.fillRect(barX + start * barW, barY, Math.max(0, end - start) * barW, barH)
      })
    } else {
      const grad = ctx.createLinearGradient(barX, 0, barX + barW, 0)
      stops.forEach((stop) => {
        grad.addColorStop(Math.max(0, Math.min(1, (Number(stop.value) - min) / span)), stop.color)
      })
      ctx.fillStyle = grad
      ctx.fillRect(barX, barY, barW, barH)
    }
    ctx.restore()
  }

  ctx.font = `500 ${9.5 * px}px MiSans, "PingFang SC", "Microsoft YaHei", sans-serif`
  ctx.fillStyle = '#5f8198'
  ticks.forEach((tick) => {
    const tx = barX + (Math.max(0, Math.min(100, tick.percent)) / 100) * barW
    if (tick.percent <= 2) ctx.textAlign = 'left'
    else if (tick.percent >= 98) ctx.textAlign = 'right'
    else ctx.textAlign = 'center'
    ctx.fillText(format(tick.value), tx, y + 50 * px)
  })

  if (footer) {
    let textX = x + padX
    if (footerDot) {
      ctx.beginPath()
      ctx.arc(textX + 4.5 * px, y + 70 * px, 4.5 * px, 0, Math.PI * 2)
      ctx.fillStyle = footerDot
      ctx.fill()
      textX += 16 * px
    }
    ctx.textAlign = 'left'
    ctx.font = `500 ${10.5 * px}px MiSans, "PingFang SC", "Microsoft YaHei", sans-serif`
    ctx.fillStyle = '#86a3b5'
    ctx.fillText(footer, textX, y + 70 * px, width - (textX - x) - padX)
  }
  ctx.restore()
}

async function captureMapScreenshot() {
  const m = map.value
  if (!m) return
  try {
    if (document.fonts?.ready) await document.fonts.ready
    await new Promise((resolve) => {
      let settled = false
      const finish = () => {
        if (settled) return
        settled = true
        m.off('idle', finish)
        resolve()
      }
      m.once('idle', finish)
      m.triggerRepaint()
      setTimeout(finish, 800)
    })
    await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)))
    const mapCanvas = m.getCanvas()
    const out = document.createElement('canvas')
    out.width = mapCanvas.width
    out.height = mapCanvas.height
    const ctx = out.getContext('2d')
    ctx.drawImage(mapCanvas, 0, 0, out.width, out.height)
    const containerRect = m.getContainer().getBoundingClientRect()
    drawCaptureMarkers(ctx, m, out, containerRect)
    const px = out.width / Math.max(1, m.getContainer().clientWidth)
    drawCaptureHeader(ctx, out, px)
    drawCaptureLegend(ctx, out, px)
    const blob = await new Promise((resolve) => out.toBlob(resolve, 'image/png'))
    if (!blob) throw new Error('截图生成失败')
    const d = new Date()
    const pad2 = (n) => String(n).padStart(2, '0')
    const stamp = `${d.getFullYear()}${pad2(d.getMonth() + 1)}${pad2(d.getDate())}-${pad2(d.getHours())}${pad2(d.getMinutes())}${pad2(d.getSeconds())}`
    const link = document.createElement('a')
    const url = URL.createObjectURL(blob)
    link.href = url
    link.download = `石家庄气象监测预警_${stamp}.png`
    document.body.appendChild(link)
    link.click()
    link.remove()
    setTimeout(() => URL.revokeObjectURL(url), 2000)
  } catch (err) {
    console.error('[screenshot] 截图失败：', err?.message || err)
  }
}

const selected = ref(props.stations.find((s) => s.code === '130125') || props.stations[0])

/** 双击区县弹出的 7 天预报 */
const forecastOpen = ref(false)
const forecastTarget = ref(null)

/**
 * 地图全屏（默认态）：地图铺满整个大屏并沉到最底层，
 * 头部、左列、右列、时间轴的位置尺寸全部不变，照旧浮在地图之上。
 * 只影响地图的定位，不改动任何面板布局；由 DashboardView.vue 的 .screen.map-full 承接。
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

const windText = computed(() => {
  const s = selected.value
  return `${degToDir(s.wd)} ${s.w.toFixed(1)} km/h`
})

/** 当前预报日下、全部区县的预报值：{ code: { hi, lo, pp, wx } } */
const currentDayForecast = computed(() => props.districtDaily?.[props.forecastDay] || {})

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

/** 当前着色要素在某站点上的值：实况取实况字段，预报取当日预报字段 */
function valueOfStation(s) {
  return readElementValue(s, props.activeElement, props.mode, currentDayForecast.value)
}

function stationColor(s) {
  return colorAt(valueOfStation(s), props.colorScale, props.colorDomain)
}

/** 图例模型：渐变、刻度、缺失数量全部与地图填色同源 */
const legendModel = computed(() => {
  const list = modeStations.value
  const missing = list.filter((s) => !Number.isFinite(valueOfStation(s))).length
  const scale = props.colorScale
  return {
    gradient: gradientCss(scale),
    ticks: legendTicks(scale, props.colorDomain, scale.mode === 'adaptive' ? 5 : 7),
    missing,
    valid: list.length - missing
  }
})

/** 网格数据源面板是否展开：点「预报」才弹出，再点一次收起，切回实况自动收起 */
const gridOpen = ref(false)

/** 切换地图着色口径（与底部时间轴的实况/预报切换同源），同时控制网格面板的显隐 */
function switchMode(next) {
  if (next === 'forecast') {
    const entering = props.mode !== 'forecast'
    if (entering) {
      emit('update:mode', 'forecast')
      basemapOpen.value = false
      layerOpen.value = false
      elementOpen.value = false
      roadOpen.value = false
      if (gridDataActive.value) {
        gridLabelsOn.value = false
        gridShadeOn.value = false
        hideGridLayer()
      }
    }
    // 首次进入预报就展开面板；已在预报模式时再点一次是开/关切换
    gridOpen.value = entering ? true : !gridOpen.value
    return
  }
  gridOpen.value = false
  roadOpen.value = false
  if (props.mode !== 'observed') {
    emit('update:mode', 'observed')
    if (gridDataActive.value) {
      gridLabelsOn.value = false
      gridShadeOn.value = false
      hideGridLayer()
    }
  }
}

/* ── 预报模式的网格数据源选择：数据源 → 起报时间 → 要素 → 时效 ───────── */

const gridSources = ref([])
const gridFiles = ref([])
const gridSteps = ref([])
const gridSourceCode = ref('')
const gridFileId = ref(null)
const gridParam = ref('')
const gridLoading = ref(false)
const gridLabelsOn = ref(false)
const gridShadeOn = ref(false)
const gridField = ref(null)
const gridFieldLoading = ref(false)
const gridFieldError = ref('')
let gridOverlay = null
let fieldSeq = 0
let fieldAbort = null
let sourcesPromise = null
const fieldCache = new Map()
const GRID_PARAM_SET = new Set(GRID_PARAM_CODES)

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

const gridDataActive = computed(() => gridLabelsOn.value || gridShadeOn.value)

const OBSERVED_GRID_STEP = 0.25
const OBSERVED_GRID_PAD = 0.5

const observedFieldKey = computed(() => {
  if (!gridDataActive.value || props.mode !== 'observed') return ''
  const values = props.stations
    .map((s) => {
      const value = readElementValue(s, props.activeElement, 'observed')
      return `${s.code}:${Number.isFinite(value) ? value : ''}`
    })
    .join('|')
  const scaleKey = `${props.colorScale.mode}:${JSON.stringify(props.colorScale.stops)}:${props.colorDomain.min}:${props.colorDomain.max}`
  return `obs|${props.activeElement.key}|${scaleKey}|${values}`
})

const gridFieldKey = computed(() => {
  if (!gridDataActive.value) return ''
  if (props.mode === 'observed') return observedFieldKey.value
  if (!gridDataActive.value || !gridFileId.value || props.gridStep == null) return ''
  if (!GRID_PARAM_SET.has(gridParam.value)) return ''
  return `forecast|${gridFileId.value}|${gridParam.value}|${props.gridStep}`
})

const gridLegend = computed(() => {
  if (props.mode !== 'forecast') return null
  const field = gridField.value
  const palette = field ? gridPalette(field.param) : null
  if (!field || !palette) return null
  const domain = gridDomain(palette, field.values)
  return {
    gradient: gradientCss(palette.scale),
    ticks: legendTicks(palette.scale, domain, 6),
    decimals: palette.decimals
  }
})

const gridLegendTitle = computed(() => {
  const field = gridField.value
  return field ? `${field.label} · ${bjHourLabel(field.validTime)} · ${field.unit}` : '网格数据'
})

function gridTick(value) {
  const decimals = gridLegend.value?.decimals ?? 1
  return String(Number(Number(value).toFixed(decimals)))
}

/** 起报时间展示：UTC → 北京时间 */
const initLabel = bjHourLabel

function loadSourcesOnce() {
  if (gridSources.value.length) return Promise.resolve()
  if (!sourcesPromise) {
    sourcesPromise = (async () => {
      gridSources.value = await loadGridSources()
      if (!gridSourceCode.value && gridSources.value.length) {
        gridSourceCode.value = gridSources.value[0].sourceCode
        await onSourceChange(gridSourceCode.value)
      }
    })().finally(() => {
      sourcesPromise = null
    })
  }
  return sourcesPromise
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

function onParamChange(value) {
  gridParam.value = value
  emitGrid()
}

function hideGridLayer() {
  if (fieldAbort) {
    fieldAbort.abort()
    fieldAbort = null
  }
  fieldSeq++
  gridFieldLoading.value = false
  gridOverlay?.setVisible(false)
}

function observedGridPalette() {
  return {
    label: props.activeElement.label,
    unit: props.activeElement.unit,
    decimals: props.activeElement.decimals,
    bounds: props.activeElement.bounds,
    minSpan: props.activeElement.minSpan,
    scale: props.colorScale,
    domain: props.colorDomain
  }
}

/** 由当前时次 22 个站点实况按 IDW 插值出规则网格，供实况色斑/数值叠加 */
function buildObservedField() {
  const stations = props.stations
    .map((station) => {
      const value = readElementValue(station, props.activeElement, 'observed')
      const lon = Number(station.lon)
      const lat = Number(station.lat)
      if (!Number.isFinite(value) || !Number.isFinite(lon) || !Number.isFinite(lat)) return null
      return { lon, lat, value }
    })
    .filter(Boolean)
  if (!stations.length) return null

  const west = CITY_BBOX.west - OBSERVED_GRID_PAD
  const south = CITY_BBOX.south - OBSERVED_GRID_PAD
  const nx = Math.ceil((CITY_BBOX.east + OBSERVED_GRID_PAD - west) / OBSERVED_GRID_STEP) + 1
  const ny = Math.ceil((CITY_BBOX.north + OBSERVED_GRID_PAD - south) / OBSERVED_GRID_STEP) + 1
  const east = west + (nx - 1) * OBSERVED_GRID_STEP
  const north = south + (ny - 1) * OBSERVED_GRID_STEP
  const values = new Array(nx * ny)
  let min = Infinity
  let max = -Infinity
  let validCount = 0
  for (let row = 0; row < ny; row++) {
    const lat = south + row * OBSERVED_GRID_STEP
    const cosLat = Math.cos((lat * Math.PI) / 180)
    for (let col = 0; col < nx; col++) {
      const lon = west + col * OBSERVED_GRID_STEP
      const nearest = stations
        .map((station) => {
          const dy = station.lat - lat
          const dx = (station.lon - lon) * cosLat
          return { d2: dx * dx + dy * dy, value: station.value }
        })
        .sort((a, b) => a.d2 - b.d2)
        .slice(0, Math.min(6, stations.length))
      let sum = 0
      let weightSum = 0
      let exact = null
      for (const point of nearest) {
        if (point.d2 < 1e-12) {
          exact = point.value
          break
        }
        const weight = 1 / point.d2
        sum += point.value * weight
        weightSum += weight
      }
      const value = exact !== null ? exact : weightSum > 0 ? sum / weightSum : null
      if (!Number.isFinite(value)) continue
      const rounded = Math.round(value * 1000) / 1000
      values[row * nx + col] = rounded
      min = Math.min(min, rounded)
      max = Math.max(max, rounded)
      validCount++
    }
  }
  if (!validCount) return null
  return {
    source: 'observed',
    param: `observed:${props.activeElement.key}`,
    label: props.activeElement.label,
    unit: props.activeElement.unit,
    initTime: null,
    validTime: props.meta?.observedTime || props.meta?.updatedAt || '',
    nx,
    ny,
    west,
    south,
    east,
    north,
    dlon: OBSERVED_GRID_STEP,
    dlat: OBSERVED_GRID_STEP,
    values,
    min,
    max,
    validCount
  }
}

function loadObservedGridField() {
  if (fieldAbort) {
    fieldAbort.abort()
    fieldAbort = null
  }
  fieldSeq++
  gridFieldLoading.value = false
  try {
    const field = buildObservedField()
    if (!field) {
      gridField.value = null
      gridFieldError.value = '当前实况要素没有可用观测数据'
      gridOverlay?.setVisible(false)
      return
    }
    gridField.value = field
    gridFieldError.value = ''
    gridOverlay?.setField(field, observedGridPalette())
    syncGridOverlayVisibility()
  } catch (err) {
    gridField.value = null
    gridFieldError.value = err?.message || '实况网格生成失败'
    gridOverlay?.setVisible(false)
  }
}

async function loadGridFieldByKey(key) {
  if (!key) {
    hideGridLayer()
    gridField.value = null
    if (gridDataActive.value && props.mode === 'forecast' && gridFileId.value && gridParam.value && !GRID_PARAM_SET.has(gridParam.value)) {
      gridFieldError.value = '当前预报要素不支持网格叠加'
    } else if (gridDataActive.value && props.mode === 'forecast' && gridFileId.value && props.gridStep == null) {
      gridFieldError.value = '该起报没有可选时次'
    } else {
      gridFieldError.value = ''
    }
    return
  }
  if (key.startsWith('obs|')) {
    loadObservedGridField()
    return
  }
  const cached = fieldCache.get(key)
  if (cached) {
    if (fieldAbort) {
      fieldAbort.abort()
      fieldAbort = null
    }
    fieldSeq++
    gridField.value = cached
    gridFieldLoading.value = false
    gridFieldError.value = ''
    gridOverlay?.setField(cached, gridPalette(cached.param))
    syncGridOverlayVisibility()
    return
  }
  if (fieldAbort) fieldAbort.abort()
  const controller = new AbortController()
  fieldAbort = controller
  const seq = ++fieldSeq
  gridFieldLoading.value = true
  gridFieldError.value = ''
  gridField.value = null
  gridOverlay?.setVisible(false)
  try {
    const pad = 0.5
    const bbox = [
      CITY_BBOX.west - pad,
      CITY_BBOX.south - pad,
      CITY_BBOX.east + pad,
      CITY_BBOX.north + pad
    ]
    const data = await loadGridField({
      fileId: gridFileId.value,
      param: gridParam.value,
      step: props.gridStep,
      bbox,
      signal: controller.signal
    })
    if (seq !== fieldSeq) return
    const palette = gridPalette(data.param)
    if (!palette) throw new Error('该要素暂不支持网格叠加')
    fieldCache.set(key, data)
    if (fieldCache.size > 8) fieldCache.delete(fieldCache.keys().next().value)
    gridField.value = data
    gridFieldError.value = ''
    gridOverlay?.setField(data, palette)
    syncGridOverlayVisibility()
  } catch (err) {
    if (seq !== fieldSeq || err?.name === 'AbortError') return
    gridField.value = null
    gridFieldError.value = err?.message || '网格数据加载失败'
    gridOverlay?.setVisible(false)
  } finally {
    if (seq === fieldSeq) {
      gridFieldLoading.value = false
      if (fieldAbort === controller) fieldAbort = null
    }
  }
}

function syncGridOverlayVisibility() {
  const hasField = !!gridField.value
  gridOverlay?.setShadeVisible(hasField && gridShadeOn.value)
  gridOverlay?.setLabelsVisible(hasField && gridLabelsOn.value)
}

function activateGridData() {
  if (props.mode === 'forecast') ensureForecastGrid()
}

function toggleGrid() {
  gridLabelsOn.value = !gridLabelsOn.value
  if (gridLabelsOn.value || gridShadeOn.value) activateGridData()
}

function toggleGridShade() {
  gridShadeOn.value = !gridShadeOn.value
  if (gridLabelsOn.value || gridShadeOn.value) activateGridData()
}

/** 首次叠加时按预报面板同一套默认值取回数据源、起报与时效列表 */
async function ensureForecastGrid() {
  await loadSourcesOnce()
  if (!gridSourceCode.value && gridSources.value.length) {
    gridSourceCode.value = gridSources.value[0].sourceCode
  }
  if (gridDataActive.value && gridSourceCode.value && !gridFiles.value.length && !gridLoading.value) {
    await onSourceChange(gridSourceCode.value)
  }
}

watch(gridFieldKey, (key) => {
  loadGridFieldByKey(key)
})

// 面板展开时按需拉一次数据源
watch(
  gridOpen,
  (open) => {
    if (open) loadSourcesOnce()
  },
  { immediate: true }
)

const LINE_WIDTH = ['case', ['boolean', ['feature-state', 'selected'], false], 2.6, 1.3]
const LINE_COLOR = ['case', ['boolean', ['feature-state', 'selected'], false], '#9ef0ff', 'rgba(150,214,244,.62)']
const LINE_OPACITY = ['case', ['boolean', ['feature-state', 'selected'], false], 1, 0.95]

let overlayDone = false
let alive = true
let hoveredCode = null
let selectedCode = null
let resizeObserver = null
let resizeRaf = 0
let roadData = null
let roadRequest = null
const roadLabelMarkers = []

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
      // 仅作为区县点击、悬浮和双击的命中层，不再按气温填色
      'fill-color': 'rgba(0,0,0,0)',
      'fill-opacity': 0,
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

/** 公路图层：叠在底图之上、区县边界之下；描边和线分开按类别控制，未勾选类别不会留下黑线 */
function addRoadLayers(m) {
  if (!m || !roadData || m.getSource(ROAD_SOURCE)) return
  m.addSource(ROAD_SOURCE, {
    type: 'geojson',
    data: roadData,
    attribution: '© OpenStreetMap contributors'
  })
  const beforeId = m.getLayer('districts-fill') ? 'districts-fill' : undefined
  // 描边统一先画，避免某类描边盖住另一类已勾选的线路
  for (const option of ROAD_OPTIONS) {
    m.addLayer(
      {
        id: `roads-${option.key}-casing`,
        type: 'line',
        source: ROAD_SOURCE,
        filter: ['==', ['get', 'kind'], option.key],
        layout: { 'line-cap': 'round', 'line-join': 'round', visibility: 'none' },
        paint: {
          'line-color': 'rgba(2,8,16,.85)',
          'line-width': option.casingWidth,
          'line-opacity': 0.64
        }
      },
      beforeId
    )
  }
  // 等级高的线路最后画，叠在等级低的上面
  for (const option of [...ROAD_OPTIONS].reverse()) {
    m.addLayer(
      {
        id: `roads-${option.key}`,
        type: 'line',
        source: ROAD_SOURCE,
        filter: ['==', ['get', 'kind'], option.key],
        layout: { 'line-cap': 'round', 'line-join': 'round', visibility: 'none' },
        paint: {
          'line-color': option.color,
          'line-width': option.width,
          'line-opacity': option.opacity
        }
      },
      beforeId
    )
  }
  buildRoadLabels(m)
}

/** 按勾选状态切换公路图层显隐；图层尚未创建时静默跳过 */
function applyRoadState() {
  const m = map.value
  const setVis = (id, visible) => {
    if (m?.getLayer(id)) m.setLayoutProperty(id, 'visibility', visible ? 'visible' : 'none')
  }
  for (const { key: kind } of ROAD_OPTIONS) {
    const visible = roadVisible.value && roadChecks.value.includes(kind)
    setVis(`roads-${kind}-casing`, visible)
    setVis(`roads-${kind}`, visible)
  }
  syncRoadLabels()
}

/**
 * 路线编号标签：同一条线路沿多个路段保留候选点，
 * 当前视野里每隔一段距离显示一个，避免只按全线中点导致某个片区始终没有名字。
 */
function buildRoadLabels(m) {
  clearRoadLabels()
  if (!m || !roadData) return
  const groups = new Map()
  for (const feature of roadData.features) {
    const kind = feature.properties?.kind
    const ref = String(feature.properties?.label || feature.properties?.ref || '')
      .split(';')
      .map((item) => item.trim())
      .filter(Boolean)[0]
    const coords = feature.geometry?.coordinates
    if (!ROAD_BY_KEY.has(kind) || !ref || !Array.isArray(coords) || coords.length < 2) continue
    const key = `${kind}|${ref}`
    let group = groups.get(key)
    if (!group) {
      group = { kind, ref, candidates: [] }
      groups.set(key, group)
    }
    group.candidates.push({ length: lineLength(coords), point: lineMidpoint(coords) })
  }
  const ordered = [...groups.values()].sort((a, b) => {
    const priority =
      (ROAD_BY_KEY.get(a.kind)?.priority ?? 99) - (ROAD_BY_KEY.get(b.kind)?.priority ?? 99)
    if (priority) return priority
    return (
      Math.max(...b.candidates.map((c) => c.length)) -
      Math.max(...a.candidates.map((c) => c.length))
    )
  })
  const MIN_ANCHOR_GAP = 0.05
  for (const group of ordered) {
    group.candidates.sort((a, b) => b.length - a.length)
    const kept = []
    for (const candidate of group.candidates) {
      if (kept.some((other) => geoDistance(other.point, candidate.point) < MIN_ANCHOR_GAP)) continue
      kept.push(candidate)
    }
    for (const candidate of kept) {
      const el = document.createElement('div')
      el.className = 'road-ref-label'
      el.style.setProperty('--c', ROAD_COLORS[group.kind])
      el.textContent = group.ref
      const marker = new maplibregl.Marker({ element: el, anchor: 'center' })
        .setLngLat(candidate.point)
        .addTo(m)
      roadLabelMarkers.push({
        key: `${group.kind}|${group.ref}`,
        kind: group.kind,
        marker,
        el,
        width: roadLabelWidth(group.ref),
        priority: ROAD_BY_KEY.get(group.kind)?.priority ?? 99,
        length: candidate.length
      })
    }
  }
  syncRoadLabels()
}

/** 标签宽度估算：中文按 10px、ASCII 按 6.2px，用于标签避让 */
function roadLabelWidth(text) {
  let width = 0
  for (const char of text) width += /[\u2e80-\u9fff]/.test(char) ? 10 : 6.2
  return Math.ceil(width + 12)
}

function lineLength(coords) {
  let total = 0
  for (let i = 1; i < coords.length; i++) {
    const a = coords[i - 1]
    const b = coords[i]
    const cos = Math.cos((((a[1] + b[1]) / 2) * Math.PI) / 180)
    total += Math.hypot((b[0] - a[0]) * cos, b[1] - a[1])
  }
  return total
}

function lineMidpoint(coords) {
  let total = 0
  const segments = []
  for (let i = 1; i < coords.length; i++) {
    const a = coords[i - 1]
    const b = coords[i]
    const cos = Math.cos((((a[1] + b[1]) / 2) * Math.PI) / 180)
    const length = Math.hypot((b[0] - a[0]) * cos, b[1] - a[1])
    segments.push({ a, b, length })
    total += length
  }
  let remaining = total / 2
  for (const segment of segments) {
    if (remaining <= segment.length) {
      const ratio = segment.length ? remaining / segment.length : 0
      return [
        segment.a[0] + (segment.b[0] - segment.a[0]) * ratio,
        segment.a[1] + (segment.b[1] - segment.a[1]) * ratio
      ]
    }
    remaining -= segment.length
  }
  return coords[coords.length - 1]
}

function geoDistance(a, b) {
  const cos = Math.cos((((a[1] + b[1]) / 2) * Math.PI) / 180)
  return Math.hypot((a[0] - b[0]) * cos, a[1] - b[1])
}

function clearRoadLabels() {
  while (roadLabelMarkers.length) roadLabelMarkers.pop().marker.remove()
}

/** 标签显隐：先看勾选，再按像素位置避让；同一条线路至少隔一段距离才重复显示 */
function syncRoadLabels() {
  const m = map.value
  if (!m) return
  const ROUTE_LABEL_GAP = 120
  const placed = []
  const placedByRoute = new Map()
  const ordered = [...roadLabelMarkers].sort((a, b) => a.priority - b.priority || b.length - a.length)
  for (const item of ordered) {
    const visible = roadShown.value && roadChecks.value.includes(item.kind)
    if (!visible) {
      item.el.style.display = 'none'
      continue
    }
    const point = m.project(item.marker.getLngLat())
    const routePoints = placedByRoute.get(item.key) || []
    const tooClose = routePoints.some(
      (other) => Math.hypot(other.x - point.x, other.y - point.y) < ROUTE_LABEL_GAP
    )
    if (tooClose) {
      item.el.style.display = 'none'
      continue
    }
    const box = {
      left: point.x - item.width / 2,
      right: point.x + item.width / 2,
      top: point.y - 8,
      bottom: point.y + 8
    }
    const overlaps = placed.some(
      (other) =>
        box.left < other.right + 3 &&
        box.right + 3 > other.left &&
        box.top < other.bottom + 2 &&
        box.bottom + 2 > other.top
    )
    if (overlaps) {
      item.el.style.display = 'none'
      continue
    }
    placed.push(box)
    routePoints.push(point)
    placedByRoute.set(item.key, routePoints)
    item.el.style.display = ''
  }
}

/** 首次勾选时按需加载公路数据；失败后保留数据为空，允许重试 */
function ensureRoadsLoaded() {
  if (!roadVisible.value) {
    applyRoadState()
    return Promise.resolve()
  }
  if (roadData) {
    applyRoadState()
    return Promise.resolve()
  }
  if (roadRequest) return roadRequest
  roadState.value = 'loading'
  roadError.value = ''
  roadRequest = fetch(ROAD_DATA_URL)
    .then((res) => {
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      return res.json()
    })
    .then((data) => {
      if (!alive) return
      if (data?.type !== 'FeatureCollection' || !Array.isArray(data.features)) {
        throw new Error('GeoJSON 格式异常')
      }
      roadData = data
      const counts = Object.fromEntries(ROAD_OPTIONS.map((option) => [option.key, 0]))
      data.features.forEach((feature) => {
        const kind = feature.properties?.kind
        if (kind in counts) counts[kind]++
      })
      roadCounts.value = counts
      if (overlayDone && map.value) addRoadLayers(map.value)
      roadState.value = 'ready'
      applyRoadState()
    })
    .catch((err) => {
      if (!alive) return
      console.warn('[map] 公路数据加载失败：', err?.message || err)
      roadData = null
      roadRequest = null
      roadState.value = 'error'
      roadError.value = '公路数据加载失败'
      applyRoadState()
    })
  return roadRequest
}

function retryRoads() {
  roadEnabled.value = true
  roadRequest = null
  roadState.value = 'idle'
  roadError.value = ''
  if (!roadChecks.value.length) roadChecks.value = ['national', 'provincial']
  ensureRoadsLoaded()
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

const districtNameMarkers = []

function ringCentroid(ring) {
  let twice = 0
  let cx = 0
  let cy = 0
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
    const x0 = ring[j][0]
    const y0 = ring[j][1]
    const x1 = ring[i][0]
    const y1 = ring[i][1]
    const f = x0 * y1 - x1 * y0
    twice += f
    cx += (x0 + x1) * f
    cy += (y0 + y1) * f
  }
  if (Math.abs(twice) < 1e-12) return null
  return { lon: cx / (3 * twice), lat: cy / (3 * twice), area: Math.abs(twice) / 2 }
}

function geometryCentroid(geometry) {
  if (!geometry) return null
  const polygons =
    geometry.type === 'Polygon'
      ? [geometry.coordinates]
      : geometry.type === 'MultiPolygon'
        ? geometry.coordinates
        : []
  let area = 0
  let lon = 0
  let lat = 0
  polygons.forEach((polygon) => {
    if (!polygon?.length) return
    const c = ringCentroid(polygon[0])
    if (!c || !(c.area > 0)) return
    area += c.area
    lon += c.lon * c.area
    lat += c.lat * c.area
  })
  return area > 0 ? { lon: lon / area, lat: lat / area, area } : null
}

function clearDistrictLabels() {
  districtNameMarkers.forEach((marker) => marker.remove())
  districtNameMarkers.length = 0
}

function refreshDistrictLabels() {
  const m = map.value
  if (!m || !layerChecks.value.includes('named')) {
    clearDistrictLabels()
    return
  }
  const features = m.querySourceFeatures('districts', { sourceLayer: DISTRICT_SOURCE })
  const groups = new Map()
  features.forEach((feature) => {
    const code = feature.properties?.adcode
    if (!code || !feature.geometry) return
    const c = geometryCentroid(feature.geometry)
    if (!c || !(c.area > 0)) return
    let group = groups.get(code)
    if (!group) {
      group = { lon: 0, lat: 0, area: 0, name: feature.properties?.name || '' }
      groups.set(code, group)
    }
    group.lon += c.lon * c.area
    group.lat += c.lat * c.area
    group.area += c.area
    if (!group.name && feature.properties?.name) group.name = feature.properties.name
  })
  if (!groups.size) {
    clearDistrictLabels()
    return
  }
  clearDistrictLabels()
  groups.forEach((group, code) => {
    const name = group.name || props.stations.find((s) => s.code === code)?.name || code
    const element = document.createElement('div')
    element.className = 'district-name-label'
    element.textContent = name
    const marker = new maplibregl.Marker({ element, anchor: 'center' })
      .setLngLat([group.lon / group.area, group.lat / group.area])
      .addTo(m)
    districtNameMarkers.push(marker)
  })
}

/** 瓦片异步加载时，空闲后补一次区县名称 */
function refreshDistrictLabelsIfNeeded() {
  if (layerChecks.value.includes('named') && districtNameMarkers.length < 15) {
    refreshDistrictLabels()
  }
}

/** 应用叠加层开关 */
function applyLayerState() {
  const m = map.value
  if (!m) return
  const on = (k) => layerChecks.value.includes(k)
  const named = on('named')
  const setVis = (id, visible) => {
    if (m.getLayer(id)) m.setLayoutProperty(id, 'visibility', visible ? 'visible' : 'none')
  }
  setVis('districts-line', on('border') || named)
  setVis('city-line', on('city') || named)
  if (named) refreshDistrictLabels()
  else clearDistrictLabels()
  syncMarkerVisibility()
}

watch([gridLabelsOn, gridShadeOn, gridField], syncGridOverlayVisibility)

/** 点位显隐 = 独立总开关 + 单站点隐藏列表 */
function syncMarkerVisibility() {
  const master = stationsOn.value
  const hidden = new Set(props.hiddenCodes || [])
  markerEls.forEach((el, code) => {
    el.style.display = master && !hidden.has(code) ? '' : 'none'
  })
}

watch(layerChecks, applyLayerState, { deep: true })

watch(
  [roadChecks, roadEnabled],
  () => {
    if (roadEnabled.value && roadChecks.value.length) ensureRoadsLoaded()
    else applyRoadState()
  },
  { deep: true }
)

watch(() => props.hiddenCodes, syncMarkerVisibility, { deep: true })

watch(stationsOn, syncMarkerVisibility)

/** 时间轴切换档位、工具条切换实况/预报后，点位数值、区县填色、选中卡都要跟着换 */
watch(
  [modeStations, () => props.activeElement, () => props.colorScale, () => props.colorDomain],
  () => {
    const list = modeStations.value
    if (!list?.length || !map.value) return
    list.forEach((s) => {
      const el = markerEls.get(s.code)
      if (!el) return
      el.style.setProperty('--c', stationColor(s))
      const tag = el.querySelector('.tag')
      if (tag) tag.innerHTML = `${formatElementValue(valueOfStation(s), props.activeElement)}<i>${s.name}</i>`
    })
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
    const value = station ? valueOfStation(station) : NaN
    tip.value = {
      show: true,
      x: e.point.x,
      y: e.point.y,
      name: p.name || station?.name || code,
      code,
      value,
      hasData: !!station && Number.isFinite(value),
      hasStation: !!station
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
    el.style.setProperty('--c', stationColor(s))
    el.innerHTML = `<span class="ring"></span><span class="core"></span>
      <span class="tag">${formatElementValue(valueOfStation(s), props.activeElement)}<i>${s.name}</i></span>`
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

  if (roadData) {
    try {
      addRoadLayers(m)
    } catch (err) {
      console.error('[map] 公路图层初始化失败：', err?.message || err)
    }
  }

  renderMarkers()
  applyLayerState()
  applyRoadState()
  gridOverlay = new GridOverlay(m)
  if (gridDataActive.value && gridField.value) {
    const palette =
      gridField.value.source === 'observed'
        ? observedGridPalette()
        : gridPalette(gridField.value.param)
    if (palette) gridOverlay.setField(gridField.value, palette)
    syncGridOverlayVisibility()
  }
  m.on('idle', refreshDistrictLabelsIfNeeded)
  m.on('moveend', syncRoadLabels)
  m.on('resize', syncRoadLabels)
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
    attributionControl: false,
    preserveDrawingBuffer: true
  })

  // 比例尺：用 MapLibre 原生控件（随缩放自动换 m/km 并显示数值），
  // 不再用装饰性横线。右下角定位由 .maplibregl-ctrl-bottom-right 的 CSS 接管。
  map.value.addControl(new maplibregl.ScaleControl({ maxWidth: 110, unit: 'metric' }), 'bottom-right')

  map.value.on('load', buildOverlay)
  map.value.on('style.load', buildOverlay)
  setTimeout(buildOverlay, 1200)
  map.value.on('mousemove', updateCursorCoord)
  map.value.getCanvas().addEventListener('mouseleave', clearCursorCoord)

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
  if (fieldAbort) fieldAbort.abort()
  fieldSeq++
  gridOverlay?.remove()
  gridOverlay = null
  clearDistrictLabels()
  clearRoadLabels()
  fieldCache.clear()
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

      <el-popover
        v-model:visible="roadOpen"
        placement="left"
        :width="216"
        trigger="click"
        popper-class="map-layer-pop"
      >
        <template #reference>
          <el-button
            class="map-tool has-lbl"
            :class="{ 'is-on': roadShown || roadOpen }"
            title="公路：显示 / 隐藏石家庄市高速、国道、省道、县道、乡道（数据来源 OpenStreetMap）"
          >
            <el-icon><Guide /></el-icon>
            <span class="mt-t">公路</span>
          </el-button>
        </template>

        <div class="lp-h">公路图层</div>
        <el-checkbox-group v-model="roadChecks" class="lp-checks">
          <el-checkbox v-for="opt in ROAD_OPTIONS" :key="opt.key" :value="opt.key">
            <span class="road-opt">
              <i class="road-sw" :style="{ background: opt.color, color: opt.color }"></i>
              {{ opt.label }}
              <em v-if="roadState === 'ready'" class="road-cnt">{{ roadCounts[opt.key] || 0 }} 段</em>
            </span>
          </el-checkbox>
        </el-checkbox-group>
        <div v-if="roadState === 'loading'" class="lp-tip">公路数据加载中…</div>
        <div v-else-if="roadState === 'error'" class="lp-tip road-err">
          {{ roadError }}
          <button type="button" class="lp-retry" @click="retryRoads">重试</button>
        </div>
      </el-popover>

      <el-popover
        v-model:visible="elementOpen"
        placement="left"
        :width="186"
        trigger="click"
        popper-class="map-layer-pop"
      >
        <template #reference>
          <el-button
            class="map-tool has-lbl"
            :class="{ 'is-on': elementOpen }"
            :title="`地图着色要素：${activeElement.label}（${activeElement.unit}）`"
          >
            <el-icon><Odometer /></el-icon>
            <span class="mt-t">要素</span>
          </el-button>
        </template>

        <div class="lp-h">地图着色要素</div>
        <el-radio-group
          :model-value="activeElement.key"
          class="lp-radios"
          @change="emit('update:activeElement', $event)"
        >
          <el-radio v-for="el in availableElements" :key="el.key" :value="el.key">
            {{ el.label }}
          </el-radio>
        </el-radio-group>
        <div class="lp-tip">当前：{{ activeElement.label }}（{{ activeElement.unit }}）</div>
      </el-popover>

      <div class="rail-sep"></div>
      <el-button
        class="map-tool has-lbl mode-tool"
        :class="{ 'is-on': mode === 'observed' }"
        :aria-pressed="mode === 'observed'"
        title="地图按当前档位的实况气温着色"
        @click="switchMode('observed')"
      >
        <el-icon><DataLine /></el-icon>
        <span class="mt-t">实况</span>
      </el-button>
      <el-popover
        v-model:visible="gridOpen"
        placement="left"
        :width="286"
        trigger="manual"
        popper-class="map-layer-pop"
      >
        <template #reference>
          <el-button
            class="map-tool has-lbl mode-tool"
            :class="{ 'is-on': mode === 'forecast' }"
            :aria-pressed="mode === 'forecast'"
            title="地图按选中预报日的最高温着色（预报数据未就绪时沿用实况）"
            @click="switchMode('forecast')"
          >
            <el-icon><Calendar /></el-icon>
            <span class="mt-t">预报</span>
          </el-button>
        </template>
        <div class="grid-fc grid-fc-pop">
          <div class="cap">
            GRID FORECAST
            <button class="gx" title="收起" @click="gridOpen = false">×</button>
          </div>
          <GridSelectFields
            :sources="gridSources"
            :source-code="gridSourceCode"
            :files="gridFiles"
            :file-id="gridFileId"
            :param-options="paramOptions"
            :param="gridParam"
            :loading="gridLoading"
            @source="gridSourceCode = $event; onSourceChange($event)"
            @file="gridFileId = $event; onFileChange($event)"
            @param="onParamChange"
          />
        </div>
      </el-popover>
      <el-button
        class="map-tool has-lbl"
        :class="{ 'is-on': gridLabelsOn }"
        :title="mode === 'observed' ? '显示/隐藏实况插值网格的节点数值' : '显示/隐藏当前预报网格的节点数值（数据源、起报、要素沿用预报选择，时次跟随底部时间轴）'"
        @click="toggleGrid"
      >
        <el-icon><Histogram /></el-icon>
        <span class="mt-t">网格</span>
      </el-button>
      <el-button
        class="map-tool has-lbl"
        :class="{ 'is-on': gridShadeOn }"
        :title="mode === 'observed' ? '显示/隐藏实况色斑图' : '显示/隐藏当前预报网格的色斑图'"
        @click="toggleGridShade"
      >
        <el-icon><PieChart /></el-icon>
        <span class="mt-t">色斑</span>
      </el-button>
      <div class="rail-sep"></div>

      <el-button
        class="map-tool has-lbl"
        :class="{ 'is-on': stationsOn, 'is-dim': !stationsOn }"
        :title="stationsTitle"
        @click="stationsOn = !stationsOn"
      >
        <el-icon><Location /></el-icon>
        <span class="mt-t">站点</span>
      </el-button>

      <el-button class="map-tool has-lbl" title="复位视野（市域铺满）" @click="resetView">
        <el-icon><RefreshLeft /></el-icon>
        <span class="mt-t">复位</span>
      </el-button>
      <div class="rail-sep"></div>
      <el-button class="map-tool has-lbl" title="管理当前要素的色阶分级" @click="emit('open-color-scale')">
        <el-icon><Brush /></el-icon>
        <span class="mt-t">色阶</span>
      </el-button>
      <el-button class="map-tool has-lbl" title="打开 Cesium 三维气象地图" @click="openCesium">
        <el-icon><Location /></el-icon>
        <span class="mt-t">三维</span>
      </el-button>
    </div>

    <div
      v-if="tip.show"
      class="map-tip"
      :style="{ left: tip.x + 14 + 'px', top: tip.y + 10 + 'px' }"
    >
      <b>{{ tip.name }}</b>
      <span>{{ tip.code }}</span>
      <div v-if="tip.hasData">{{ activeElement.label }} {{ formatElementValue(tip.value, activeElement) }}</div>
      <div v-else class="na">{{ tip.hasStation ? '无数据' : '无监测点' }}</div>
    </div>

    <div class="map-coord" aria-label="鼠标所在经纬度">
      <span class="k">经度</span>
      <b ref="coordLonEl" class="num">--</b>
      <span class="sep"></span>
      <span class="k">纬度</span>
      <b ref="coordLatEl" class="num">--</b>
    </div>

    <button
      class="map-shot"
      type="button"
      title="截取当前标题、地图和色卡"
      @click="captureMapScreenshot"
    >
      <el-icon><Camera /></el-icon>
      <span>截图</span>
    </button>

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

    <div class="map-legend">
      <template v-if="gridDataActive && mode === 'forecast'">
        <div class="h">{{ gridLegendTitle }}</div>
        <template v-if="gridLegend && gridField">
          <div class="grad" :style="{ background: gridLegend.gradient }"></div>
          <div class="sc">
            <span
              v-for="tk in gridLegend.ticks"
              :key="`${tk.percent}-${tk.value}`"
              :style="{ left: tk.percent + '%' }"
            >
              {{ gridTick(tk.value) }}
            </span>
          </div>
          <div class="row">
            起报 {{ bjHourLabel(gridField.initTime) }} · 有效 {{ bjHourLabel(gridField.validTime) }} ·
            {{ gridField.validCount }} 点
          </div>
        </template>
        <div v-else class="row">
          {{ gridFieldLoading ? '网格数据加载中…' : (gridFieldError || '请选择数据源、起报时间与要素') }}
        </div>
      </template>
      <template v-else>
        <div class="h">
          {{ activeElement.label }}色阶 · {{ legendModel.valid }} 站 · {{ activeElement.unit }}
        </div>
        <div class="grad" :style="{ background: legendModel.gradient }"></div>
        <div class="sc">
          <span
            v-for="tk in legendModel.ticks"
            :key="`${tk.percent}-${tk.value}`"
            :style="{ left: tk.percent + '%' }"
          >
            {{ formatElementTick(tk.value, activeElement) }}
          </span>
        </div>
        <div v-if="legendModel.missing" class="row">
          <span
            class="sw"
            :style="{ background: colorScale.noDataColor, color: colorScale.noDataColor }"
          ></span>
          无数据 {{ legendModel.missing }} 站
        </div>
        <div v-if="mode === 'observed' && gridDataActive && gridFieldError" class="row">
          {{ gridFieldError }}
        </div>
      </template>
    </div>

    <DistrictForecastDialog v-model="forecastOpen" :district="forecastTarget" />
  </div>
</template>
