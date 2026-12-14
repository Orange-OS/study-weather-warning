/**
 * 格点场色阶：每个要素一套固定色阶（不随时次变），这样不同时次的色斑可横向比较。
 * 超出色阶范围的值钳制到首尾颜色。
 */

/** 可供选择的格点要素（与后端 GridVariableEnum 对齐） */
export const GRID_FIELDS = [
  { code: 'temperature_2m', label: '气温', unit: '℃' },
  { code: 'relative_humidity_2m', label: '相对湿度', unit: '%' },
  { code: 'precipitation', label: '降水量', unit: 'mm' },
  { code: 'wind_speed_10m', label: '风速', unit: 'km/h' },
  { code: 'pressure_msl', label: '海平面气压', unit: 'hPa' }
]

const hex2rgb = (hex) => [
  parseInt(hex.slice(1, 3), 16),
  parseInt(hex.slice(3, 5), 16),
  parseInt(hex.slice(5, 7), 16)
]

const lerp = (a, b, k) => a + (b - a) * k

/** 每个要素的色阶定义；alphaFor 可选，用来把「0 降水」画成透明 */
export const GRID_SCALES = {
  temperature_2m: {
    label: '气温',
    unit: '℃',
    // 显示窗口至少 18℃：固定色阶跨 -30~40，冬季实际只有十几度，
    // 不收缩窗口的话整片色斑会被压在两三个色号里，看不出分布
    window: 18,
    hard: [-30, 42],
    stops: [
      [-30, '#3b0a5c'],
      [-20, '#3b2f8f'],
      [-10, '#2f6fb5'],
      [-5, '#46a3d1'],
      [0, '#9fe0f0'],
      [5, '#7fd6a1'],
      [10, '#c8e66a'],
      [15, '#f5e07a'],
      [20, '#f7b64a'],
      [25, '#ef7a3b'],
      [30, '#d63b2f'],
      [35, '#a3122a'],
      [40, '#6b0a1e']
    ]
  },
  relative_humidity_2m: {
    label: '相对湿度',
    unit: '%',
    window: 40,
    hard: [0, 100],
    stops: [
      [0, '#7a4b1f'],
      [20, '#a9752c'],
      [40, '#c9b06a'],
      [60, '#8fc6a8'],
      [80, '#3fa3c9'],
      [100, '#1b5fa8']
    ]
  },
  precipitation: {
    label: '降水量',
    unit: 'mm',
    // 降水必须按绝对量分级，不做窗口自适应
    stops: [
      [0, '#9bd7c8'],
      [0.5, '#6fc6a8'],
      [1, '#4fb3e8'],
      [3, '#3f7fd6'],
      [6, '#6a55c8'],
      [12, '#a03bbf'],
      [20, '#d0366b'],
      [30, '#7a0f2a']
    ],
    // 0 降水不染色，避免整片地图被淡色糊住
    alphaFor: (v) => (v <= 0.05 ? 0 : v < 0.5 ? 0.55 : 1)
  },
  wind_speed_10m: {
    label: '风速',
    unit: 'km/h',
    window: 24,
    hard: [0, 90],
    stops: [
      [0, '#dbeafe'],
      [5, '#9fd0ef'],
      [10, '#6fc3e0'],
      [20, '#59d3a5'],
      [30, '#c9e05a'],
      [40, '#f2c14e'],
      [50, '#ef8a3c'],
      [65, '#dd4b39'],
      [80, '#8f1f3a']
    ]
  },
  pressure_msl: {
    label: '海平面气压',
    unit: 'hPa',
    window: 20,
    hard: [970, 1040],
    stops: [
      [970, '#3b2f8f'],
      [985, '#2f6fb5'],
      [995, '#46a3d1'],
      [1005, '#9fe0f0'],
      [1013, '#eadc8a'],
      [1020, '#f0b063'],
      [1028, '#e2703a'],
      [1040, '#9c1f2d']
    ]
  }
}

/** 缺省兜底色阶（气温） */
export const DEFAULT_SCALE = GRID_SCALES.temperature_2m

/**
 * 单个值 → [r, g, b]（超出范围钳制）。
 */
export function colorAt(v, scale = DEFAULT_SCALE) {
  const stops = scale.stops
  if (!(v > stops[0][0])) {
    return hex2rgb(stops[0][1])
  }
  for (let i = 0; i < stops.length - 1; i++) {
    const [v0, c0] = stops[i]
    const [v1, c1] = stops[i + 1]
    if (v <= v1) {
      const k = (v - v0) / (v1 - v0 || 1)
      const a = hex2rgb(c0)
      const b = hex2rgb(c1)
      return [lerp(a[0], b[0], k), lerp(a[1], b[1], k), lerp(a[2], b[2], k)]
    }
  }
  return hex2rgb(stops[stops.length - 1][1])
}

/**
 * 生成 256 级颜色查找表：逐像素查表比每像素遍历色阶快一个量级。
 * 返回 Uint8ClampedArray，长度 size * 4（RGBA）。
 */
export function buildColorLut(scale = DEFAULT_SCALE, lo, hi, size = 256) {
  const stops = scale.stops
  if (!Number.isFinite(lo)) lo = stops[0][0]
  if (!Number.isFinite(hi)) hi = stops[stops.length - 1][0]
  const span = hi - lo || 1
  const lut = new Uint8ClampedArray(size * 4)
  for (let i = 0; i < size; i++) {
    const v = lo + (i / (size - 1)) * span
    const c = colorAt(v, scale)
    lut[i * 4] = c[0]
    lut[i * 4 + 1] = c[1]
    lut[i * 4 + 2] = c[2]
    lut[i * 4 + 3] = scale.alphaFor ? Math.round(scale.alphaFor(v) * 255) : 255
  }
  return lut
}

/**
 * 图例用的 CSS 渐变串（只取窗口内的色阶段）。
 */
export function buildGradientCss(scale = DEFAULT_SCALE, lo, hi) {
  const stops = scale.stops
  if (!Number.isFinite(lo)) lo = stops[0][0]
  if (!Number.isFinite(hi)) hi = stops[stops.length - 1][0]
  const span = hi - lo || 1
  const rgb = (v) => {
    const [r, g, b] = colorAt(v, scale)
    return `rgb(${Math.round(r)},${Math.round(g)},${Math.round(b)})`
  }
  const parts = [`${rgb(lo)} 0%`]
  stops.forEach(([v, c]) => {
    if (v > lo && v < hi) parts.push(`${c} ${(((v - lo) / span) * 100).toFixed(1)}%`)
  })
  parts.push(`${rgb(hi)} 100%`)
  return `linear-gradient(90deg, ${parts.join(', ')})`
}

/** 色阶上下界，图例刻度用 */
export function scaleRange(scale = DEFAULT_SCALE) {
  const stops = scale.stops
  return { lo: stops[0][0], hi: stops[stops.length - 1][0] }
}

/**
 * 计算当前场次的显示窗口 [lo, hi]。
 * <p>有 window 的要素按「场次均值 ± 至少 window/2」开窗，并夹在 hard 边界内；
 * 没有 window 的（降水、风向）直接用整条色阶。</p>
 */
export function resolveWindow(scale = DEFAULT_SCALE, data) {
  const stops = scale.stops
  const stopsLo = stops[0][0]
  const stopsHi = stops[stops.length - 1][0]
  if (!scale.window || !data) {
    return { lo: stopsLo, hi: stopsHi }
  }
  const min = Number(data.minValue)
  const max = Number(data.maxValue)
  if (!Number.isFinite(min) || !Number.isFinite(max)) {
    return { lo: stopsLo, hi: stopsHi }
  }
  const mid = (min + max) / 2
  const half = Math.max(scale.window / 2, ((max - min) / 2) * 1.2)
  let lo = mid - half
  let hi = mid + half
  const hardLo = scale.hard ? scale.hard[0] : stopsLo
  const hardHi = scale.hard ? scale.hard[1] : stopsHi
  if (lo < hardLo) {
    hi += hardLo - lo
    lo = hardLo
  }
  if (hi > hardHi) {
    lo -= hi - hardHi
    hi = hardHi
  }
  return {
    lo: Math.max(lo, hardLo),
    hi: Math.min(hi, hardHi)
  }
}
