/**
 * 规则网格取值：fx 为列坐标（0 最西）、fy 为行坐标（0 最南）。
 * 四个邻点任一缺测就返回 null，避免用邻格补出虚假值。
 */
export function sampleBilinear(values, nx, ny, fx, fy) {
  if (!values || nx <= 0 || ny <= 0) return null
  const x = Math.min(nx - 1, Math.max(0, fx))
  const y = Math.min(ny - 1, Math.max(0, fy))
  const i0 = Math.floor(x)
  const j0 = Math.floor(y)
  const i1 = Math.min(nx - 1, i0 + 1)
  const j1 = Math.min(ny - 1, j0 + 1)
  const tx = x - i0
  const ty = y - j0
  const at = (i, j) => {
    const value = values[j * nx + i]
    return value === null || value === undefined ? NaN : Number(value)
  }
  const v00 = at(i0, j0)
  const v01 = at(i1, j0)
  const v10 = at(i0, j1)
  const v11 = at(i1, j1)
  if (![v00, v01, v10, v11].every(Number.isFinite)) return null
  return (v00 * (1 - tx) + v01 * tx) * (1 - ty) + (v10 * (1 - tx) + v11 * tx) * ty
}
