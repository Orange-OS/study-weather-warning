/**
 * 把实况快照转成 Cesium 页面直接使用的图层数据。
 *
 * 这里不依赖 Cesium，坐标校验、缺测处理和色卡计算都可以在 Node 里测试。
 */
import { defaultScaleFor, formatElementValue, readElementValue, resolveElement } from '../config/elements.js'
import { colorAt, gradientCss, legendTicks, resolveDomain } from '../utils/colorScale.js'

const TEMPERATURE = resolveElement('temperature')

function validCoordinate(lon, lat) {
  return (
    Number.isFinite(lon) &&
    Number.isFinite(lat) &&
    lon >= -180 &&
    lon <= 180 &&
    lat >= -90 &&
    lat <= 90
  )
}

function normalizeStations(stations) {
  const seen = new Set()
  const out = []
  ;(Array.isArray(stations) ? stations : []).forEach((row) => {
    const code = String(row?.code ?? '').trim()
    if (!code || seen.has(code)) return
    seen.add(code)

    const lon = Number(row.lon)
    const lat = Number(row.lat)
    const temperature = readElementValue(row, TEMPERATURE, 'observed')
    out.push({
      code,
      name: String(row.name || code),
      lon: validCoordinate(lon, lat) ? lon : NaN,
      lat: validCoordinate(lon, lat) ? lat : NaN,
      temperature,
      weather: String(row.wx || '')
    })
  })
  return out
}

/**
 * @param {Array} stations 与 /api/weather/current 归一化后相同结构的站点
 * @param {object} [options]
 * @param {object} [options.scale] 气温色卡；页面固定使用气温默认色卡
 */
export function buildWeatherLayer(stations, options = {}) {
  const scale = options.scale || defaultScaleFor(TEMPERATURE)
  const rows = normalizeStations(stations)
  const domain = resolveDomain(
    rows.map((row) => row.temperature),
    scale,
    TEMPERATURE
  )

  const districts = rows.map((row) => ({
    code: row.code,
    name: row.name,
    temperature: row.temperature,
    color: colorAt(row.temperature, scale, domain)
  }))

  const markers = rows
    .filter((row) => Number.isFinite(row.lon) && Number.isFinite(row.lat))
    .map((row) => ({
      code: row.code,
      name: row.name,
      lon: row.lon,
      lat: row.lat,
      temperature: row.temperature,
      weather: row.weather,
      color: colorAt(row.temperature, scale, domain),
      label: formatElementValue(row.temperature, TEMPERATURE)
    }))

  return {
    districts,
    stations: markers,
    domain,
    legend: {
      min: formatElementValue(domain.min, TEMPERATURE),
      max: formatElementValue(domain.max, TEMPERATURE),
      ticks: legendTicks(scale, domain).map((tick) => ({
        value: formatElementValue(tick.value, TEMPERATURE, false),
        percent: tick.percent
      })),
      gradient: gradientCss(scale),
      noDataColor: scale.noDataColor
    }
  }
}
