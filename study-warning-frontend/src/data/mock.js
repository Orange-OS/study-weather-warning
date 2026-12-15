/**
 * 快照数据：2026-12-13 19:15 档，取自线上 weather_current / weather_daily。
 * 接口未连通时用这份数据兜底，保证大屏可视。
 */

export const META = {
  updatedAt: '2026-12-13 19:15',
  observedTime: '2026-12-13T19:15:00',
  nextRun: '20:00',
  currentCron: '0 0 * * * ?',
  forecastCron: '0 40 4,10,16,22 * * ?',
  source: 'Open-Meteo',
  database: 'weather_warning',
  currentRows: 168,
  dailyRows: 147,
  slots: 8,
  lastCurrentRun: '19:15:07',
  lastForecastRun: '18:23:00',
  failCount: 0
}

/** 22 个点位实况 */
export const STATIONS = [
  { code: '130102', name: '长安区',   lat: 38.047501, lon: 114.548151, t:  0.6, at: -3.4, h: 70, w:  9.2, wd:  28, p: 1038.6, wx: '阴',       minor: true },
  { code: '130104', name: '桥西区',   lat: 38.028383, lon: 114.462931, t:  0.7, at: -3.4, h: 70, w:  9.8, wd:  23, p: 1038.6, wx: '阴',       minor: true },
  { code: '130105', name: '新华区',   lat: 38.067142, lon: 114.465974, t:  0.7, at: -3.4, h: 70, w:  9.8, wd:  23, p: 1038.6, wx: '阴',       minor: true },
  { code: '130107', name: '井陉矿区', lat: 38.069748, lon: 114.058178, t: -1.8, at: -6.2, h: 75, w: 10.9, wd:  29, p: 1039.0, wx: '阴' },
  { code: '130108', name: '裕华区',   lat: 38.027696, lon: 114.533257, t:  1.0, at: -3.0, h: 69, w:  8.9, wd:  28, p: 1038.5, wx: '阴',       minor: true },
  { code: '130109', name: '藁城区',   lat: 38.033767, lon: 114.849647, t:  0.7, at: -3.8, h: 69, w: 12.1, wd:  35, p: 1038.4, wx: '多云' },
  { code: '130110', name: '鹿泉区',   lat: 38.093994, lon: 114.321023, t: -0.4, at: -4.6, h: 72, w: 10.5, wd:  24, p: 1038.8, wx: '阴' },
  { code: '130111', name: '栾城区',   lat: 37.886911, lon: 114.654281, t:  0.9, at: -3.6, h: 68, w: 12.2, wd:  29, p: 1038.3, wx: '阴' },
  { code: '130121', name: '井陉县',   lat: 38.033614, lon: 114.144488, t: -1.8, at: -6.2, h: 75, w: 10.9, wd:  29, p: 1039.0, wx: '阴' },
  { code: '130123', name: '正定县',   lat: 38.147835, lon: 114.569887, t:  0.3, at: -4.1, h: 69, w: 11.0, wd:  30, p: 1038.6, wx: '多云' },
  { code: '130125', name: '行唐县',   lat: 38.437422, lon: 114.552734, t: -0.3, at: -4.8, h: 62, w: 10.8, wd:  46, p: 1039.0, wx: '阴' },
  { code: '130126', name: '灵寿县',   lat: 38.306546, lon: 114.379460, t: -0.4, at: -4.8, h: 65, w: 10.4, wd:  39, p: 1039.0, wx: '阴' },
  { code: '130127', name: '高邑县',   lat: 37.605714, lon: 114.610699, t:  1.3, at: -3.5, h: 64, w: 13.7, wd:  17, p: 1037.9, wx: '阴' },
  { code: '130128', name: '深泽县',   lat: 38.184540, lon: 115.200207, t: -0.1, at: -4.5, h: 72, w: 12.1, wd:  38, p: 1038.4, wx: '多云' },
  { code: '130129', name: '赞皇县',   lat: 37.660199, lon: 114.387756, t:  1.1, at: -3.6, h: 65, w: 13.1, wd:  19, p: 1038.1, wx: '阴' },
  { code: '130130', name: '无极县',   lat: 38.176376, lon: 114.977845, t:  0.2, at: -4.2, h: 71, w: 11.0, wd:  35, p: 1038.5, wx: '晴间多云' },
  { code: '130131', name: '平山县',   lat: 38.259311, lon: 114.184144, t: -0.2, at: -4.3, h: 69, w:  9.0, wd:  35, p: 1039.1, wx: '阴' },
  { code: '130132', name: '元氏县',   lat: 37.762514, lon: 114.526180, t:  1.4, at: -3.4, h: 64, w: 13.8, wd:  26, p: 1038.1, wx: '阴' },
  { code: '130133', name: '赵县',     lat: 37.754341, lon: 114.775362, t:  1.4, at: -3.2, h: 67, w: 13.4, wd:  26, p: 1038.0, wx: '阴' },
  { code: '130183', name: '晋州市',   lat: 38.027478, lon: 115.044886, t:  0.6, at: -4.1, h: 71, w: 13.9, wd:  34, p: 1038.2, wx: '多云' },
  { code: '130184', name: '新乐市',   lat: 38.344768, lon: 114.685780, t: -0.6, at: -5.0, h: 67, w: 10.2, wd:  39, p: 1038.9, wx: '阴' },
  { code: '130181', name: '辛集市',   lat: 37.929040, lon: 115.217450, t:  0.4, at: -4.3, h: 72, w: 13.2, wd:  33, p: 1038.2, wx: '多云' }
]

/** 逐档全市统计（17:30 → 19:15，共 8 档） */
export const SERIES = [
  { tm: '17:30', avg: 1.09, max: 2.1, min: -0.7 },
  { tm: '17:45', avg: 0.98, max: 2.0, min: -0.9 },
  { tm: '18:00', avg: 0.87, max: 1.9, min: -1.0 },
  { tm: '18:15', avg: 0.75, max: 1.8, min: -1.2 },
  { tm: '18:30', avg: 0.65, max: 1.7, min: -1.4 },
  { tm: '18:45', avg: 0.54, max: 1.6, min: -1.5 },
  { tm: '19:00', avg: 0.40, max: 1.5, min: -1.7 },
  { tm: '19:15', avg: 0.25, max: 1.4, min: -1.8 }
]

/** 七日预报（长安区代表站 130102） */
export const FORECAST = [
  { date: '12-13', week: '今天', hi:  2.9, lo: -2.2, wx: '阴', pp:  0, sunrise: '07:28', sunset: '17:02' },
  { date: '12-14', week: '周一', hi: -1.0, lo: -5.1, wx: '阴', pp:  0, sunrise: '07:29', sunset: '17:02' },
  { date: '12-15', week: '周二', hi:  0.0, lo: -4.5, wx: '阴', pp:  2, sunrise: '07:30', sunset: '17:02' },
  { date: '12-16', week: '周三', hi:  0.8, lo: -3.2, wx: '阴', pp: 14, sunrise: '07:30', sunset: '17:03' },
  { date: '12-17', week: '周四', hi:  6.2, lo: -4.7, wx: '阴', pp:  0, sunrise: '07:31', sunset: '17:03' },
  { date: '12-18', week: '周五', hi:  1.4, lo: -3.9, wx: '阴', pp:  2, sunrise: '07:32', sunset: '17:03' },
  { date: '12-19', week: '周六', hi:  2.5, lo: -3.7, wx: '阴', pp:  0, sunrise: '07:32', sunset: '17:04' }
]

/**
 * 区县边界由 scripts/prepare-districts.mjs 从 DataV GeoAtlas 生成，
 * 输出到 public/data/shijiazhuang-districts.json，运行时异步加载（见 MapPanel.vue）。
 */
export const DISTRICTS_URL = './data/shijiazhuang-districts.json'
