import {
  ArcGisMapServerImageryProvider,
  BoundingSphere,
  Cartesian2,
  Cartesian3,
  Color,
  ColorMaterialProperty,
  ConstantProperty,
  CustomDataSource,
  Ellipsoid,
  GeoJsonDataSource,
  HeadingPitchRange,
  JulianDate,
  LabelStyle,
  Math as CesiumMath,
  Rectangle,
  ScreenSpaceEventType,
  VerticalOrigin,
  Viewer
} from 'cesium'

const ESRI_IMAGERY = 'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer'
const NO_DATA = '#5b7a92'
const BACKGROUND = '#07131d'
const STATION_PREFIX = 'weather-station:'

const fallbackColor = () => Color.fromCssColorString(NO_DATA)

function parseColor(value) {
  try {
    return Color.fromCssColorString(value)
  } catch {
    return fallbackColor()
  }
}

function fillColor(value, selected, hasData) {
  const color = parseColor(value)
  const alpha = selected ? 0.7 : hasData ? 0.36 : 0.24
  return selected ? color.brighten(0.28, new Color()).withAlpha(alpha) : color.withAlpha(alpha)
}

function propertyValue(entity, key) {
  const value = entity.properties?.[key]
  if (value?.getValue) return value.getValue(JulianDate.now())
  return value
}

function collectCoordinates(value, bounds) {
  if (!Array.isArray(value)) return
  if (typeof value[0] === 'number' && typeof value[1] === 'number') {
    const [lon, lat] = value
    if (!Number.isFinite(lon) || !Number.isFinite(lat)) return
    bounds.west = Math.min(bounds.west, lon)
    bounds.south = Math.min(bounds.south, lat)
    bounds.east = Math.max(bounds.east, lon)
    bounds.north = Math.max(bounds.north, lat)
    return
  }
  value.forEach((part) => collectCoordinates(part, bounds))
}

function geojsonBounds(geoJson) {
  const bounds = { west: Infinity, south: Infinity, east: -Infinity, north: -Infinity }
  for (const feature of geoJson?.features || []) {
    collectCoordinates(feature?.geometry?.coordinates, bounds)
  }
  if (!Number.isFinite(bounds.west)) {
    return { west: 113.5, south: 37.5, east: 115.5, north: 38.7 }
  }
  return bounds
}

/**
 * Cesium 场景只负责地球和图层。天气数据、轮询和界面状态由 Vue 页面管理。
 */
export async function createCesiumScene({
  container,
  creditContainer,
  geoJson,
  onSelect,
  onWarning,
  onContextLost
}) {
  const viewer = new Viewer(container, {
    animation: false,
    baseLayer: false,
    baseLayerPicker: false,
    creditContainer,
    fullscreenButton: false,
    geocoder: false,
    homeButton: false,
    infoBox: false,
    navigationHelpButton: false,
    scene3DOnly: true,
    sceneModePicker: false,
    selectionIndicator: false,
    timeline: false,
    shouldAnimate: false
  })

  const scene = viewer.scene
  scene.backgroundColor = Color.fromCssColorString(BACKGROUND)
  scene.globe.baseColor = Color.fromCssColorString('#0a1c2b')
  scene.globe.enableLighting = false
  scene.fog.enabled = false
  scene.sun.show = false
  scene.moon.show = false
  scene.skyBox.show = false
  scene.screenSpaceCameraController.minimumZoomDistance = 2000
  scene.screenSpaceCameraController.maximumZoomDistance = 30_000_000

  const wrapper = {
    viewer,
    destroyed: false,
    weather: null,
    selectedCode: null,
    districtByCode: new Map(),
    codeByEntity: new Map(),
    stationSource: new CustomDataSource('cesium-weather-stations'),
    homeSphere: null,
    onSelect,
    onWarning,
    onContextLost
  }

  const bounds = geojsonBounds(geoJson)
  const rectangle = Rectangle.fromDegrees(bounds.west, bounds.south, bounds.east, bounds.north)
  wrapper.homeSphere = BoundingSphere.fromRectangle3D(rectangle, Ellipsoid.WGS84, 0)

  const districtSource = await GeoJsonDataSource.load(geoJson, {
    // 不带地形时几何体直接落在椭球面上，区县描边才能正常渲染
    clampToGround: false,
    fill: true,
    fillColor: parseColor(NO_DATA).withAlpha(0.24),
    stroke: true,
    strokeColor: parseColor('#8ed7ff').withAlpha(0.8),
    strokeWidth: 1.5
  })

  if (viewer.isDestroyed()) throw new Error('Cesium 场景在初始化期间被销毁')

  districtSource.entities.values.forEach((entity) => {
    const code = String(propertyValue(entity, 'code') ?? '').trim()
    if (!code || !entity.polygon) return
    wrapper.districtByCode.set(code, entity)
    wrapper.codeByEntity.set(entity, code)
    // 显式高度 0（而不是省略高度贴地），否则 Cesium 会关闭实体多边形描边
    entity.polygon.height = new ConstantProperty(0)
    entity.polygon.material = new ColorMaterialProperty(parseColor(NO_DATA).withAlpha(0.24))
    entity.polygon.outline = new ConstantProperty(true)
    entity.polygon.outlineColor = new ConstantProperty(parseColor('#8ed7ff').withAlpha(0.8))
    entity.polygon.outlineWidth = new ConstantProperty(1.5)
  })

  await viewer.dataSources.add(districtSource)
  wrapper.districtSource = districtSource
  await viewer.dataSources.add(wrapper.stationSource)

  wrapper.setWeather = (weather) => {
    if (wrapper.destroyed) return
    wrapper.weather = weather
    applyWeather(wrapper)
  }

  wrapper.setSelected = (code) => {
    if (wrapper.destroyed) return
    wrapper.selectedCode = code || null
    styleDistricts(wrapper)
    styleStations(wrapper)
  }

  wrapper.resetView = (duration = 0.8) => {
    if (wrapper.destroyed) return
    viewer.camera.flyToBoundingSphere(wrapper.homeSphere, {
      duration,
      offset: new HeadingPitchRange(CesiumMath.toRadians(0), CesiumMath.toRadians(-38), 0)
    })
  }

  wrapper.destroy = () => {
    if (wrapper.destroyed) return
    wrapper.destroyed = true
    resizeObserver.disconnect()
    canvas.removeEventListener('webglcontextlost', handleContextLost)
    if (!viewer.isDestroyed()) viewer.destroy()
  }

  const handleClick = (movement) => {
    if (wrapper.destroyed || !movement?.position) return
    const picked = viewer.scene.pick(movement.position)
    const entity = picked?.id
    if (!entity) {
      wrapper.onSelect?.(null)
      return
    }
    const id = typeof entity.id === 'string' ? entity.id : ''
    const code =
      wrapper.codeByEntity.get(entity) ||
      (id.startsWith(STATION_PREFIX) ? id.slice(STATION_PREFIX.length) : null)
    if (code) wrapper.onSelect?.(code)
  }
  viewer.screenSpaceEventHandler.setInputAction(handleClick, ScreenSpaceEventType.LEFT_CLICK)

  const handleContextLost = (event) => {
    event.preventDefault()
    wrapper.onContextLost?.()
  }
  const canvas = viewer.canvas
  canvas.addEventListener('webglcontextlost', handleContextLost)

  const resizeObserver = new ResizeObserver(() => {
    if (!wrapper.destroyed && !viewer.isDestroyed()) viewer.resize()
  })
  resizeObserver.observe(container)

  wrapper.styleDistricts = () => styleDistricts(wrapper)
  wrapper.styleStations = () => styleStations(wrapper)

  wrapper.resetView(0)

  // 影像单独加载：网络或瓦片服务失败时，地球上的区县与站点仍可使用
  ArcGisMapServerImageryProvider.fromUrl(ESRI_IMAGERY, { enablePickFeatures: false })
    .then((provider) => {
      if (wrapper.destroyed || viewer.isDestroyed()) return
      const layer = viewer.imageryLayers.addImageryProvider(provider)
      layer.brightness = 0.82
      layer.saturation = 0.72
      layer.contrast = 1.05
    })
    .catch((error) => {
      console.warn('[cesium] 卫星底图不可用，保留区县和站点图层：', error?.message || error)
      wrapper.onWarning?.('卫星底图暂不可用，区县和站点数据仍可查看')
    })

  return wrapper
}

function applyWeather(wrapper) {
  wrapper.stationSource.entities.removeAll()
  wrapper.dataByCode = new Map((wrapper.weather?.districts || []).map((row) => [row.code, row]))

  const stationRows = wrapper.weather?.stations || []
  stationRows.forEach((row) => {
    if (!Number.isFinite(row.lon) || !Number.isFinite(row.lat)) return
    const selected = row.code === wrapper.selectedCode
    const color = parseColor(row.color)
    wrapper.stationSource.entities.add({
      id: `${STATION_PREFIX}${row.code}`,
      position: Cartesian3.fromDegrees(row.lon, row.lat, 0),
      point: {
        pixelSize: selected ? 12 : 8,
        color,
        outlineColor: selected ? Color.WHITE : Color.fromCssColorString(BACKGROUND),
        outlineWidth: selected ? 2 : 1.5,
        disableDepthTestDistance: Number.POSITIVE_INFINITY
      },
      label: {
        text: row.label,
        font: selected ? '700 16px "Microsoft YaHei", sans-serif' : '600 14px "Microsoft YaHei", sans-serif',
        fillColor: selected ? Color.WHITE : parseColor('#e7f7ff'),
        outlineColor: Color.fromCssColorString(BACKGROUND),
        outlineWidth: 3,
        style: LabelStyle.FILL_AND_OUTLINE,
        verticalOrigin: VerticalOrigin.BOTTOM,
        pixelOffset: new Cartesian2(0, -10),
        showBackground: true,
        backgroundColor: Color.fromCssColorString(BACKGROUND).withAlpha(selected ? 0.92 : 0.72),
        backgroundPadding: new Cartesian2(6, 4),
        disableDepthTestDistance: Number.POSITIVE_INFINITY
      }
    })
  })

  styleDistricts(wrapper)
  wrapper.viewer.scene.requestRender()
}

function styleDistricts(wrapper) {
  const data = wrapper.dataByCode || new Map()
  wrapper.districtByCode.forEach((entity, code) => {
    if (!entity.polygon) return
    const row = data.get(code)
    const selected = code === wrapper.selectedCode
    const hasData = Boolean(row && Number.isFinite(row.temperature))
    entity.polygon.material = new ColorMaterialProperty(
      row ? fillColor(row.color, selected, hasData) : parseColor(NO_DATA).withAlpha(0.24)
    )
    entity.polygon.outlineColor = new ConstantProperty(
      selected ? Color.fromCssColorString('#e0f7ff') : parseColor('#8ed7ff').withAlpha(0.75)
    )
    entity.polygon.outlineWidth = new ConstantProperty(selected ? 3 : 1.5)
  })
}

function styleStations(wrapper) {
  for (const entity of wrapper.stationSource.entities.values) {
    const code = entity.id.slice(STATION_PREFIX.length)
    const row = (wrapper.weather?.stations || []).find((station) => station.code === code)
    if (!row || !entity.point) continue
    const selected = code === wrapper.selectedCode
    entity.point.color = new ConstantProperty(parseColor(row.color))
    entity.point.pixelSize = new ConstantProperty(selected ? 12 : 8)
    entity.point.outlineColor = new ConstantProperty(
      selected ? Color.WHITE : Color.fromCssColorString(BACKGROUND)
    )
    entity.point.outlineWidth = new ConstantProperty(selected ? 2 : 1.5)
    entity.label.text = new ConstantProperty(row.label)
    entity.label.font = new ConstantProperty(
      selected ? '700 16px "Microsoft YaHei", sans-serif' : '600 14px "Microsoft YaHei", sans-serif'
    )
    entity.label.fillColor = new ConstantProperty(selected ? Color.WHITE : parseColor('#e7f7ff'))
    entity.label.backgroundColor = new ConstantProperty(
      Color.fromCssColorString(BACKGROUND).withAlpha(selected ? 0.92 : 0.72)
    )
  }
  wrapper.viewer.scene.requestRender()
}
