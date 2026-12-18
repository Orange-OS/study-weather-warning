/**
 * 网格叠加要素注册表：色阶只作用于地图网格场，和站点要素的可编辑色卡分开。
 * 编码与后端 /api/weather/grid/field 的 param 一致（ECMWF GRIB 短名）。
 */
import { resolveDomain } from '../utils/colorScale.js'

const scale = (mode, stops, interpolation = 'linear') => ({
  version: 2,
  mode,
  stops: stops.map(([value, color]) => ({ value, color })),
  interpolation,
  noDataColor: '#5b7a92'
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

const WIND_STOPS = [
  [0, '#2fa05f'],
  [5, '#9bd03c'],
  [10, '#fbbf24'],
  [20, '#fb923c'],
  [30, '#dc2626'],
  [50, '#7f1d1d']
]

export const GRID_PARAMS = {
  '2t': {
    label: '2米气温',
    unit: '℃',
    decimals: 1,
    bounds: [-60, 60],
    minSpan: 2,
    scale: scale('adaptive', TEMPERATURE_STOPS)
  },
  '2d': {
    label: '2米露点',
    unit: '℃',
    decimals: 1,
    bounds: [-70, 40],
    minSpan: 2,
    scale: scale('adaptive', TEMPERATURE_STOPS)
  },
  mn2t6: {
    label: '6h最低温',
    unit: '℃',
    decimals: 1,
    bounds: [-70, 60],
    minSpan: 2,
    scale: scale('adaptive', TEMPERATURE_STOPS)
  },
  mx2t6: {
    label: '6h最高温',
    unit: '℃',
    decimals: 1,
    bounds: [-60, 60],
    minSpan: 2,
    scale: scale('adaptive', TEMPERATURE_STOPS)
  },
  tp: {
    label: '总降水',
    unit: 'mm',
    decimals: 1,
    bounds: [0, 500],
    minSpan: 1,
    scale: scale(
      'fixed',
      [
        [0, '#1e5aa8'],
        [0.1, '#0e9aa7'],
        [1, '#2fa05f'],
        [5, '#fbbf24'],
        [10, '#fb923c'],
        [25, '#dc2626'],
        [50, '#7f1d1d'],
        [100, '#c026d3']
      ],
      'step'
    )
  },
  tprate: {
    label: '降水率',
    unit: 'mm/h',
    decimals: 2,
    bounds: [0, 200],
    minSpan: 1,
    scale: scale(
      'fixed',
      [
        [0, '#1e5aa8'],
        [0.1, '#0e9aa7'],
        [0.5, '#2fa05f'],
        [1, '#fbbf24'],
        [2, '#fb923c'],
        [5, '#dc2626'],
        [10, '#7f1d1d'],
        [20, '#c026d3']
      ],
      'step'
    )
  },
  '10u': {
    label: '10米U风',
    unit: 'km/h',
    decimals: 1,
    bounds: [0, 200],
    minSpan: 6,
    scale: scale('adaptive', WIND_STOPS)
  },
  '10v': {
    label: '10米V风',
    unit: 'km/h',
    decimals: 1,
    bounds: [0, 200],
    minSpan: 6,
    scale: scale('adaptive', WIND_STOPS)
  },
  '10fg6': {
    label: '10米6h最大阵风',
    unit: 'km/h',
    decimals: 1,
    bounds: [0, 250],
    minSpan: 8,
    scale: scale('adaptive', WIND_STOPS)
  },
  msl: {
    label: '海平面气压',
    unit: 'hPa',
    decimals: 1,
    bounds: [800, 1100],
    minSpan: 8,
    scale: scale('adaptive', [
      [960, '#1e3a8a'],
      [980, '#2563eb'],
      [1000, '#0e9aa7'],
      [1010, '#e2e8f0'],
      [1020, '#fbbf24'],
      [1030, '#fb923c'],
      [1050, '#dc2626']
    ])
  },
  mucape: {
    label: '对流有效位能',
    unit: 'J/kg',
    decimals: 0,
    bounds: [0, 5000],
    minSpan: 500,
    scale: scale('adaptive', [
      [0, '#e2e8f0'],
      [250, '#7ee0c8'],
      [500, '#2fa05f'],
      [1000, '#fbbf24'],
      [1500, '#fb923c'],
      [2000, '#dc2626'],
      [3000, '#7f1d1d']
    ])
  }
}

export const GRID_PARAM_CODES = Object.keys(GRID_PARAMS)

export function gridPalette(code) {
  return GRID_PARAMS[code] || null
}

/** 网格场当前着色区间，图例与图层共用 */
export function gridDomain(palette, values) {
  return resolveDomain(values, palette.scale, palette)
}
