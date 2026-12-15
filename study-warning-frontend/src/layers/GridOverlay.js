import { GRID_SCALES, DEFAULT_SCALE, buildColorLut, resolveWindow } from '../utils/gridScale'

/**
 * 格点场叠加层。
 *
 * 后端给的是「一维网格场 + bbox」，这里把它渲染成一张色斑图，用 MapLibre 的
 * image source 按 bbox 四角贴到地图上 —— 这样平移缩放由地图自己做，
 * 不需要每帧重绘 canvas。
 *
 * 渲染管线：
 *   1. 网格值 → 灰度小图（nx × ny，一格一像素）
 *   2. 小图放大 K 倍（浏览器 imageSmoothing = 双线性插值，得到光滑色斑）
 *   3. 灰度 → 色阶查表（256 级 LUT，逐像素只查表，速度够快）
 *   4. 用区县矢量几何做遮罩，只保留市域内的色斑（拿不到几何就整块矩形铺）
 *   5. canvas.toDataURL → image source.updateImage
 */

/** 输出画布像素上限，越大越清晰、渲染越慢；150 万像素约 40ms，切档无感 */
const MAX_PIXELS = 1_500_000

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v)

/**
 * 缺测点填成全场均值（格点缺测极少，均值的视觉误差可以忽略）。
 */
function fillMissing(values, size, fallback) {
  const out = new Float64Array(size)
  let sum = 0
  let count = 0
  for (let i = 0; i < size; i++) {
    const v = Number(values[i])
    if (Number.isFinite(v)) {
      out[i] = v
      sum += v
      count++
    } else {
      out[i] = NaN
    }
  }
  if (count === 0) {
    out.fill(Number.isFinite(fallback) ? fallback : 0)
    return out
  }
  const mean = sum / count
  for (let i = 0; i < size; i++) {
    if (Number.isNaN(out[i])) out[i] = mean
  }
  return out
}

export default class GridOverlay {
  constructor(map, options = {}) {
    this.map = map
    this.sourceId = options.sourceId || 'weather_grid_field'
    this.layerId = options.layerId || 'weather-grid-field'
    this.beforeId = options.beforeId
    this.districtSource = options.districtSource || 'districts'
    this.districtSourceLayer = options.districtSourceLayer || 'county_boundary'
    this.opacity = options.opacity == null ? 0.82 : options.opacity

    this.payload = null
    this.visible = true
    this.clipCache = null
    this.clipTry = 0
    this.timer = 0
  }

  /** 换一场数据（时次/要素切换） */
  setData(payload) {
    this.payload = payload
    this.clipCache = null
    this.clipTry = 0
    this.schedule()
  }

  setVisible(visible) {
    this.visible = visible
    this.applyVisibility()
    if (visible && this.payload && !this.map.getLayer(this.layerId)) {
      this.schedule()
    }
  }

  setOpacity(opacity) {
    this.opacity = opacity
    if (this.map.getLayer(this.layerId)) {
      this.map.setPaintProperty(this.layerId, 'raster-opacity', opacity)
    }
  }

  /** 区县瓦片是异步加载的，首次渲染可能拿不到几何，等地图 idle 再补一次 */
  refreshClip() {
    if (!this.payload || this.clipTry >= 3) return
    if (this.clipCache && this.clipCache.count >= 15) return
    // 区县矢量还在装载时不要重绘：否则会把「没有遮罩的一整块矩形」烤进 image source
    if (!this.districtLoaded()) return
    this.schedule()
  }

  /**
   * 容器尺寸变化（全屏 / 沉浸）之后调用：作废遮罩缓存并重新排队渲染。
   * 视口变大时又会新拉一批区县瓦片，几何到位后 idle 事件会再补一次。
   */
  invalidateClip() {
    this.clipCache = null
    this.clipTry = 0
    if (this.payload) this.schedule()
  }

  /** 区县矢量源是否已经装载完成（未装载时 querySourceFeatures 会返回空，不能据此判定失败） */
  districtLoaded() {
    try {
      return this.map.isSourceLoaded(this.districtSource)
    } catch (e) {
      return false
    }
  }

  remove() {
    clearTimeout(this.timer)
    try {
      if (this.map.getLayer(this.layerId)) this.map.removeLayer(this.layerId)
      if (this.map.getSource(this.sourceId)) this.map.removeSource(this.sourceId)
    } catch (e) {
      /* 地图已销毁，忽略 */
    }
    this.payload = null
  }

  schedule() {
    clearTimeout(this.timer)
    // 放到下一轮任务，连续切换要素时只渲染最后一次
    this.timer = setTimeout(() => this.paint(), 0)
  }

  paint() {
    const map = this.map
    const p = this.payload
    if (!map || !p || !Array.isArray(p.values)) return
    const { nx, ny, minLon, minLat, maxLon, maxLat } = p
    if (!(nx > 1 && ny > 1)) return
    if (!(maxLon > minLon && maxLat > minLat)) return

    const size = nx * ny
    const scale = GRID_SCALES[p.variable] || DEFAULT_SCALE
    // 显示窗口按场次自适应（固定色阶档位太多时整片会糊成一个色号）
    const { lo, hi } = resolveWindow(scale, p)
    const span = hi - lo || 1
    const field = fillMissing(p.values, size, p.avgValue)

    try {
      // ── 1. 灰度小图：一格一像素，行 0 在最南 → 画布最底行
      const small = document.createElement('canvas')
      small.width = nx
      small.height = ny
      const sctx = small.getContext('2d')
      const sdata = sctx.createImageData(nx, ny)
      const alphaFor = scale.alphaFor
      for (let row = 0; row < ny; row++) {
        const y = ny - 1 - row
        for (let col = 0; col < nx; col++) {
          const v = field[row * nx + col]
          const g = Math.round(clamp01((v - lo) / span) * 255)
          const o = (y * nx + col) * 4
          sdata.data[o] = g
          sdata.data[o + 1] = g
          sdata.data[o + 2] = g
          sdata.data[o + 3] = alphaFor ? Math.round(alphaFor(v) * 255) : 255
        }
      }
      sctx.putImageData(sdata, 0, 0)

      // ── 2. 双线性放大：一格放大到 K 像素
      const k = Math.max(6, Math.min(40, Math.round(Math.sqrt(MAX_PIXELS / size))))
      const w = nx * k
      const h = ny * k
      const mid = document.createElement('canvas')
      mid.width = w
      mid.height = h
      const mctx = mid.getContext('2d')
      mctx.imageSmoothingEnabled = true
      mctx.imageSmoothingQuality = 'high'
      mctx.drawImage(small, 0, 0, w, h)
      const gray = mctx.getImageData(0, 0, w, h).data

      // ── 3. 灰度 → 色阶（256 级 LUT）
      const lut = buildColorLut(scale, lo, hi, 256)
      const out = document.createElement('canvas')
      out.width = w
      out.height = h
      const octx = out.getContext('2d')
      const img = octx.createImageData(w, h)
      const data = img.data
      for (let i = 0, n = w * h; i < n; i++) {
        const li = gray[i * 4] * 4
        const o = i * 4
        data[o] = lut[li]
        data[o + 1] = lut[li + 1]
        data[o + 2] = lut[li + 2]
        data[o + 3] = lut[li + 3]
      }
      octx.putImageData(img, 0, 0)

      // ── 4. 市域遮罩：只留行政区范围内，边缘带 1px 柔化
      const path = this.clipPath(w, h, p)
      if (path) {
        const mask = document.createElement('canvas')
        mask.width = w
        mask.height = h
        const kctx = mask.getContext('2d')
        try {
          kctx.filter = 'blur(1.4px)'
        } catch (e) {
          /* 个别浏览器不支持 filter，硬边也能用 */
        }
        kctx.fillStyle = '#fff'
        kctx.fill(path)
        octx.globalCompositeOperation = 'destination-in'
        octx.drawImage(mask, 0, 0)
        octx.globalCompositeOperation = 'source-over'
      }

      // ── 5. 贴到地图：西北 → 东北 → 东南 → 西南
      const url = out.toDataURL('image/png')
      this.upsertSource(url, [
        [minLon, maxLat],
        [maxLon, maxLat],
        [maxLon, minLat],
        [minLon, minLat]
      ])
      this.applyVisibility()
    } catch (err) {
      console.error('[grid] 格点色斑渲染失败：', err?.message || err)
    }
  }

  /**
   * 用已加载的区县矢量要素拼出地块轮廓，坐标线性映射到画布像素。
   * 市域缩放级别下 22 个区县都在视野内，够用；拿不到就返回 null（整块矩形）。
   */
  clipPath(w, h, p) {
    const key = `${w}x${h}|${p.minLon},${p.minLat},${p.maxLon},${p.maxLat}`
    if (this.clipCache && this.clipCache.key === key) {
      return this.clipCache.path
    }
    if (!this.map.getSource(this.districtSource)) return null
    const sourceReady = this.districtLoaded()

    let features = []
    try {
      features = this.map.querySourceFeatures(this.districtSource, {
        sourceLayer: this.districtSourceLayer
      })
    } catch (e) {
      return null
    }
    if (!features.length) {
      // 只有在「源已装载完却仍无要素」时才算一次失败，避免启动/缩放瞬间把重试次数用光
      if (sourceReady) this.clipTry++
      return null
    }

    const spanLon = p.maxLon - p.minLon
    const spanLat = p.maxLat - p.minLat
    const x = (lon) => ((lon - p.minLon) / spanLon) * w
    const y = (lat) => ((p.maxLat - lat) / spanLat) * h

    const path = new Path2D()
    let count = 0
    features.forEach((feature) => {
      const geometry = feature?.geometry
      if (!geometry) return
      const polygons =
        geometry.type === 'Polygon'
          ? [geometry.coordinates]
          : geometry.type === 'MultiPolygon'
            ? geometry.coordinates
            : []
      polygons.forEach((rings) => {
        rings.forEach((ring) => {
          if (!ring || ring.length < 3) return
          ring.forEach((point, i) => {
            const px = x(point[0])
            const py = y(point[1])
            if (i === 0) path.moveTo(px, py)
            else path.lineTo(px, py)
          })
          path.closePath()
          count++
        })
      })
    })

    if (!count) return null
    this.clipCache = { key, path, count }
    return path
  }

  upsertSource(url, coordinates) {
    const map = this.map
    const source = map.getSource(this.sourceId)

    if (!source) {
      map.addSource(this.sourceId, { type: 'image', url, coordinates })
      if (!map.getLayer(this.layerId)) {
        const before = this.beforeId && map.getLayer(this.beforeId) ? this.beforeId : undefined
        map.addLayer(
          {
            id: this.layerId,
            // 注意：image source 要用 raster 图层渲染，MapLibre 4 没有 "image" 图层类型
            type: 'raster',
            source: this.sourceId,
            paint: {
              'raster-opacity': this.opacity,
              'raster-fade-duration': 0,
              'raster-resampling': 'linear'
            }
          },
          before
        )
      }
      return
    }

    // Maplibre 3+ 的 image source 支持原地换图，避免 remove/add 闪烁
    if (typeof source.updateImage === 'function') {
      source.updateImage({ url, coordinates })
      if (map.getLayer(this.layerId)) {
        map.setPaintProperty(this.layerId, 'raster-opacity', this.opacity)
      }
      return
    }

    // 老版本兜底：重建 source（会闪一下，但只在上古版本上发生）
    if (map.getLayer(this.layerId)) map.removeLayer(this.layerId)
    if (map.getSource(this.sourceId)) map.removeSource(this.sourceId)
    map.addSource(this.sourceId, { type: 'image', url, coordinates })
    map.addLayer({
      id: this.layerId,
      type: 'raster',
      source: this.sourceId,
      paint: {
        'raster-opacity': this.opacity,
        'raster-fade-duration': 0,
        'raster-resampling': 'linear'
      }
    })
  }

  applyVisibility() {
    if (this.map.getLayer(this.layerId)) {
      this.map.setLayoutProperty(this.layerId, 'visibility', this.visible ? 'visible' : 'none')
    }
  }
}
