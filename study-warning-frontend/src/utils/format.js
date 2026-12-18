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

/**
 * 后端返回的时间串（"2026-12-15T18:00:00"）→ "12-15 18:00"。
 * 网格台账的时间已经是北京时间（后端 GridTimes 统一口径），这里只做格式化，
 * 不再做时区换算——否则会和后端重复加 8 小时。
 */
export function bjHourLabel(value) {
  if (!value) return '--'
  const m = String(value).match(/^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})/)
  if (!m) return String(value)
  return `${m[2]}-${m[3]} ${m[4]}:${m[5]}`
}
