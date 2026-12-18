import test from 'node:test'
import assert from 'node:assert/strict'
import {
  colorAt,
  gradientCss,
  legendTicks,
  normalizeScale,
  resolveDomain,
  validateScale
} from '../src/utils/colorScale.js'
import {
  ELEMENTS,
  defaultScaleFor,
  formatElementValue,
  readElementValue
} from '../src/config/elements.js'

const tempElement = ELEMENTS.find((e) => e.key === 'temperature')

test('全部内置要素默认色卡都能通过校验', () => {
  ELEMENTS.forEach((el) => {
    assert.equal(validateScale(defaultScaleFor(el), el), null, el.key)
  })
})

test('固定模式：端点与越界夹取', () => {
  const scale = defaultScaleFor(tempElement)
  const domain = resolveDomain([], scale, tempElement)
  assert.deepEqual(domain, { min: -20, max: 40, span: 60 })
  assert.equal(colorAt(-20, scale, domain), '#1e3a8a')
  assert.equal(colorAt(-100, scale, domain), '#1e3a8a')
  assert.equal(colorAt(40, scale, domain), '#dc2626')
  assert.equal(colorAt(100, scale, domain), '#dc2626')
})

test('固定模式：线性插值取相邻色阶中点', () => {
  const scale = defaultScaleFor(tempElement)
  const domain = resolveDomain([], scale, tempElement)
  assert.equal(colorAt(0, scale, domain), '#0e9aa7')
  assert.equal(colorAt(10, scale, domain), '#2fa05f')
  assert.equal(colorAt(5, scale, domain), '#1f9d83')
})

test('分段模式：按色阶硬切', () => {
  const scale = { ...defaultScaleFor(tempElement), interpolation: 'step' }
  const domain = resolveDomain([], scale, tempElement)
  assert.equal(colorAt(9.99, scale, domain), '#0e9aa7')
  assert.equal(colorAt(10, scale, domain), '#2fa05f')
  assert.equal(colorAt(-15, scale, domain), '#1e3a8a')
  const css = gradientCss(scale)
  assert.ok(css.includes('#0e9aa7 33.333%'))
})

test('缺失值返回无数据色', () => {
  const scale = defaultScaleFor(tempElement)
  const domain = resolveDomain([], scale, tempElement)
  assert.equal(colorAt(Number.NaN, scale, domain), '#5b7a92')
  assert.equal(colorAt(null, scale, domain), '#5b7a92')
})

test('自适应模式：全等值围绕中心扩到最小跨度', () => {
  const scale = { ...defaultScaleFor(tempElement), mode: 'adaptive' }
  const domain = resolveDomain([0, 0, 0], scale, tempElement)
  assert.equal(domain.span.toFixed(6), '0.400000')
  assert.equal(domain.min.toFixed(6), '-0.200000')
  assert.equal(domain.max.toFixed(6), '0.200000')
  const noValues = resolveDomain([], scale, tempElement)
  assert.equal(noValues.min, -20)
  assert.equal(noValues.max, 40)
})

test('自适应模式：色卡模板映射到当前数据区间', () => {
  const scale = {
    ...defaultScaleFor(tempElement),
    mode: 'adaptive',
    stops: [
      { value: -2, color: '#1e3a8a' },
      { value: 0, color: '#0e9aa7' },
      { value: 1, color: '#2fa05f' },
      { value: 2, color: '#dd8a1c' }
    ]
  }
  const domain = resolveDomain([0, 10], scale, tempElement)
  assert.deepEqual(domain, { min: 0, max: 10, span: 10 })
  assert.equal(colorAt(0, scale, domain), '#1e3a8a')
  assert.equal(colorAt(5, scale, domain), '#0e9aa7')
  assert.equal(colorAt(10, scale, domain), '#dd8a1c')
  const ticks = legendTicks(scale, domain, 7)
  assert.equal(ticks[0].percent, 0)
  assert.equal(ticks[0].value, 0)
  assert.equal(ticks.at(-1).percent, 100)
  assert.equal(ticks.at(-1).value, 10)
})

test('图例刻度：固定模式显示实际要素值', () => {
  const scale = defaultScaleFor(tempElement)
  const domain = resolveDomain([], scale, tempElement)
  const ticks = legendTicks(scale, domain, 7)
  assert.deepEqual(
    ticks.map((t) => t.value),
    [-20, -10, 0, 10, 20, 30, 40]
  )
  assert.equal(ticks[0].percent, 0)
  assert.equal(ticks.at(-1).percent, 100)
})

test('校验：非法配置被拒绝', () => {
  const scale = defaultScaleFor(tempElement)
  assert.match(validateScale({ ...scale, version: 1 }, tempElement), /版本/)
  assert.match(validateScale({ ...scale, mode: 'auto' }, tempElement), /温区方式/)
  assert.match(validateScale({ ...scale, stops: scale.stops.slice(0, 1) }, tempElement), /至少/)
  assert.match(
    validateScale(
      { ...scale, stops: [{ value: 0, color: '#ffffff' }, { value: 0, color: '#000000' }] },
      tempElement
    ),
    /递增/
  )
  assert.match(
    validateScale(
      { ...scale, stops: [{ value: -20, color: 'red' }, { value: 0, color: '#000000' }] },
      tempElement
    ),
    /颜色/
  )
  assert.match(
    validateScale(
      { ...scale, stops: [{ value: -100, color: '#ffffff' }, { value: 0, color: '#000000' }] },
      tempElement
    ),
    /之间/
  )
  assert.equal(validateScale(scale, tempElement), null)
})

test('非法输入回退默认色卡', () => {
  const el = ELEMENTS.find((e) => e.key === 'humidity')
  const normalized = normalizeScale({ version: 2, stops: [] }, el)
  assert.deepEqual(normalized, defaultScaleFor(el))
})

test('要素取值：实况字段与预报字段', () => {
  const station = { code: '130102', t: 1.2, at: -2.5, h: 68, w: 10.4, p: 1012.3, pr: 0.4 }
  const forecast = { '130102': { hi: 5.6, pp: 30 } }
  const temp = ELEMENTS.find((e) => e.key === 'temperature')
  const precipProb = ELEMENTS.find((e) => e.key === 'precipProb')
  assert.equal(readElementValue(station, temp, 'observed', forecast), 1.2)
  assert.equal(readElementValue(station, temp, 'forecast', forecast), 5.6)
  assert.equal(Number.isNaN(readElementValue(station, precipProb, 'observed', forecast)), true)
  assert.equal(readElementValue(station, precipProb, 'forecast', forecast), 30)
  assert.equal(formatElementValue(1.2, temp), '+1.2 ℃')
  assert.equal(formatElementValue(1.2, temp, false), '+1.2')
})
