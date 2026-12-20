import { computed, reactive } from 'vue'
import { loadSnapshot } from '../api/weather'

/**
 * 气象监测后台「工作台」的数据来源。
 *
 * 后端目前只提供实况 / 预报 / 网格只读接口，因此：
 *  - 在线站点、今日接入量、站点状态、顶部天气取 /api/weather/current；
 *  - 生效预警、任务、公告暂无接口，使用与设计稿一致的演示数据；
 *  - 接口不可用时整体回退到演示快照，保证页面始终可展示。
 *
 * 布局与工作台共用同一份快照，模块级状态保证一次加载、跨路由复用。
 */

const TOTAL_FALLBACK = 22
const CURRENT_ROWS_FALLBACK = 800

/** 工作台默认优先展示的 5 个站点，顺序与设计稿一致 */
const FEATURED_CODES = ['130123', '130109', '130121', '130127', '130133']

/** 接口不可用时的站点列表（共 22 个站点，这里只列出需要展示的前 5 个） */
const FALLBACK_ROWS = [
  { code: '130123', name: '正定县', title: '石家庄国家站', sub: '正定 · 国家级', online: true, temp: '-3.2°C', wind: '2.6m/s' },
  { code: '130109', name: '藁城区', title: '藁城区站', sub: '藁城 · 区域站', online: true, temp: '-2.8°C', wind: '2.1m/s' },
  { code: '130121', name: '井陉县', title: '井陉站', sub: '井陉 · 区域站', online: true, temp: '-5.1°C', wind: '3.4m/s' },
  { code: '130127', name: '高邑县', title: '高邑站', sub: '高邑 · 区域站', online: true, temp: '-2.5°C', wind: '1.9m/s' },
  { code: '130133', name: '赵县', title: '赵县站', sub: '赵县 · 区域站', online: true, temp: '-3.0°C', wind: '2.3m/s' }
]

const FALLBACK_WEATHER = {
  city: '石家庄',
  text: '晴',
  temp: -3,
  humidity: 28,
  windSpeed: '2.6',
  windDir: '东北风'
}

const WIND8 = ['北风', '东北风', '东风', '东南风', '南风', '西南风', '西风', '西北风']

export function windDirText(deg) {
  if (deg === null || deg === undefined || deg === '') return '--'
  const value = Number(deg)
  if (!Number.isFinite(value)) return String(deg)
  return WIND8[((Math.round(value / 45) % 8) + 8) % 8]
}

/** 去掉行政区划后缀用于次级文案：「藁城区」→「藁城」；「赵县」这种两字名保留 */
function shortName(name = '') {
  return name.length > 2 ? name.replace(/[区县市]$/, '') : name
}

const state = reactive({
  snapshot: null,
  loading: false,
  loaded: false
})

/** 加载工作台快照：只请求一次；loadSnapshot 内部已兜底失败返回 null */
export function ensureWorkbenchData() {
  if (state.loading || state.loaded) return Promise.resolve()
  state.loading = true
  return loadSnapshot()
    .then((snapshot) => {
      state.snapshot = snapshot
    })
    .finally(() => {
      state.loading = false
      state.loaded = true
    })
}

export function useWorkbenchData() {
  const liveStations = computed(() => {
    const list = state.snapshot?.stations
    return Array.isArray(list) && list.length ? list : []
  })

  /** 接口实时站点；没有快照时回退演示站点 */
  const stations = computed(() => {
    if (!liveStations.value.length) return FALLBACK_ROWS
    return [...liveStations.value]
      .sort((a, b) => {
        const ai = FEATURED_CODES.indexOf(a.code)
        const bi = FEATURED_CODES.indexOf(b.code)
        if (ai !== -1 || bi !== -1) return (ai === -1 ? 99 : ai) - (bi === -1 ? 99 : bi)
        return String(a.code).localeCompare(String(b.code))
      })
      .map((station) => {
        const isNational = station.code === '130123'
        const short = shortName(station.name)
        return {
          code: station.code,
          name: station.name,
          title: isNational ? '石家庄国家站' : `${station.name}站`,
          sub: `${short} · ${isNational ? '国家级' : '区域站'}`,
          online: Number.isFinite(station.t),
          temp: Number.isFinite(station.t) ? `${station.t.toFixed(1)}°C` : '--',
          wind: Number.isFinite(station.w) ? `${station.w.toFixed(1)}m/s` : '--'
        }
      })
  })

  const stationRows = computed(() => stations.value.slice(0, 5))

  const totalCount = computed(() => liveStations.value.length || TOTAL_FALLBACK)
  const onlineCount = computed(
    () => liveStations.value.filter((station) => Number.isFinite(station.t)).length || (liveStations.value.length ? 0 : TOTAL_FALLBACK)
  )
  const allOnline = computed(() => onlineCount.value === totalCount.value)

  const currentRows = computed(() => state.snapshot?.meta?.currentRows || CURRENT_ROWS_FALLBACK)

  /** 顶栏天气：取正定（石家庄国家站）实况，缺失时回退演示值 */
  const weather = computed(() => {
    const primary =
      liveStations.value.find((station) => station.code === '130123') || liveStations.value[0]
    if (!primary) return FALLBACK_WEATHER
    return {
      city: '石家庄',
      text: primary.wx || FALLBACK_WEATHER.text,
      temp: Number.isFinite(primary.t) ? primary.t : FALLBACK_WEATHER.temp,
      humidity: primary.h ?? FALLBACK_WEATHER.humidity,
      windSpeed: Number.isFinite(primary.w) ? primary.w.toFixed(1) : FALLBACK_WEATHER.windSpeed,
      windDir: windDirText(primary.wd)
    }
  })

  /** 搜索用的站点名：接口实时 + 演示回退 */
  const searchStations = computed(() => {
    if (!liveStations.value.length) {
      return FALLBACK_ROWS.map((row) => ({ code: row.code, label: row.title, sub: row.sub }))
    }
    return stations.value.map((station) => ({
      code: station.code,
      label: station.title,
      sub: station.name
    }))
  })

  return {
    state,
    stations,
    stationRows,
    totalCount,
    onlineCount,
    allOnline,
    currentRows,
    weather,
    searchStations
  }
}
