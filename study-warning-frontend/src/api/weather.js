/**
 * 后端接口封装。VITE_API_BASE 为空时走同源（开发环境由 vite proxy 转发到 192.168.1.8:8081）。
 * 任何一个接口失败都会让 loadSnapshot 返回 null，由调用方回退到快照数据。
 */
const BASE = (import.meta.env.VITE_API_BASE || '').replace(/\/$/, '')
// limit=800 时响应约 170KB，冷启动/弱网下 4 秒容易超时，放宽到 12 秒
const TIMEOUT = 12000

const url = (path) => `${BASE}${path}`

async function getJSON(path) {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), TIMEOUT)
  try {
    const res = await fetch(url(path), { signal: controller.signal })
    if (!res.ok) throw new Error(`${path} → HTTP ${res.status}`)
    return await res.json()
  } finally {
    clearTimeout(timer)
  }
}

const stripCity = (name = '') => name.replace(/^石家庄市/, '')

/** 角度 → 中文风向 */
export function degToDir(deg) {
  if (deg === null || deg === undefined) return '--'
  const dirs = ['N', 'NNE', 'NE', 'ENE', 'E', 'ESE', 'SE', 'SSE', 'S', 'SSW', 'SW', 'WSW', 'W', 'WNW', 'NW', 'NNW']
  return dirs[Math.round(Number(deg) / 22.5) % 16]
}

const toStation = (row) => ({
  code: row.locationCode,
  name: stripCity(row.locationName),
  lat: Number(row.latitude),
  lon: Number(row.longitude),
  t: Number(row.temperature),
  at: Number(row.apparentTemp),
  h: row.humidity,
  w: Number(row.windSpeed),
  wd: row.windDir,
  p: Number(row.pressure),
  wx: row.weatherText,
  minor: ['130102', '130104', '130105', '130108'].includes(row.locationCode)
})

const toForecast = (row, index) => ({
  date: String(row.forecastDate).slice(5),
  week: index === 0 ? '今天' : ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][new Date(row.forecastDate).getDay()],
  hi: Number(row.tempMax),
  lo: Number(row.tempMin),
  wx: row.weatherText,
  pp: row.precipProb ?? 0,
  sunrise: row.sunrise,
  sunset: row.sunset
})

/**
 * 全区县逐日预报按日期归拢：{ '12-16': { '130102': { hi, lo, pp, wx }, ... }, ... }
 * 地图「预报」模式按选中日期的各区县最高温着色，需要一次拿到 22 个点位的数据，
 * 单站接口（loadDaily）只够双击弹窗用。
 */
function buildDistrictDaily(rows) {
  const out = {}
  ;(Array.isArray(rows) ? rows : []).forEach((row) => {
    const code = row.locationCode
    if (!code) return
    const date = String(row.forecastDate).slice(5)
    if (!out[date]) out[date] = {}
    out[date][code] = {
      hi: Number(row.tempMax),
      lo: Number(row.tempMin),
      pp: row.precipProb ?? 0,
      wx: row.weatherText
    }
  })
  return out
}

/** 逐档聚合：按 dataTime 分组算全市均值 */
function buildSeries(rows) {
  const buckets = new Map()
  rows.forEach((row) => {
    const key = row.dataTime
    if (!buckets.has(key)) buckets.set(key, [])
    buckets.get(key).push(Number(row.temperature))
  })
  return [...buckets.entries()]
    .sort((a, b) => (a[0] < b[0] ? -1 : 1))
    .map(([time, list]) => ({
      tm: String(time).slice(11, 16),
      avg: Number((list.reduce((s, v) => s + v, 0) / list.length).toFixed(2)),
      max: Math.max(...list),
      min: Math.min(...list)
    }))
}

/**
 * 拉取一次完整快照。成功返回 { stations, forecast, series, meta }，失败返回 null。
 */
export async function loadSnapshot(forecastCode = '130102') {
  try {
    const [currents, dailies, allDailies] = await Promise.all([
      // 一次多拿几档：22 个点位 × 36 档 ≈ 800 条（整点档，约覆盖最近 36 小时），够「区县实况」按时间回看
      getJSON('/api/weather/current?limit=800'),
      getJSON(`/api/weather/daily?locationCode=${forecastCode}`),
      // 不带 locationCode = 全部点位的逐日预报，供地图「预报」模式着色；失败不影响实况主链路
      getJSON('/api/weather/daily').catch(() => [])
    ])
    if (!Array.isArray(currents) || currents.length === 0) return null

    // 按观测档位分组：最新一档给地图/KPI，历史档位给「区县实况」的时间选择
    const byTime = new Map()
    currents.forEach((row) => {
      const t = row.dataTime
      if (!byTime.has(t)) byTime.set(t, [])
      byTime.get(t).push(toStation(row))
    })
    const times = [...byTime.keys()].sort().reverse()
    const latestTime = times[0]
    const latest = byTime.get(latestTime)
    // 保留更多档位：时间轴要铺开 12 档，趋势图自己再取最近 8 档
    const series = buildSeries(currents).slice(-24)

    const stations = latest
    const forecast = (Array.isArray(dailies) ? dailies : []).slice(0, 7).map(toForecast)
    const districtDaily = buildDistrictDaily(allDailies)

    // 实况整点抓，下一轮就是下一个整点
    const nextHour = new Date()
    nextHour.setMinutes(0, 0, 0)
    nextHour.setHours(nextHour.getHours() + 1)
    const nextRun = `${String(nextHour.getHours()).padStart(2, '0')}:00`

    const lastSlot = series[series.length - 1]
    return {
      stations,
      stationsByTime: Object.fromEntries(byTime),
      times,
      forecast,
      districtDaily,
      series,
      meta: {
        live: true,
        updatedAt: String(latestTime).replace('T', ' ').slice(0, 16),
        observedTime: latestTime,
        nextRun,
        source: 'Open-Meteo',
        database: 'weather_warning',
        currentRows: currents.length,
        dailyRows: dailies.length,
        slots: series.length,
        lastCurrentRun: String(latestTime).slice(11, 16),
        lastForecastRun: '—',
        failCount: 0,
        avg: lastSlot?.avg ?? null
      }
    }
  } catch (err) {
    console.warn('[weather] 接口不可用，回退快照数据：', err?.message || err)
    return null
  }
}

/** 单个区县的 7 天预报（双击区县时按需拉取） */
export async function loadDaily(locationCode) {
  try {
    const rows = await getJSON(`/api/weather/daily?locationCode=${locationCode}`)
    if (!Array.isArray(rows)) return []
    return rows.slice(0, 7).map(toForecast)
  } catch (err) {
    console.warn('[weather] 预报接口失败：', err?.message || err)
    return null
  }
}

/* ── 网格文件（ECMWF GRIB2）三级联动：数据源 → 起报 → 时效 ─────────── */

/** 启用的网格数据源 */
export async function loadGridSources() {
  try {
    const rows = await getJSON('/api/weather/grid/sources')
    return Array.isArray(rows) ? rows : []
  } catch (err) {
    console.warn('[grid] 数据源接口失败：', err?.message || err)
    return []
  }
}

/** 某数据源下已就绪（READY）的起报，按时间倒序 */
export async function loadGridFiles(sourceCode) {
  if (!sourceCode) return []
  try {
    const rows = await getJSON(`/api/weather/grid/files?sourceCode=${encodeURIComponent(sourceCode)}`)
    return Array.isArray(rows) ? rows : []
  } catch (err) {
    console.warn('[grid] 文件台账接口失败：', err?.message || err)
    return []
  }
}

/** 某个网格文件包含的预报时效档位 [{ step, validTime }] */
export async function loadGridSteps(fileId) {
  if (!fileId) return []
  try {
    const rows = await getJSON(`/api/weather/grid/steps?fileId=${fileId}`)
    return Array.isArray(rows) ? rows : []
  } catch (err) {
    console.warn('[grid] 时效接口失败：', err?.message || err)
    return []
  }
}
