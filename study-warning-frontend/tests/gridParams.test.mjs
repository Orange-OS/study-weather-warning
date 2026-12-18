import test from 'node:test'
import assert from 'node:assert/strict'
import { GRID_PARAMS, gridDomain, gridPalette } from '../src/config/gridParams.js'
import { colorAt, legendTicks } from '../src/utils/colorScale.js'
import { sampleBilinear } from '../src/utils/gridSampling.js'

test('网格要素表覆盖接口常用场，未知要素返回空', () => {
  assert.equal(gridPalette('2t').unit, '℃')
  assert.equal(gridPalette('tp').unit, 'mm')
  assert.equal(gridPalette('unknown'), null)
  assert.ok(Object.keys(GRID_PARAMS).includes('10fg6'))
})

test('自适应色域在温差很小时仍按最小跨度展开', () => {
  const palette = gridPalette('2t')
  const domain = gridDomain(palette, [-1.2, -1.0, null])
  assert.ok(Math.abs(domain.min - -2.1) < 1e-9)
  assert.ok(Math.abs(domain.max - -0.1) < 1e-9)
  const ticks = legendTicks(palette.scale, domain, 7)
  assert.ok(Math.abs(ticks[0].value - -2.1) < 1e-9)
  assert.ok(Math.abs(ticks[ticks.length - 1].value - -0.1) < 1e-9)
  assert.notEqual(colorAt(-2.1, palette.scale, domain), colorAt(-0.1, palette.scale, domain))
})

test('降水固定从 0 起，色阶不随场次最大值拉伸', () => {
  const palette = gridPalette('tp')
  const a = gridDomain(palette, [0, 0.2, 0.5])
  const b = gridDomain(palette, [0, 5, 20])
  assert.deepEqual(a, b)
  assert.equal(a.min, 0)
})

test('网格插值行 0 为最南、列 0 为最西', () => {
  const values = [1, 2, 3, 4]
  assert.equal(sampleBilinear(values, 2, 2, 0, 0), 1)
  assert.equal(sampleBilinear(values, 2, 2, 0, 1), 3)
  assert.equal(sampleBilinear(values, 2, 2, 0.5, 0.5), 2.5)
  assert.equal(sampleBilinear(values, 2, 2, 1, 1), 4)
})

test('任一角点缺测时不用邻格补值', () => {
  const values = [1, null, 3, 4]
  assert.equal(sampleBilinear(values, 2, 2, 0.5, 0.5), null)
  assert.equal(sampleBilinear(values, 2, 2, 1, 1), 4)
})
