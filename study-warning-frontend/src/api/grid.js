/**
 * 后端格点场接口封装。与 weather.js 一样：失败返回 null，由调用方回退。
 */
const BASE = (import.meta.env.VITE_API_BASE || '').replace(/\/$/, '')
// 一场 0.05° 网格约 1148 个数字，响应 10KB 上下；给足 12 秒弱网兜底
const TIMEOUT = 12000

async function getJSON(path) {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), TIMEOUT)
  try {
    const res = await fetch(`${BASE}${path}`, { signal: controller.signal })
    if (!res.ok) throw new Error(`${path} → HTTP ${res.status}`)
    return await res.json()
  } finally {
    clearTimeout(timer)
  }
}

/**
 * 取某要素最新一场格点数据。
 * 成功返回 { variable, label, unit, dataTime, minLon, minLat, maxLon, maxLat, nx, ny, dx, dy, minValue, maxValue, avgValue, validCount, values[] }
 */
export async function loadGrid(variable = 'temperature_2m') {
  try {
    const data = await getJSON(`/api/weather/grid?variable=${encodeURIComponent(variable)}`)
    if (!data || !Array.isArray(data.values) || data.values.length === 0) return null
    return data
  } catch (err) {
    console.warn('[grid] 格点接口不可用：', err?.message || err)
    return null
  }
}

/**
 * 某要素最近可用时次（ISO 字符串数组，倒序）。
 */
export async function loadGridTimes(variable = 'temperature_2m', limit = 12) {
  try {
    const rows = await getJSON(
      `/api/weather/grid/times?variable=${encodeURIComponent(variable)}&limit=${limit}`
    )
    return Array.isArray(rows) ? rows : []
  } catch (err) {
    console.warn('[grid] 时次接口不可用：', err?.message || err)
    return []
  }
}

/**
 * 后端支持的格点要素清单（前端用本地 GRID_FIELDS 即可，这里留作校验/扩展）。
 */
export async function loadGridFields() {
  try {
    const rows = await getJSON('/api/weather/grid/fields')
    return Array.isArray(rows) ? rows : []
  } catch (err) {
    console.warn('[grid] 要素清单接口不可用：', err?.message || err)
    return []
  }
}
