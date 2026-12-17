# study-warning-frontend

石家庄市气象监测与预警大屏，**Vue 3 + Vite + MapLibre GL JS**，固定 1920×1080 等比缩放适配任意屏幕。

![大屏预览](preview.png)

## 技术栈

| 项 | 版本 | 用途 |
|---|---|---|
| Vue | 3.5 | 组合式 API（`<script setup>`），组件化拆分面板 |
| Vite | 6 | 开发服务器 / 构建，`/api` 代理到后端 |
| MapLibre GL JS | 4.7 | 中间地图、热力层、点位标注 |
| Element Plus | 2.14 | 交互控件（按钮/浮层/单选/复选/标签/提示），按需引入 + 暗色主题定制 |

### Element Plus 的接入方式

- `unplugin-auto-import` + `unplugin-vue-components` 按需引入，只打包实际用到的组件与样式
- `main.js` 引入 `element-plus/theme-chalk/dark/css-vars.css`，`<html class="dark">` 启用暗色
- [main.css](src/styles/main.css) 顶部重写 `--el-*` 变量（主色 `#22d3ee`、底色 `#07131d`、边框青蓝），把 EP 默认暗色主题调成大屏配色
- 已使用的组件：
  | 位置 | 组件 |
  |---|---|
  | 地图工具条 | `el-button`（圆形玻璃质感）、`el-icon` |
  | 图层面板 | `el-popover` + `el-radio-group`/`el-radio`（底图）+ `el-checkbox-group`/`el-checkbox`（叠加层） |
  | 头部指标 | `el-tooltip` 说明各指标口径 |
  | 数据链路面板 | `el-tag` 显示任务状态 |
- 面板骨架（`.panel`、`.map-card`、`.fcd` 等）保留自定义 CSS：大屏的切角、发光、等宽数字等视觉是设计核心，换成 EP 卡片会被默认样式破坏

## 目录

```
study-warning-frontend/
├── index.html                  Vite 入口
├── vite.config.js              代理与构建配置
├── package.json
├── src/
│   ├── main.js                 挂载点
│   ├── App.vue                 大屏骨架 + 等比缩放 + 60s 轮询
│   ├── api/weather.js          后端接口封装（失败回退快照）
│   ├── data/mock.js            快照数据（点位/逐档统计/7 日预报/市域轮廓）
│   ├── utils/format.js         温度色阶、正负号、均值
│   ├── styles/main.css         全局样式（设计系统、面板、地图叠加层）
│   └── components/
│       ├── HeaderBar.vue       标题 / 指标胶囊 / 实时时钟
│       ├── KpiPanel.vue        全市实况四指标（由点位数据计算）
│       ├── StationList.vue     21 站点列表（按气温排序 + 强度条）
│       ├── TrendChart.vue      逐档平均气温趋势（SVG）
│       ├── MapPanel.vue        MapLibre 地图 + 热力层 + DOM 点位 + 选中卡
│       ├── TimelineBar.vue     采集档位时间轴
│       ├── ForecastPanel.vue   七日预报（温度柱 + 天气图标）
│       ├── RankPanel.vue       偏高 / 偏低 TOP5
│       ├── PipelinePanel.vue   数据链路状态
│       └── WeatherIcon.vue     天气图标（内联 SVG，无图标字体依赖）
├── preview.png                 设计稿 1920×1080
├── preview@2x.png              高清 3840×2160
├── preview-grid.png            接入格点色斑后的实拍（1120 格点场）
├── preview-live-grid.png       线上实拍（192.168.1.8，22:00 场，-15.9~-3.4℃）
└── dist/                       构建产物（npm run build）
```

## 开发与构建

```bash
npm install          # 首次
npm run dev          # http://localhost:5173 ，/api 代理到 192.168.1.8:8081
npm run build        # 产物在 dist/
npm run preview      # 本地预览 dist（同样带 /api 代理）
```

代理目标可覆盖：

```powershell
$env:VITE_API_PROXY = "http://127.0.0.1:8081"
npm run dev
```

头部右侧「返回后台」按钮：优先跳回来源页（`document.referrer`），没有来源时走浏览器历史返回，
再退回后台地址；后台地址默认 `/admin/`，可用 `VITE_ADMIN_URL` 覆盖：

```powershell
$env:VITE_ADMIN_URL = "http://192.168.1.8/admin/"
npm run build
```

## 数据对接

`src/api/weather.js` 启动即请求两个接口：

| 接口 | 用途 |
|---|---|
| `GET /api/weather/current` | 取最新一档（按 `dataTime` 归并）→ 地图点位、KPI、排行、列表 |
| `GET /api/weather/daily?locationCode=130102` | 取 7 天预报 → 右侧预报面板 |
| `GET /api/weather/grid?variable=temperature_2m` | 最新一场格点场（nx×ny + 一维数组）→ 地图色斑与图例 |

格点接口单独封装在 `src/api/grid.js`：404 / 超时都返回 `null`，地图照常显示点位，只把「格点」徽标置灰，
不会因为上游没出数把整屏拖回快照。

- 每 60 秒重新拉取一次（`App.vue`）
- 请求失败或 4 秒超时 → 自动回退 `src/data/mock.js` 快照，页头状态由 `DATA LIVE` 变为 `SNAPSHOT`
- 跨域部署时给后端加 `@CrossOrigin`，或设置 `VITE_API_BASE` 指向完整后端地址

## 设计约定

- **尺寸与适配**：舞台高度恒为 1080，左右两列各 400 固定，中间列 `minmax(560px, 1fr)` 弹性；
  `App.vue` 按窗口高度算缩放比，再用「窗口宽 ÷ 缩放比」反算舞台宽度——于是**横向、纵向都铺满**，
  多出来的宽度全给中间的地图列。宽度限制在 1366–3840，竖屏等极端比例自动退化为居中留边而不是被裁切。
  实测：1920×1080 / 2560×1440 / 1366×768 / 1920×1200（16:10）/ 3840×2160 下左右留边均为 0px。
- **头部**：四个指标全部由数据驱动（监测点位 / 观测档位 / 全市均温 / 数据完整率 + 主导天气站数），
  右侧为实时时钟与 `DATA LIVE` / `SNAPSHOT` 状态，底部一条当日时间进度条（按秒推进）
- **地图全屏**：地图右上角按钮切换「铺满大屏主区（保留头部）」，切换后自动 `map.resize()`
  并按新尺寸重新适配市域视野；再点恢复原布局
- **图层控制**：地图右上角图层按钮展开面板——底图三选一（**卫星为默认** / 暗灰 / 浅灰，均为 Esri 免 key 服务），
  叠加层五个开关（**格点色斑**、区县气温填色、区县边界、监测点位、市界轮廓）+ 格点要素单选（气温/湿度/降水/风速/气压）。
  切换底图只改 source tiles 与 raster paint，不重建地图；切换要素只重画色斑 canvas，不重建图层
- **双击区县看预报**：双击地图上任意区县 → `el-dialog` 弹出该区县 7 天预报（要素：周几/日期、天气图标、
  最高最低温、温度柱、降水概率、日出日落）。数据按需请求 `/api/weather/daily?locationCode=…`，同区县二次打开走内存缓存。
  为免与双击抢事件，地图自带的 `doubleClickZoom` 已关闭
- **时间轴可点击**：中间底部的采集档位节点可点，点击后**整屏切换到该档数据**——时间轴高亮、KPI 的观测时间与全市均温、
  区县实况列表、地图点位数值与区县填色、气温排行、头部均温一起更新。它与「区县实况」的时间下拉共享同一个 `selectedTime`，
  两边任一处切换都保持同步；默认选中最新档
- **温度色阶**：`−2℃ #2f7fe0 → 0℃ #22d3ee → 1℃ #7ee0c8 → 2℃ #fbbf24 → 3℃ #fb923c`，地图热力、点位、列表强度条、排行共用同一套。
  格点色斑**不共用**这套：它是连续场，另有一套气象色阶（见下节）
- **地图叠加层**：区县 choropleth（气温自适应色阶）+ 边界描边 + hover 高亮 + 点击联动详情卡；底图源见下方「底图」说明，再叠网格与径向遮罩
- **底图**：Esri `World_Dark_Gray_Base`（免 key、原生暗色），失败依次退到 OSM 德国镜像 / OSM 官方（浅色源用 `invert` 反相成暗色），全部失败进入离线色块模式
- **视野适配**：按 Web Mercator 自行计算 zoom 后 `jumpTo`（`map.fitBounds` 的 padding 在本版本会多算一倍，视野偏大约一倍）
- **点位标注**：`maplibregl.Marker` 挂 DOM 元素，因此可以显示中文地名与温度气泡；中心城区 4 个区只显示圆点，避免标签重叠

## 格点色斑（网格数据）· 已下线

> **2026-12-15 下线说明**
>
> 本节描述的色斑能力已随后端格点链路一起移除：`api/grid.js`、`utils/gridScale.js`、
> `layers/GridOverlay.js`、`components/GridLegend.vue` 四个文件已删除，
> 地图右侧竖栏不再有「格点」按钮，图层弹层也去掉了「格点色斑」项，
> 时间轴实况/预报切换保留但不与色斑联动。
> 后端改用 ECMWF 网格文件（GRIB）解析后，再重新接入连续场渲染。
> 下文保留作为历史实现记录。

点位是「22 个区县各一个值」，格点是「整片区域每 5km 一个值」。后者才能画出连续分布，
所以地图上两套东西同时存在：**色斑表达连续场，点位标注表达实测点**。

![格点色斑](preview-grid.png)

### 数据形态

后端一次给一维数组 + 网格元数据，前端自己还原二维场：

```json
{
  "variable": "temperature_2m", "label": "气温", "unit": "℃", "dataTime": "2026-12-14T21:00",
  "minLon": 113.525, "minLat": 37.435, "maxLon": 115.483, "maxLat": 38.763,
  "nx": 40, "ny": 28, "dx": 0.050205, "dy": 0.049185,
  "minValue": 1.0, "maxValue": 13.0, "avgValue": 7.0, "validCount": 1120,
  "values": [7.0, 7.2, 7.3, "…共 1120 个", null]
}
```

- 下标 = `row * nx + col`，`row 0` 是最南一行、`col 0` 是最西一列（与后端 `weather_grid.grid_data` 一致）
- 缺测是 `null`，渲染前用全场均值补齐（格点缺测极少，视觉误差可忽略）

### 渲染管线（`src/layers/GridOverlay.js`）

```
一维场 ──①── 灰度小图 nx×ny（一格一像素，行 0 画在最底行）
       ──②── 放大 K 倍（浏览器双线性插值 → 光滑色斑，K 由像素上限 150 万反算）
       ──③── 灰度 → 色阶（256 级 LUT，逐像素只查表，整幅约 40ms）
       ──④── 市域遮罩（用已加载的区县矢量几何构造 Path2D，1.4px 模糊做柔边）
       ──⑤── canvas.toDataURL → image source（西北/东北/东南/西南 + bbox）
```

- **用 image source 而不是 canvas overlay 同步重绘**：贴图交给 MapLibre，平移缩放不重绘、不掉帧；
  注意 **image source 必须配 `raster` 图层**，MapLibre 4 没有 `image` 图层类型（写错会直接被 style 校验拒绝）
- **换图用 `source.updateImage({url, coordinates})`**，不 remove/add，避免闪烁；老版本无此方法时才重建 source
- **市域遮罩**：区县瓦片是异步加载的，首帧可能拿不到几何，此时整块矩形铺；地图 `idle` 事件里再补一次
  （最多尝试 3 次），拿到 ≥15 个区县就把裁剪路径缓存下来，缩放到别的视野也不会丢
- **图层顺序**：`bg → 底图 → 区县填色 → 格点色斑 → 区县边界 → 点位`，色斑压在填色之上、边界之下

### 色阶窗口（为什么不是固定色阶）

气温色阶固定跨 `-30~40℃`，冬季实际只有十几度，全挤在中间两三个色号里 —— 一片模糊。
所以 `utils/gridScale.js` 给每个要素定义了**自适应窗口**：以场次 `min~max` 为中点，至少张开 `window` 度，
再夹到 `hard` 硬边界内。本次降水和风向不做窗口（降水必须按绝对量分级）。

| 要素 | 色阶跨度 | 窗口策略 |
|---|---|---|
| 气温 | -30 ~ 40℃ | 至少 18℃，夹在 -30~42 |
| 相对湿度 | 0 ~ 100% | 至少 40%，夹在 0~100 |
| 降水量 | 0 ~ 30mm | 固定，不做窗口；≤0.05mm 处透明 |
| 风速 | 0 ~ 80km/h | 至少 24km/h，夹在 0~90 |
| 海平面气压 | 970 ~ 1040hPa | 至少 20hPa，夹在 970~1040 |

图例（`GridLegend.vue`）与图层调用**同一个** `resolveWindow()`，刻度显示的就是当前窗口的上下界，
所以图例和肉眼看到的色斑永远一致。

### 与区县填色的关系

两套色阶叠在一起会互相污染，所以格点在场的区县填色会退成薄层：
`fill-opacity` 从 `0.62/0.82/0.94`（默认/hover/选中）压到 `0.1/0.34/0.42`，
保留选中与 hover 的强调，连续分布交给色斑。格点关掉后自动恢复。

## 行政区划数据

**全部来自 martin 矢量瓦片**，前端不再携带任何区划几何（改动边界不需要重新发版）。

| 项 | 说明 |
|---|---|
| 瓦片地址 | `/tiles/county_boundary/{z}/{x}/{y}`，nginx 反代到 `martin:3000` |
| 数据表 | `public.county_boundary`（22 行）、`public.city_boundary`（1 行市界） |
| 属性 | `adcode / name / level / center / site`，前端按 `adcode` 匹配温度 |
| 着色 | 瓦片里没有温度字段，用 `['match', ['get','adcode'], …]` 按区县注入自适应色阶 |
| 选中高亮 | `promoteId: 'adcode'` + `setFeatureState({selected:true})`，由 fill/line 的 paint 表达式渲染，不需要额外几何 |
| 视野 | 常量 `CITY_BBOX`（22 个区县并集的实测外框），见 `MapPanel.vue` |
| 缓存 | `/tiles/` 走 nginx `max-age=300`，改库后 5 分钟内生效 |
| 可用性 | 每 2 秒轮询 `queryRenderedFeatures`，16 秒仍无要素才把徽标切成 `TILES UNAVAILABLE` |

数据管道（与前端解耦）：DataV GeoAtlas → `node scripts/prepare-districts.mjs` → `build/districts/*.geojson` → `node scripts/export-districts-sql.mjs` → PostGIS → martin。
`build/districts/` 是导出中间产物，已加入 `.gitignore`。

> 正式对外发布建议核实数据许可；对边界精度要求高时改用天地图（需 key）或国家基础地理信息中心
> 1:100 万行政区划数据（需申请）。

## 运维脚本

```bash
node scripts/prepare-districts.mjs               # 拉 DataV 边界 → build/districts/*.geojson
node scripts/export-districts-sql.mjs            # 生成 PostGIS 导入 SQL（交给 martin 出瓦片）
node scripts/state-map.mjs http://192.168.1.8/   # 读线上地图状态：class / 滤镜 / 瓦片源 / 填充 / zoom
node scripts/check-header.mjs http://192.168.1.8/ # 检查头部布局是否溢出、指标取值
node scripts/verify-offline.mjs http://192.168.1.8/  # 屏蔽全部瓦片域名，验证离线色块模式
node scripts/verify-tiles.mjs http://192.168.1.8/    # 验证前端确实走 martin 矢量瓦片
node scripts/check-fullscreen.mjs http://192.168.1.8/  # 验证地图全屏按钮的尺寸与 toggle
node scripts/check-size.mjs http://192.168.1.8/        # 多分辨率下测舞台缩放与左右留边
node scripts/check-layers.mjs http://192.168.1.8/      # 验证图层控制：面板、底图切换、叠加层开关
node scripts/check-dblclick.mjs http://192.168.1.8/    # 验证双击区县弹出 7 天预报
node scripts/shot-wide.mjs http://192.168.1.8/ preview-wide.png 3440 1440   # 指定视口截图
node scripts/final-shot.mjs http://192.168.1.8/ preview.png 1   # 等渲染完成后截图（1=1x，2=2x）
```

## 注意事项

- 底图瓦片来自 Esri / OSM 公共服务（需公网）。内网大屏请替换 `MapPanel.vue` 里的 `TILE_SOURCES`：天地图（需 key）或自建 PMTiles
- **不要再接 CARTO**：`basemaps.cartocdn.com` 现在要求 API key，旧路径返回 HTTP 200 + 一张「API key required」占位图（256×256、仅 16 色），状态码正常导致 error 兜底根本不会触发
- Esri 瓦片路径顺序是 `{z}/{y}/{x}`（y 在 x 前），最大只到 z16
- 市域轮廓 `CITY_HULL` 是示意多边形，不是实测行政边界；要精确边界需引入 GeoJSON 行政区划数据
