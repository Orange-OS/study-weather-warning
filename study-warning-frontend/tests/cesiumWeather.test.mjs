import test from 'node:test'
import assert from 'node:assert/strict'
import { buildWeatherLayer } from '../src/cesium/weatherLayer.js'

const NO_DATA = '#5b7a92'

function station(overrides = {}) {
  return {
    code: '130102',
    name: '长安区',
    lon: 114.548151,
    lat: 38.047501,
    t: 0.6,
    wx: '阴',
    ...overrides
  }
}

test('有效站点生成区县颜色、点位标签和气温图例', () => {
  const layer = buildWeatherLayer([
    station(),
    station({ code: '130104', name: '桥西区', lon: 114.462931, lat: 38.028383, t: -20 })
  ])

  assert.equal(layer.districts.length, 2)
  assert.equal(layer.stations.length, 2)

  const cold = layer.districts.find((row) => row.code === '130104')
  const warm = layer.districts.find((row) => row.code === '130102')
  assert.equal(cold.color, '#1e3a8a')
  assert.notEqual(warm.color, NO_DATA)
  assert.equal(warm.color, layer.stations.find((row) => row.code === '130102').color)

  const marker = layer.stations.find((row) => row.code === '130102')
  assert.equal(marker.label, '+0.6 ℃')
  assert.equal(marker.weather, '阴')
  assert.equal(layer.legend.min, '-20.0 ℃')
  assert.equal(layer.legend.max, '+40.0 ℃')
  assert.equal(layer.legend.noDataColor, NO_DATA)
  assert.match(layer.legend.gradient, /^linear-gradient/)
})

test('重复代码只保留第一条站点', () => {
  const layer = buildWeatherLayer([
    station({ name: '第一条', t: 5 }),
    station({ name: '重复条目', t: 30 })
  ])

  assert.equal(layer.districts.length, 1)
  assert.equal(layer.stations.length, 1)
  assert.equal(layer.stations[0].name, '第一条')
  assert.equal(layer.stations[0].temperature, 5)
})

test('非法坐标不生成点位，但区县仍可按有效温度着色', () => {
  const layer = buildWeatherLayer([
    station({ code: '130102', lon: 200 }),
    station({ code: '130104', name: '桥西区', lat: Number.NaN })
  ])

  assert.equal(layer.districts.length, 2)
  assert.equal(layer.stations.length, 0)
  assert.ok(layer.districts.every((row) => row.color !== NO_DATA))
})

test('缺测温度使用无数据颜色与占位标签', () => {
  const layer = buildWeatherLayer([station({ t: null }), station({ code: '130104', t: undefined })])

  assert.equal(layer.stations.length, 2)
  assert.equal(layer.stations[0].label, '--')
  assert.equal(layer.stations[0].color, NO_DATA)
  assert.ok(layer.districts.every((row) => row.color === NO_DATA))
  assert.equal(layer.legend.min, '-20.0 ℃')
  assert.equal(layer.legend.max, '+40.0 ℃')
})

test('空输入返回空图层和完整图例', () => {
  const layer = buildWeatherLayer([])

  assert.deepEqual(layer.districts, [])
  assert.deepEqual(layer.stations, [])
  assert.equal(layer.legend.noDataColor, NO_DATA)
  assert.ok(layer.legend.ticks.length >= 2)
})
