// 生成石家庄市公路数据：抓取 OpenStreetMap（Overpass API）→ 按道路等级 / ref 分类 → 抽稀 → public/data
// 用法: node scripts/prepare-roads.mjs
import { mkdir, readFile, writeFile } from 'node:fs/promises'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const ENDPOINTS = process.env.OVERPASS_URL
  ? [process.env.OVERPASS_URL]
  : [
      'https://overpass-api.de/api/interpreter',
      'https://overpass.kumi.systems/api/interpreter',
      'https://overpass.private.coffee/api/interpreter'
    ]
/** 可选：直接读取已保存的 Overpass JSON，避开公共实例限流 */
const CACHE_FILE = process.env.OVERPASS_DATA
const OUT = resolve(
  dirname(fileURLToPath(import.meta.url)),
  '../public/data/shijiazhuang-roads.geojson'
)

// 高速取 motorway 主线（不取匝道）；国 / 省 / 县 / 乡道按 ref 前缀精确识别：
// 国道 G101-G399、省道 S101-S399、县道 X、乡道 Y；高速编号 G4 / S9902 等单独归入高速。
const QUERY = `[out:json][timeout:120];
area["name"="石家庄市"]["admin_level"="5"]->.a;
(
  way["highway"="motorway"](area.a);
  way["highway"~"^(trunk|primary|secondary|tertiary)$"]["ref"~"^(G|S)[0-9]"](area.a);
  way["highway"~"^(trunk|primary|secondary|tertiary|unclassified)$"]["ref"~"^(X|Y)[0-9]"](area.a);
);
out tags geom;`

const NATIONAL_REF = /^G[1-3]\d{2}$/
const PROVINCIAL_REF = /^S[1-3]\d{2}$/
const COUNTY_REF = /^X\d{2,4}$/
const TOWNSHIP_REF = /^Y\d{2,4}$/
const SIMPLIFY_TOLERANCE = 0.0007 // 约 70m，地图常用 8~10 级下不可见

/** Douglas-Peucker 抽稀，保留首尾点 */
function simplifyLine(points, tolerance) {
  if (points.length <= 2) return points
  const [ax, ay] = points[0]
  const [bx, by] = points[points.length - 1]
  let maxDistance = 0
  let index = 0
  for (let i = 1; i < points.length - 1; i++) {
    const [px, py] = points[i]
    const dx = bx - ax
    const dy = by - ay
    const lengthSq = dx * dx + dy * dy
    const t = lengthSq === 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / lengthSq))
    const distance = Math.hypot(px - (ax + t * dx), py - (ay + t * dy))
    if (distance > maxDistance) {
      maxDistance = distance
      index = i
    }
  }
  if (maxDistance <= tolerance) return [points[0], points[points.length - 1]]
  const left = simplifyLine(points.slice(0, index + 1), tolerance)
  const right = simplifyLine(points.slice(index), tolerance)
  return left.concat(right.slice(1))
}

const round5 = (value) => Math.round(value * 1e5) / 1e5

function refsOf(tags) {
  return String(tags.ref || '')
    .split(/[;,\s]+/)
    .map((ref) => ref.trim().toUpperCase())
    .filter(Boolean)
}

async function fetchOverpass() {
  if (CACHE_FILE) return JSON.parse(await readFile(CACHE_FILE, 'utf8'))
  let lastError
  // Overpass 公共实例偶发 429 / 502，按实例列表依次尝试
  for (let index = 0; index < ENDPOINTS.length; index++) {
    try {
      const res = await fetch(ENDPOINTS[index], {
        method: 'POST',
        headers: {
          'Content-Type': 'application/x-www-form-urlencoded',
          'User-Agent': 'study-weather-warning/1.0 (Shijiazhuang road layer)'
        },
        body: new URLSearchParams({ data: QUERY })
      })
      if (!res.ok) throw new Error(`Overpass 请求失败: HTTP ${res.status}`)
      return await res.json()
    } catch (err) {
      lastError = err
      if (index < ENDPOINTS.length - 1) {
        await new Promise((resolve) => setTimeout(resolve, (index + 1) * 3000))
      }
    }
  }
  throw lastError
}

const raw = await fetchOverpass()
if (!Array.isArray(raw.elements)) throw new Error('Overpass 响应缺少 elements')

const features = []
for (const way of raw.elements) {
  if (way.type !== 'way' || !Array.isArray(way.geometry) || way.geometry.length < 2) continue
  const tags = way.tags || {}
  if (
    tags.highway !== 'motorway' &&
    !['trunk', 'primary', 'secondary', 'tertiary', 'unclassified'].includes(tags.highway)
  ) {
    continue
  }

  const refs = refsOf(tags)
  const kinds = []
  if (tags.highway === 'motorway') {
    kinds.push('expressway')
  } else {
    if (refs.some((ref) => NATIONAL_REF.test(ref))) kinds.push('national')
    if (refs.some((ref) => PROVINCIAL_REF.test(ref))) kinds.push('provincial')
    if (refs.some((ref) => COUNTY_REF.test(ref))) kinds.push('county')
    if (refs.some((ref) => TOWNSHIP_REF.test(ref))) kinds.push('township')
  }
  if (!kinds.length) continue

  const line = way.geometry.map((point) => [point.lon, point.lat])
  const simplified = simplifyLine(line, SIMPLIFY_TOLERANCE).map(([lon, lat]) => [
    round5(lon),
    round5(lat)
  ])
  if (simplified.length < 2) continue

  for (const kind of kinds) {
    let kindRefs = refs
    if (kind === 'national') kindRefs = refs.filter((ref) => NATIONAL_REF.test(ref))
    else if (kind === 'provincial') kindRefs = refs.filter((ref) => PROVINCIAL_REF.test(ref))
    else if (kind === 'county') kindRefs = refs.filter((ref) => COUNTY_REF.test(ref))
    else if (kind === 'township') kindRefs = refs.filter((ref) => TOWNSHIP_REF.test(ref))
    const uniqueRefs = [...new Set(kindRefs)]
    features.push({
      type: 'Feature',
      properties: {
        kind,
        ref: uniqueRefs.join(';'),
        label: uniqueRefs[0] || tags.name || '',
        name: tags.name || '',
        highway: tags.highway
      },
      geometry: { type: 'LineString', coordinates: simplified }
    })
  }
}

if (!features.length) throw new Error('没有解析出公路要素')

const out = {
  type: 'FeatureCollection',
  metadata: {
    source: 'OpenStreetMap',
    sourceUrl: 'https://www.openstreetmap.org/copyright',
    license: 'ODbL 1.0',
    osmTimestamp: raw.osm3s?.timestamp_osm_base || '',
    generatedAt: new Date().toISOString()
  },
  features
}

await mkdir(dirname(OUT), { recursive: true })
const text = JSON.stringify(out)
await writeFile(OUT, text, 'utf8')

const counts = features.reduce((acc, feature) => {
  acc[feature.properties.kind] = (acc[feature.properties.kind] || 0) + 1
  return acc
}, {})
console.log(`features : ${features.length}`, counts)
console.log(`size     : ${(text.length / 1024).toFixed(1)} KB`)
console.log(`output   : ${OUT}`)
