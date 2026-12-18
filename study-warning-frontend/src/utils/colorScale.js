/**
 * 通用色卡（version 2）。
 *
 * 色阶 stops 直接使用实际要素值（温度 ℃、湿度 %、风速 km/h ...）。
 *  - fixed：区间 = 首尾色阶的 value，越界夹到端点；
 *  - adaptive：把首尾色阶的 value 跨度当作色阶模板，线性映射到当前数据 min~max。
 * 本模块不包含任何要素字段名、单位或温度专用逻辑。
 */

const HEX_RE = /^#[0-9a-fA-F]{6}$/
const MODES = ['fixed', 'adaptive']
const INTERPOLATIONS = ['linear', 'step']

const clone = (value) => JSON.parse(JSON.stringify(value))

function numberOf(value) {
  if (value === null || value === undefined || value === '') return NaN
  const n = Number(value)
  return Number.isFinite(n) ? n : NaN
}

function isHex(value) {
  return typeof value === 'string' && HEX_RE.test(value)
}

function isValidElementScale(scale, element) {
  if (!scale || typeof scale !== 'object') return false
  if (scale.version !== 2) return false
  if (!MODES.includes(scale.mode)) return false
  if (!INTERPOLATIONS.includes(scale.interpolation)) return false
  if (!isHex(scale.noDataColor)) return false
  if (!Array.isArray(scale.stops) || scale.stops.length < 2 || scale.stops.length > 20) return false
  let prev = -Infinity
  const bounds = element?.bounds
  for (const stop of scale.stops) {
    if (!stop || typeof stop !== 'object') return false
    const value = Number(stop.value)
    if (!Number.isFinite(value) || value <= prev) return false
    if (!isHex(stop.color)) return false
    if (Array.isArray(bounds) && (value < bounds[0] || value > bounds[1])) return false
    prev = value
  }
  return true
}

/** 返回错误文案；合法返回 null */
export function validateScale(scale, element) {
  if (!scale || typeof scale !== 'object') return '色卡配置格式不正确'
  if (scale.version !== 2) return '色卡配置版本必须为 2'
  if (!MODES.includes(scale.mode)) return '温区方式只能是固定分级或自动伸缩'
  if (!INTERPOLATIONS.includes(scale.interpolation)) return '插值方式只能是连续或分段'
  if (!isHex(scale.noDataColor)) return '无数据颜色必须是 #rrggbb 格式'
  if (!Array.isArray(scale.stops) || scale.stops.length < 2) return '至少需要 2 个色阶'
  if (scale.stops.length > 20) return '色阶数量最多 20 个'
  let prev = -Infinity
  const bounds = element?.bounds
  for (let i = 0; i < scale.stops.length; i++) {
    const stop = scale.stops[i]
    if (!stop || typeof stop !== 'object') return `第 ${i + 1} 个色阶格式不正确`
    const value = Number(stop.value)
    if (stop.value === '' || stop.value === null || !Number.isFinite(value)) {
      return `第 ${i + 1} 个色阶的数值必须是数字`
    }
    if (!isHex(stop.color)) return `第 ${i + 1} 个色阶的颜色必须是 #rrggbb 格式`
    if (Array.isArray(bounds) && (value < bounds[0] || value > bounds[1])) {
      return `${element?.label || '该要素'}的色阶数值需在 ${bounds[0]}~${bounds[1]} ${element?.unit || ''} 之间`
    }
    if (value <= prev) return '色阶数值必须严格递增，不能重复'
    prev = value
  }
  return null
}

/** 把任意输入收敛成合法配置；无法修复时回退该要素的默认色卡 */
export function normalizeScale(input, element) {
  const fallback = element?.defaultScale ? clone(element.defaultScale) : null
  if (!input || typeof input !== 'object') {
    if (fallback) return fallback
    throw new Error('缺少默认色卡')
  }
  const stops = Array.isArray(input.stops)
    ? input.stops.map((s) => ({ value: Number(s?.value), color: String(s?.color || '') }))
    : fallback?.stops
  const scale = {
    version: 2,
    mode: MODES.includes(input.mode) ? input.mode : fallback?.mode || 'fixed',
    stops: stops ? clone(stops) : [],
    interpolation: INTERPOLATIONS.includes(input.interpolation)
      ? input.interpolation
      : fallback?.interpolation || 'linear',
    noDataColor: isHex(input.noDataColor) ? input.noDataColor : fallback?.noDataColor || '#5b7a92'
  }
  if (isValidElementScale(scale, element)) return scale
  if (fallback && isValidElementScale(fallback, element)) return fallback
  throw new Error('色卡配置不合法，且缺少可用的默认色卡')
}

export function cloneScale(scale) {
  return clone(scale)
}

/**
 * 计算当前要素的着色区间。
 *  - fixed：直接取首尾色阶的 value；
 *  - adaptive：取有限数值的 min~max，跨度不足 minSpan 时以中心展开。
 */
export function resolveDomain(values, scale, element) {
  const stops = scale.stops
  const stopMin = Number(stops[0].value)
  const stopMax = Number(stops[stops.length - 1].value)
  const fallback = () => ({ min: stopMin, max: stopMax, span: stopMax - stopMin })
  if (scale.mode !== 'adaptive') return fallback()

  const finite = (Array.isArray(values) ? values : []).map(numberOf).filter(Number.isFinite)
  if (!finite.length) return fallback()

  let min = Math.min(...finite)
  let max = Math.max(...finite)
  const minSpan = Number(element?.minSpan) > 0 ? Number(element.minSpan) : 0.4
  if (max - min < minSpan) {
    const center = (min + max) / 2
    min = center - minSpan / 2
    max = center + minSpan / 2
  }
  return { min, max, span: max - min }
}

function hexToRgb(hex) {
  return [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16))
}

function mixHex(a, b, k) {
  const pa = hexToRgb(a)
  const pb = hexToRgb(b)
  return (
    '#' +
    pa
      .map((v, i) => Math.round(v + (pb[i] - v) * k).toString(16).padStart(2, '0'))
      .join('')
  )
}

/**
 * 单个数值 → 颜色。缺失/非有限数返回 noDataColor。
 * adaptive 模式下先把数据区间映射到首尾色阶跨度，再按色阶插值。
 */
export function colorAt(value, scale, domain) {
  if (!scale || !Array.isArray(scale.stops) || !scale.stops.length) return '#5b7a92'
  const n = numberOf(value)
  if (!Number.isFinite(n)) return scale.noDataColor

  const stops = scale.stops
  const stopMin = Number(stops[0].value)
  const stopMax = Number(stops[stops.length - 1].value)
  if (!(stopMax > stopMin)) return stops[0].color

  let coordinate = n
  if (scale.mode === 'adaptive') {
    const min = Number(domain?.min)
    const max = Number(domain?.max)
    const span = Number.isFinite(min) && Number.isFinite(max) ? max - min : 0
    const p = span > 0 ? Math.min(1, Math.max(0, (n - min) / span)) : 0.5
    coordinate = stopMin + p * (stopMax - stopMin)
  }
  coordinate = Math.min(stopMax, Math.max(stopMin, coordinate))

  if (scale.interpolation === 'step') {
    let color = stops[0].color
    for (const stop of stops) {
      if (coordinate >= Number(stop.value)) color = stop.color
      else break
    }
    return color
  }

  for (let i = 0; i < stops.length - 1; i++) {
    const a = stops[i]
    const b = stops[i + 1]
    const v0 = Number(a.value)
    const v1 = Number(b.value)
    if (coordinate <= v1) {
      if (coordinate <= v0) return a.color
      return mixHex(a.color, b.color, (coordinate - v0) / (v1 - v0))
    }
  }
  return stops[stops.length - 1].color
}

const pct = (v) => `${Number(v.toFixed(3))}%`

/** 供图例/预览条使用的 CSS 渐变；色标按色阶在模板跨度中的位置摆放 */
export function gradientCss(scale) {
  const stops = scale?.stops || []
  if (!stops.length) return 'transparent'
  if (stops.length === 1) return stops[0].color
  const min = Number(stops[0].value)
  const max = Number(stops[stops.length - 1].value)
  const span = max - min
  const pos = (stop) => ((Number(stop.value) - min) / span) * 100

  if (scale.interpolation === 'step') {
    const parts = []
    stops.forEach((stop, i) => {
      const start = pct(pos(stop))
      const end = i < stops.length - 1 ? pct(pos(stops[i + 1])) : '100%'
      parts.push(`${stop.color} ${start}`, `${stop.color} ${end}`)
    })
    return `linear-gradient(90deg, ${parts.join(', ')})`
  }
  return `linear-gradient(90deg, ${stops
    .map((stop) => `${stop.color} ${pct(pos(stop))}`)
    .join(', ')})`
}

/**
 * 图例刻度：返回 [{ value, percent }]。
 * fixed 直接显示色阶实际值；adaptive 显示换算到当前数据区间后的实际值。
 * 色阶过多时均匀抽样，保留首尾。
 */
export function legendTicks(scale, domain, maxTicks = 7) {
  const stops = scale?.stops || []
  if (!stops.length) return []
  const min = Number(stops[0].value)
  const max = Number(stops[stops.length - 1].value)
  const span = max - min || 1
  const all = stops.map((stop) => {
    const norm = (Number(stop.value) - min) / span
    const value =
      scale.mode === 'adaptive'
        ? Number(domain?.min ?? min) + norm * Number(domain?.span ?? span)
        : Number(stop.value)
    return { value, percent: norm * 100 }
  })
  if (all.length <= maxTicks) return all
  const picked = []
  for (let i = 0; i < maxTicks; i++) {
    picked.push(all[Math.round((i * (all.length - 1)) / (maxTicks - 1))])
  }
  return picked
}
