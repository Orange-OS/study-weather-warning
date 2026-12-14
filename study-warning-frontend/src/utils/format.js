/** 温度色阶插值：-2℃ 深蓝 → 0℃ 青 → 1℃ 青绿 → 2℃ 琥珀 → 3℃ 橙 */
const STOPS = [
  [-2, '#2f7fe0'],
  [0, '#22d3ee'],
  [1, '#7ee0c8'],
  [2, '#fbbf24'],
  [3, '#fb923c']
]

const lerp = (a, b, k) => a + (b - a) * k

const hex2rgb = (hex) => [
  parseInt(hex.slice(1, 3), 16),
  parseInt(hex.slice(3, 5), 16),
  parseInt(hex.slice(5, 7), 16)
]

const rgb2hex = (rgb) =>
  '#' + rgb.map((v) => Math.round(v).toString(16).padStart(2, '0')).join('')

export function tempColor(t) {
  if (t <= STOPS[0][0]) return STOPS[0][1]
  for (let i = 0; i < STOPS.length - 1; i++) {
    const [t0, c0] = STOPS[i]
    const [t1, c1] = STOPS[i + 1]
    if (t <= t1) {
      const k = (t - t0) / (t1 - t0)
      const a = hex2rgb(c0)
      const b = hex2rgb(c1)
      return rgb2hex([lerp(a[0], b[0], k), lerp(a[1], b[1], k), lerp(a[2], b[2], k)])
    }
  }
  return STOPS[STOPS.length - 1][1]
}

/** 带符号的温度文本：+0.7 / -1.8 */
export function signed(v, digits = 1) {
  const n = Number(v)
  if (Number.isNaN(n)) return '--'
  return `${n > 0 ? '+' : ''}${n.toFixed(digits)}`
}

/** 中文数字温度：−1.8（负号用 U+2212，等宽更整齐） */
export function minus(v, digits = 1) {
  const n = Number(v)
  if (Number.isNaN(n)) return '--'
  return n < 0 ? `−${Math.abs(n).toFixed(digits)}` : n.toFixed(digits)
}

export const mean = (list, key) =>
  list.reduce((sum, item) => sum + Number(item[key] || 0), 0) / Math.max(1, list.length)

export const round1 = (v) => Math.round(v * 10) / 10
