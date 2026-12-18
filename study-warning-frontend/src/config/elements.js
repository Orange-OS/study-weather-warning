/**
 * 可着色要素注册表。
 *
 * 每个要素只在这里声明一次：取值字段、单位、数值范围、最小跨度、默认色卡与预设。
 * 色卡算法（utils/colorScale.js）不感知任何具体字段或单位。
 */

const NO_DATA = '#5b7a92'

const clone = (value) => JSON.parse(JSON.stringify(value))

const scale = (mode, stops, interpolation = 'linear') => ({
  version: 2,
  mode,
  stops: stops.map(([value, color]) => ({ value, color })),
  interpolation,
  noDataColor: NO_DATA
})

const TEMPERATURE_STOPS = [
  [-20, '#1e3a8a'],
  [-10, '#2563eb'],
  [0, '#0e9aa7'],
  [10, '#2fa05f'],
  [20, '#fbbf24'],
  [30, '#fb923c'],
  [40, '#dc2626']
]

export const ELEMENTS = [
  {
    key: 'temperature',
    label: '气温',
    unit: '℃',
    decimals: 1,
    signed: true,
    observedField: 't',
    forecastField: 'hi',
    bounds: [-60, 60],
    minSpan: 0.4,
    defaultScale: scale('fixed', TEMPERATURE_STOPS),
    presets: [
      { label: '全年标准档', scale: scale('fixed', TEMPERATURE_STOPS) },
      {
        label: '冬季细档',
        scale: scale('fixed', [
          [-10, '#1e3a8a'],
          [-5, '#2563eb'],
          [0, '#0e9aa7'],
          [5, '#2fa05f'],
          [10, '#fbbf24']
        ])
      },
      {
        label: '夏季档',
        scale: scale('fixed', [
          [15, '#0e9aa7'],
          [20, '#2fa05f'],
          [25, '#fbbf24'],
          [30, '#fb923c'],
          [35, '#dc2626'],
          [40, '#7f1d1d']
        ])
      },
      {
        label: '自适应档',
        scale: scale('adaptive', [
          [-2, '#1e5aa8'],
          [0, '#0e9aa7'],
          [1, '#2fa05f'],
          [2, '#dd8a1c']
        ])
      }
    ]
  },
  {
    key: 'apparentTemp',
    label: '体感温度',
    unit: '℃',
    decimals: 1,
    signed: true,
    observedField: 'at',
    forecastField: null,
    bounds: [-70, 70],
    minSpan: 0.4,
    defaultScale: scale('fixed', [
      [-25, '#1e3a8a'],
      [-15, '#2563eb'],
      [-5, '#0e9aa7'],
      [5, '#2fa05f'],
      [15, '#fbbf24'],
      [25, '#fb923c'],
      [35, '#dc2626']
    ])
  },
  {
    key: 'humidity',
    label: '湿度',
    unit: '%',
    decimals: 0,
    signed: false,
    observedField: 'h',
    forecastField: null,
    bounds: [0, 100],
    minSpan: 2,
    defaultScale: scale('fixed', [
      [0, '#8c6d46'],
      [20, '#b59a6b'],
      [40, '#c9c77a'],
      [60, '#7cc576'],
      [80, '#2fa05f'],
      [100, '#0e7a5f']
    ])
  },
  {
    key: 'windSpeed',
    label: '风速',
    unit: 'km/h',
    decimals: 1,
    signed: false,
    observedField: 'w',
    forecastField: null,
    bounds: [0, 200],
    minSpan: 0.4,
    defaultScale: scale('fixed', [
      [0, '#2fa05f'],
      [5, '#9bd03c'],
      [10, '#fbbf24'],
      [20, '#fb923c'],
      [30, '#dc2626'],
      [50, '#7f1d1d']
    ])
  },
  {
    key: 'pressure',
    label: '气压',
    unit: 'hPa',
    decimals: 1,
    signed: false,
    observedField: 'p',
    forecastField: null,
    bounds: [800, 1100],
    minSpan: 1,
    defaultScale: scale('fixed', [
      [950, '#1e3a8a'],
      [980, '#2563eb'],
      [1000, '#0e9aa7'],
      [1010, '#e2e8f0'],
      [1020, '#fbbf24'],
      [1030, '#fb923c'],
      [1050, '#dc2626']
    ])
  },
  {
    key: 'precipitation',
    label: '降水量',
    unit: 'mm',
    decimals: 1,
    signed: false,
    observedField: 'pr',
    forecastField: null,
    bounds: [0, 500],
    minSpan: 0.2,
    defaultScale: scale('fixed', [
      [0, '#1e5aa8'],
      [5, '#0e9aa7'],
      [10, '#2fa05f'],
      [25, '#fbbf24'],
      [50, '#fb923c'],
      [100, '#dc2626']
    ])
  },
  {
    key: 'precipProb',
    label: '降水概率',
    unit: '%',
    decimals: 0,
    signed: false,
    observedField: null,
    forecastField: 'pp',
    bounds: [0, 100],
    minSpan: 2,
    defaultScale: scale('fixed', [
      [0, '#1e5aa8'],
      [20, '#0e9aa7'],
      [40, '#7ee0c8'],
      [60, '#fbbf24'],
      [80, '#fb923c'],
      [100, '#dc2626']
    ])
  }
]

export const ELEMENT_MAP = Object.fromEntries(ELEMENTS.map((e) => [e.key, e]))

export function resolveElement(key) {
  return ELEMENT_MAP[key] || ELEMENTS[0]
}

export function defaultScaleFor(element) {
  const el = resolveElement(element?.key || element)
  return clone(el.defaultScale)
}

export function createDefaultColorScales() {
  return Object.fromEntries(ELEMENTS.map((e) => [e.key, defaultScaleFor(e)]))
}

/** 当前模式可用的要素：预报模式只列有对应预报字段的要素 */
export function availableElementsFor(mode) {
  return ELEMENTS.filter((e) => (mode === 'forecast' ? !!e.forecastField : !!e.observedField))
}

export function toFiniteNumber(v) {
  if (v === null || v === undefined || v === '') return NaN
  const n = Number(v)
  return Number.isFinite(n) ? n : NaN
}

/** 读取某个站点在当前模式下的要素值：实况取实况字段，预报取当日预报字段 */
export function readElementValue(station, element, mode, forecastData) {
  if (!station || !element) return NaN
  if (mode === 'forecast') {
    if (!element.forecastField) return NaN
    const day = forecastData?.[station.code]
    return day ? toFiniteNumber(day[element.forecastField]) : NaN
  }
  if (!element.observedField) return NaN
  return toFiniteNumber(station[element.observedField])
}

/** 要素数值显示：缺失给 --，正值按要素配置决定是否带 + */
export function formatElementValue(value, element, withUnit = true) {
  const el = resolveElement(element?.key || element)
  if (!Number.isFinite(value)) return '--'
  const text = `${el.signed && value > 0 ? '+' : ''}${value.toFixed(el.decimals)}`
  return withUnit ? `${text} ${el.unit}` : text
}

/** 坐标轴刻度：去掉多余的 .0，保留必要的精度 */
export function formatElementTick(value, element) {
  const el = resolveElement(element?.key || element)
  if (!Number.isFinite(value)) return '--'
  return String(Number(value.toFixed(el.decimals)))
}
