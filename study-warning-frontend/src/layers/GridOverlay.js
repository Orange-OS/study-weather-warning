/**
 * 网格场叠加层：把规则经纬网格采样成一张图片，经 image source 贴到地图上。
 * 采样按 Web Mercator 像素位置还原经纬度，再双线性插值数值；缺测像素保持透明。
 */
import maplibregl from 'maplibre-gl'
import { colorAt } from '../utils/colorScale'
import { gridDomain } from '../config/gridParams'
import { sampleBilinear } from '../utils/gridSampling'

const DEG = Math.PI / 180
const WIDTH = 512
const MAX_HEIGHT = 768

const mercY = (lat) => Math.log(Math.tan(Math.PI / 4 + (lat * DEG) / 2))
const invMercY = (y) => (2 * Math.atan(Math.exp(y)) - Math.PI / 2) / DEG

function hexToRgb(hex) {
  return [parseInt(hex.slice(1, 3), 16), parseInt(hex.slice(3, 5), 16), parseInt(hex.slice(5, 7), 16)]
}

function addRing(path, ring, toX, toY) {
  if (!Array.isArray(ring) || ring.length < 3) return
  ring.forEach((point, index) => {
    const x = toX(point[0])
    const y = toY(point[1])
    if (index === 0) path.moveTo(x, y)
    else path.lineTo(x, y)
  })
  path.closePath()
}

function pointInRing(lon, lat, ring) {
  let inside = false
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
    const xi = ring[i][0]
    const yi = ring[i][1]
    const xj = ring[j][0]
    const yj = ring[j][1]
    const hit = yi > lat !== yj > lat && lon < ((xj - xi) * (lat - yi)) / (yj - yi) + xi
    if (hit) inside = !inside
  }
  return inside
}

function pointInGeometry(lon, lat, geometry) {
  if (!geometry) return false
  const polygons =
    geometry.type === 'Polygon'
      ? [geometry.coordinates]
      : geometry.type === 'MultiPolygon'
        ? geometry.coordinates
        : []
  return polygons.some((polygon) => {
    if (!polygon.length || !pointInRing(lon, lat, polygon[0])) return false
    for (let i = 1; i < polygon.length; i++) {
      if (pointInRing(lon, lat, polygon[i])) return false
    }
    return true
  })
}

export class GridOverlay {
  constructor(map) {
    this.map = map
    this.sourceId = 'grid-field'
    this.layerId = 'grid-field-layer'
    this.field = null
    this.palette = null
    this.shadeVisible = false
    this.labelsVisible = false
    this.maskReady = false
    this.maskAttempts = 0
    this.labelMarkers = []
    this._onIdle = () => {
      if (this.field && !this.maskReady && this.maskAttempts < 3) {
        this.maskAttempts++
        this._draw()
      }
    }
    map.on('idle', this._onIdle)
  }

  setField(field, palette) {
    this.field = field
    this.palette = palette
    this.maskReady = false
    this.maskAttempts = 0
    this._draw()
  }

  setShadeVisible(visible) {
    this.shadeVisible = visible
    if (this.map.getLayer(this.layerId)) {
      this.map.setLayoutProperty(this.layerId, 'visibility', visible ? 'visible' : 'none')
    }
  }

  setLabelsVisible(visible) {
    this.labelsVisible = visible
    this.labelMarkers.forEach((marker) => {
      marker.getElement().style.display = visible ? '' : 'none'
    })
  }

  setVisible(visible) {
    this.setShadeVisible(visible)
    this.setLabelsVisible(visible)
  }

  clear() {
    this.field = null
    this.palette = null
    this.setVisible(false)
  }

  remove() {
    this.map.off('idle', this._onIdle)
    this._clearLabels()
    if (this.map.getLayer(this.layerId)) this.map.removeLayer(this.layerId)
    if (this.map.getSource(this.sourceId)) this.map.removeSource(this.sourceId)
    this.field = null
    this.palette = null
  }

  _draw() {
    const field = this.field
    const palette = this.palette
    if (!field || !palette || !Array.isArray(field.values)) return
    const nx = Number(field.nx)
    const ny = Number(field.ny)
    if (!(nx > 0) || !(ny > 0) || field.values.length !== nx * ny) return
    const { west, south, east, north } = field
    if (!(east > west) || !(north > south)) return
    const dLon = Number(field.dlon) > 0 ? Number(field.dlon) : (east - west) / Math.max(1, nx - 1)
    const dLat = Number(field.dlat) > 0 ? Number(field.dlat) : (north - south) / Math.max(1, ny - 1)

    const mercNorth = mercY(north)
    const mercSouth = mercY(south)
    const widthRad = (east - west) * DEG
    const height = Math.max(32, Math.min(MAX_HEIGHT, Math.round((WIDTH * (mercNorth - mercSouth)) / widthRad)))
    const canvas = document.createElement('canvas')
    canvas.width = WIDTH
    canvas.height = height
    const ctx = canvas.getContext('2d')
    const image = ctx.createImageData(WIDTH, height)
    const domain = palette.domain || gridDomain(palette, field.values)
    const grid = new Float64Array(nx * ny)
    for (let i = 0; i < grid.length; i++) {
      const value = field.values[i]
      grid[i] = value === null || value === undefined ? NaN : Number(value)
    }
    const rgbCache = new Map()
    const rgbOf = (value) => {
      const hex = colorAt(value, palette.scale, domain)
      let rgb = rgbCache.get(hex)
      if (!rgb) {
        rgb = hexToRgb(hex)
        rgbCache.set(hex, rgb)
      }
      return rgb
    }

    for (let y = 0; y < height; y++) {
      const merc = mercNorth - ((y + 0.5) / height) * (mercNorth - mercSouth)
      const lat = invMercY(merc)
      const fy = Math.min(ny - 1, Math.max(0, (lat - south) / dLat))
      for (let x = 0; x < WIDTH; x++) {
        const lon = west + ((x + 0.5) / WIDTH) * (east - west)
        const fx = Math.min(nx - 1, Math.max(0, (lon - west) / dLon))
        const value = sampleBilinear(grid, nx, ny, fx, fy)
        if (value === null) continue
        const [r, g, b] = rgbOf(value)
        const offset = (y * WIDTH + x) * 4
        image.data[offset] = r
        image.data[offset + 1] = g
        image.data[offset + 2] = b
        image.data[offset + 3] = 255
      }
    }
    ctx.putImageData(image, 0, 0)

    const features = this.map.querySourceFeatures('districts', { sourceLayer: 'county_boundary' })
    const codes = new Set(features.map((feature) => feature.properties?.adcode).filter(Boolean))
    if (codes.size >= 15) {
      const toX = (lon) => ((lon - west) / (east - west)) * WIDTH
      const toY = (lat) => ((mercNorth - mercY(lat)) / (mercNorth - mercSouth)) * height
      const mask = document.createElement('canvas')
      mask.width = WIDTH
      mask.height = height
      const maskCtx = mask.getContext('2d')
      maskCtx.fillStyle = '#ffffff'
      features.forEach((feature) => {
        const geometry = feature.geometry
        if (!geometry) return
        const path = new Path2D()
        if (geometry.type === 'Polygon') {
          geometry.coordinates.forEach((ring) => addRing(path, ring, toX, toY))
        } else if (geometry.type === 'MultiPolygon') {
          geometry.coordinates.forEach((polygon) =>
            polygon.forEach((ring) => addRing(path, ring, toX, toY))
          )
        }
        maskCtx.fill(path, 'evenodd')
      })
      ctx.save()
      ctx.globalCompositeOperation = 'destination-in'
      ctx.drawImage(mask, 0, 0)
      ctx.restore()
      this.maskReady = true
      this._renderLabels(field, palette, features)
    } else {
      this._clearLabels()
    }

    const url = canvas.toDataURL('image/png')
    const coordinates = [
      [west, north],
      [east, north],
      [east, south],
      [west, south]
    ]
    this._putImage(url, coordinates)
  }

  _clearLabels() {
    this.labelMarkers.forEach((marker) => marker.remove())
    this.labelMarkers = []
  }

  _renderLabels(field, palette, features) {
    this._clearLabels()
    if (!Array.isArray(features) || !features.length) return
    const nx = Number(field.nx)
    const ny = Number(field.ny)
    const dLon = Number(field.dlon) > 0 ? Number(field.dlon) : (field.east - field.west) / Math.max(1, nx - 1)
    const dLat = Number(field.dlat) > 0 ? Number(field.dlat) : (field.north - field.south) / Math.max(1, ny - 1)
    const decimals = palette?.decimals ?? 1
    for (let row = 0; row < ny; row++) {
      const lat = field.south + row * dLat
      for (let col = 0; col < nx; col++) {
        const raw = field.values[row * nx + col]
        if (raw === null || raw === undefined || !Number.isFinite(Number(raw))) continue
        const lon = field.west + col * dLon
        const inside = features.some((feature) => pointInGeometry(lon, lat, feature.geometry))
        if (!inside) continue
        const element = document.createElement('div')
        element.className = 'grid-point-label'
        element.textContent = Number(raw).toFixed(decimals)
        element.style.display = this.labelsVisible ? '' : 'none'
        const marker = new maplibregl.Marker({ element, anchor: 'center' })
          .setLngLat([lon, lat])
          .addTo(this.map)
        this.labelMarkers.push(marker)
      }
    }
  }

  _putImage(url, coordinates) {
    const map = this.map
    const existing = map.getSource(this.sourceId)
    if (existing && typeof existing.updateImage === 'function') {
      existing.updateImage({ url, coordinates })
    } else {
      if (map.getLayer(this.layerId)) map.removeLayer(this.layerId)
      if (map.getSource(this.sourceId)) map.removeSource(this.sourceId)
      map.addSource(this.sourceId, {
        type: 'image',
        url,
        coordinates
      })
      map.addLayer({
        id: this.layerId,
        type: 'raster',
        source: this.sourceId,
        paint: {
          'raster-opacity': 0.82,
          'raster-fade-duration': 0
        }
      })
      if (map.getLayer('districts-line')) map.moveLayer(this.layerId, 'districts-line')
    }
    if (map.getLayer(this.layerId)) {
      map.setLayoutProperty(this.layerId, 'visibility', this.shadeVisible ? 'visible' : 'none')
    }
  }
}
