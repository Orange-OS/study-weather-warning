// 生成石家庄市区县边界数据：抓取 DataV GeoAtlas → 精简属性与坐标精度 → 径向距离简化 → public/data
// 用法: node scripts/prepare-districts.mjs
import { mkdir, writeFile } from 'node:fs/promises'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const SRC = 'https://geo.datav.aliyun.com/areas_v3/bound/130100_full.json'
// 输出到 build/ 而不是 src/：前端已改为消费 martin 矢量瓦片，这份 GeoJSON 只用于灌库
const OUT = resolve(dirname(fileURLToPath(import.meta.url)), '../build/districts/shijiazhuang-districts.geojson')

/** 径向距离简化：与上一个保留点距离不足 tol 的点丢弃（度，1e-3 ≈ 110m） */
function simplifyRing(ring, tol) {
  if (ring.length <= 4) return ring
  const out = [ring[0]]
  let last = ring[0]
  for (let i = 1; i < ring.length - 1; i++) {
    const p = ring[i]
    if (Math.hypot(p[0] - last[0], p[1] - last[1]) >= tol) {
      out.push(p)
      last = p
    }
  }
  out.push(ring[ring.length - 1])
  return out.length >= 4 ? out : ring
}

const round5 = (v) => Math.round(v * 1e5) / 1e5

function simplifyGeometry(geom, tol) {
  const walk = (coords, depth) =>
    depth === 0 ? simplifyRing(coords, tol).map(([x, y]) => [round5(x), round5(y)]) : coords.map((c) => walk(c, depth - 1))

  if (geom.type === 'Polygon') return { type: 'Polygon', coordinates: walk(geom.coordinates, 1) }
  if (geom.type === 'MultiPolygon') return { type: 'MultiPolygon', coordinates: walk(geom.coordinates, 2) }
  return geom
}

const res = await fetch(SRC)
if (!res.ok) throw new Error(`fetch failed: ${res.status}`)
const raw = await res.json()

const TOL = 0.0012

const features = raw.features.map((f) => {
  const p = f.properties
  return {
    type: 'Feature',
    properties: {
      code: String(p.adcode),
      name: p.name,
      // 区县中心点，用于文字标注与点位兜底
      center: p.center ? [round5(p.center[0]), round5(p.center[1])] : null
    },
    geometry: simplifyGeometry(f.geometry, TOL)
  }
})

const out = { type: 'FeatureCollection', features }

await mkdir(dirname(OUT), { recursive: true })
const text = JSON.stringify(out)
await writeFile(OUT, text, 'utf8')

const vertexCount = (geom) => {
  let n = 0
  const walk = (c, d) => (d === 0 ? (n += c.length) : c.forEach((x) => walk(x, d - 1)))
  if (geom.type === 'Polygon') walk(geom.coordinates, 1)
  else if (geom.type === 'MultiPolygon') walk(geom.coordinates, 2)
  return n
}

const before = raw.features.reduce((s, f) => s + vertexCount(f.geometry), 0)
const after = features.reduce((s, f) => s + vertexCount(f.geometry), 0)

console.log(`features : ${features.length}`)
console.log(`vertices : ${before} -> ${after} (${((1 - after / before) * 100).toFixed(1)}% 减少)`)
console.log(`size     : ${(JSON.stringify(raw).length / 1024).toFixed(1)} KB -> ${(text.length / 1024).toFixed(1)} KB`)
console.log(`output   : ${OUT}`)
console.log('codes    :', features.map((f) => f.properties.code).join(','))
