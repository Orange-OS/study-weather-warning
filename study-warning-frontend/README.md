# study-warning-frontend

石家庄市气象监测与预警大屏，**Vue 3 + Vite + MapLibre GL JS**，由 `autofit.js` 按 1920×1080 设计稿等比缩放适配任意屏幕。

当前入口为 `/login` 登录页与 `/portal` 业务门户，登录由后端 Sa-Token 校验；除登录页外所有页面都要求登录，后台管理页还需要角色授予菜单和权限。

## 技术栈

| 项 | 版本 | 用途 |
|---|---|---|
| Vue | 3.5 | 组合式 API（`<script setup>`），组件化拆分面板 |
| Vue Router | 4.6 | History 路由：门户 `/portal`、大屏 `/dashboard`、后台色卡 `/admin/color-scales`、三维地图 `/weather-3d` |
| Vite | 6 | 开发服务器 / 构建，`/api` 代理到后端 |
| MapLibre GL JS | 4.7 | 中间地图、热力层、点位标注 |
| CesiumJS | 1.148 | 独立三维气象页的卫星地球、区县面与站点图层 |
| Element Plus | 2.14 | 交互控件（按钮/浮层/单选/复选/标签/提示），按需引入 + 暗色主题定制 |
| autofit.js | 3.2 | 全站 1920×1080 设计稿等比缩放适配 |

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
│   ├── main.js                 挂载点、路由安装、Cesium 资源根路径
│   ├── App.vue                 RouterView 出口
│   ├── router/index.js         路由与登录/菜单/权限守卫
│   ├── auth/                   令牌存储、会话状态、权限判断与回跳校验
│   ├── views/LoginView.vue     登录页（调用后端登录、记住登录状态）
│   ├── views/ChangePasswordView.vue 首次登录/被重置后的强制改密页
│   ├── views/admin/            后台壳层、用户/角色/菜单/权限与色卡管理页
│   ├── views/PortalPage.vue    业务门户（顶栏 + 大屏入口 + 业务模块 + 状态栏）
│   ├── views/DashboardView.vue 大屏骨架 + 60s 轮询
│   ├── cesium/                 Cesium 三维地图页与场景代码
│   ├── api/http.js             统一请求封装：Bearer 令牌、401 跳转与错误解析
│   ├── api/auth.js / system.js 认证与系统管理接口
│   ├── api/weather.js          天气接口封装（失败回退快照）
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
│       ├── WeatherIcon.vue     天气图标（内联 SVG，无图标字体依赖）
│       └── console/ConsoleIcon.vue  登录页 / 门户线性图标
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

### 登录页与业务门户

- `/login` 为系统入口：账号 / 密码由后端校验，支持密码显隐与「记住登录状态」；登录成功后令牌按选项存 `sessionStorage`（记住时为 `localStorage`），首次登录或密码被重置时强制进入 `/change-password`
- 路由守卫在进入页面前调用 `GET /api/auth/me`，未登录跳登录页、已被禁用或令牌失效统一清理登录态，缺少菜单或权限跳 `/403`
- 后台侧栏由 `/api/auth/me` 返回的菜单树生成，按钮按当前权限集合显示；菜单列被停用时只在页面刷新/重新拉取当前用户后变化
- 门户“大屏中心”卡片由 `SCREEN` 作用域的菜单生成：名称、图标、排序、启停和角色可见性都在“菜单管理 → 大屏菜单”中配置；无路由的入口作为待接入卡片展示。`dashboard` 路由同时要求当前账号拥有对应的大屏菜单。
- `/portal` 是系统导航页，按方案三设计稿布局：顶栏为局徽 / 系统名 / 主导航 / 天气 / 实时时钟 / 用户，
  中部为系统标题与四个大屏入口，下部为两行八列业务模块，底部为运行状态与版本栏
- 门户跳转：三张大屏中「气象监测大屏」进入 `/dashboard`，业务模块中「色卡管理」进入 `/admin/color-scales`；
  预警指挥大屏、气象服务大屏、新增大屏和其余业务模块暂以提示告知「将在后续阶段接入」
- 顶栏「监测预警」同样进入 `/dashboard`，其余主导航项与「全部模块」暂时只给提示
- 全站（登录页、门户、大屏、后台）统一由 `main.js` 中的 `autofit.js` 按 1920×1080 设计稿等比缩放，
  非 16:9 窗口由舞台宽/高向外延展铺满，不再由页面各自监听 resize 计算缩放
- 门户只使用一张整页背景切图 `portal-bg.png`（1920×1080，太行山须弥塔 + 赵州桥水面），作为舞台第一层
  `position:absolute; inset:0; width:100%; height:100%; object-fit:cover; z-index:0` 铺满，随舞台一起缩放；
  登录页背景也使用同一张 `portal-bg.png`
- 标题、导航、卡片、状态栏全部由代码绘制并叠在背景之上，卡片底色 `rgba(10,22,36,.72)` 半透明；
  不拼接顶部带 / 底部带，不使用卡片切图或标题文字图片
- 大屏卡预览沿用三张 SVG（`screen-monitor-thumb.svg`、`screen-warning-thumb.svg`、`screen-service-thumb.svg`），
  `object-fit: cover` 铺满卡片，文字压在其上的深色渐变层
- 内容左右边距 140px，配色为深海蓝灰 `#060D16` + 气象青 `#2EB9D6`
- 本阶段不请求后端接口：天气、在线站点 22/22、今日预警发布 2 次、服务覆盖 22 个县（区）、
  版本 V3.0 等均为设计稿口径的演示值，后续接入真实数据时替换页面中的静态值；
  日期、星期与时钟为本地实时时间

头部右侧「返回后台」按钮固定通过 Vue Router 进入 `/portal` 系统导航页，不再使用来源页或浏览器历史回退。

### 色卡管理

- 色卡管理已并入后台菜单，路径为 `/admin/color-scales`，位于后台壳层内容区；左侧功能目录由页面自身按要素展示
- 保留按要素编辑、实时预览、校验与保存；旧地址 `/color-scales`、`/system`、`/system/color-scales`
  重定向到 `/admin/color-scales` 并保留 `element` 查询参数

### Cesium 三维地图页

- 路由为 `/weather-3d`，由 Vue Router 懒加载，不把 Cesium 打进原大屏首屏
- 展示当前实况的气温区县填色、22 个监测点位和温度标签，点击可查看站点详情
- 不依赖 Cesium Ion token；卫星影像不可用时仍显示区县和站点图层，接口不可用时显示内置快照
- `vite-plugin-static-copy` 把 Cesium 的 `Workers`、`ThirdParty`、`Assets`、`Widgets` 复制到 `dist/cesium-assets/`，部署时需与页面一起发布
- 原大屏地图右侧竖排工具的「三维」按钮会在新标签页打开该路由

### 路由

| 路径 | 页面 | 加载方式 |
|---|---|---|
| `/login` | 登录页（系统入口） | 路由懒加载 |
| `/portal` | 业务门户 | 路由懒加载 |
| `/dashboard` | 气象监测预警大屏 | 首屏加载 |
| `/admin/color-scales`、`/admin/color-scales?element=windSpeed` | 色卡管理（后台菜单） | 路由懒加载 |
| `/weather-3d` | 三维气象地图 | 路由懒加载 |

路由使用 HTML5 History；直接访问上述路径时由 Nginx 回退到 `index.html`。根路径 `/` 会重定向到 `/login`；旧入口 `/color-scales`、`/system`、`/system/color-scales` 重定向到 `/admin/color-scales`，`/cesium` 及其 `index.html` 重定向到 `/weather-3d`。

## 数据对接

`src/api/weather.js` 启动即请求两个接口：

| 接口 | 用途 |
|---|---|
| `GET /api/weather/current` | 取最新一档（按 `dataTime` 归并）→ 地图点位、KPI、排行、列表 |
| `GET /api/weather/daily?locationCode=130102` | 取 7 天预报 → 右侧预报面板 |
| `GET /api/weather/grid/field?fileId=…&param=…&step=…&bbox=…` | ECMWF GRIB2 网格场 → 地图色斑与图例 |

网格接口也在 `src/api/weather.js` 中（`loadGridSources / loadGridFiles / loadGridSteps / loadGridField`）：
404 / 超时返回 `null`，地图照常显示点位，只把对应徽标置灰，不会因为上游没出数把整屏拖回快照。

- 每 60 秒重新拉取一次（`views/DashboardView.vue`）
- 请求失败或 4 秒超时 → 自动回退 `src/data/mock.js` 快照，页头状态由 `DATA LIVE` 变为 `SNAPSHOT`
- 跨域部署时给后端加 `@CrossOrigin`，或设置 `VITE_API_BASE` 指向完整后端地址

## 设计约定

- **尺寸与适配**：舞台高度恒为 1080，左右两列各 400 固定，中间列 `minmax(560px, 1fr)` 弹性；
  `DashboardView.vue` 按窗口高度算缩放比，再用「窗口宽 ÷ 缩放比」反算舞台宽度——于是**横向、纵向都铺满**，
  多出来的宽度全给中间的地图列。宽度限制在 1366–3840，竖屏等极端比例自动退化为居中留边而不是被裁切。
  实测：1920×1080 / 2560×1440 / 1366×768 / 1920×1200（16:10）/ 3840×2160 下左右留边均为 0px。
- **头部**：四个指标全部由数据驱动（监测点位 / 观测档位 / 全市均温 / 数据完整率 + 主导天气站数），
  右侧为实时时钟与 `DATA LIVE` / `SNAPSHOT` 状态，底部一条当日时间进度条（按秒推进）
- **地图全屏**：地图右上角按钮切换「铺满大屏主区（保留头部）」，切换后自动 `map.resize()`
  并按新尺寸重新适配市域视野；再点恢复原布局
- **图层控制**：地图右上角图层按钮展开面板——底图三选一（**卫星为默认** / 暗灰 / 浅灰，均为 Esri 免 key 服务），
  叠加层三个开关（市界/区县界/名称、区县边界、市界轮廓）。已取消区县气温填色，区县填色命中层保持透明，只用于悬浮、点击和双击交互。
- **公路叠加**：右侧竖栏「公路」按钮展开高速 / 国道 / 省道 / 县道 / 乡道五个复选框，默认全部勾选、首次打开时才加载数据；
  高速红色、国道橙色、省道蓝色、县道绿色、乡道紫色，叠在底图之上、区县边界之下；地图上沿线路多处显示编号标签并自动避让，
  未勾选的类别连同描边一起隐藏。
  数据来自 OpenStreetMap（Overpass API），按 `highway` 与 `ref` 识别高速 / 国道 / 省道 / 县道 / 乡道；
  生成后以静态 GeoJSON 随前端发布，运行时不依赖 Overpass。
- **双击区县看预报**：双击地图上任意区县 → `el-dialog` 弹出该区县 7 天预报（要素：周几/日期、天气图标、
  最高最低温、温度柱、降水概率、日出日落）。数据按需请求 `/api/weather/daily?locationCode=…`，同区县二次打开走内存缓存。
  为免与双击抢事件，地图自带的 `doubleClickZoom` 已关闭
- **时间轴可点击**：中间底部的采集档位节点可点，点击后**整屏切换到该档数据**——时间轴高亮、KPI 的观测时间与全市均温、
  区县实况列表、地图点位数值、实况色斑/网格数值、气温排行、头部均温一起更新。它与「区县实况」的时间下拉共享同一个 `selectedTime`，
  两边任一处切换都保持同步；默认选中最新档
- **温度色阶**：`−2℃ #2f7fe0 → 0℃ #22d3ee → 1℃ #7ee0c8 → 2℃ #fbbf24 → 3℃ #fb923c`，点位、列表强度条、排行共用同一套。
  实况色斑沿用当前要素色卡；预报色斑使用独立的气象色阶（见下节）
- **地图叠加层**：边界描边 + hover 提示 + 点击联动详情卡；底图源见下方「底图」说明，再叠网格与径向遮罩
- **底图**：Esri `World_Dark_Gray_Base`（免 key、原生暗色），失败依次退到 OSM 德国镜像 / OSM 官方（浅色源用 `invert` 反相成暗色），全部失败进入离线色块模式
- **视野适配**：按 Web Mercator 自行计算 zoom 后 `jumpTo`（`map.fitBounds` 的 padding 在本版本会多算一倍，视野偏大约一倍）
- **点位标注**：`maplibregl.Marker` 挂 DOM 元素，因此可以显示中文地名与温度气泡；中心城区 4 个区只显示圆点，避免标签重叠

## 网格与色斑叠加

地图右侧竖栏拆成「网格」与「色斑」两个开关，都不再弹出选择面板。「网格」控制市域内节点的数值标签，「色斑」控制连续填色图层，两者可单独或同时打开。

- **实况模式**：点击「网格」或「色斑」后，用当前时次各站点实况（当前要素）做 IDW 插值生成 0.25° 规则网格；当前实况时次或要素变化时自动重算。色斑沿用当前要素色卡和站点色域，图例仍显示站点要素色阶。
- **预报模式**：网格场直接使用「预报」里的数据源、起报时间与要素，时次跟随底部时间轴；数据来自 `/api/weather/grid/field`，按 `fileId + param + step` 缓存。
- **模式切换**：从实况切到预报或反向切换时，两个网格图层都先隐藏；需要在目标模式下重新点「网格」或「色斑」。
- **渲染**：`layers/GridOverlay.js` 按 Web Mercator 像素还原经纬度，用 `utils/gridSampling.js` 双线性插值数值，缺测像素保持透明；结果画进 canvas，用已加载的区县矢量裁出市域轮廓，再作为 image source + raster 图层叠加。落在市域内的网格节点另用小号数值标签标出。
- **预报要素白名单**：`config/gridParams.js` 给支持叠加的预报要素配置独立色阶；不支持的预报要素只提示、不绘制，不自动改写预报选择。

## 界面字体

界面基础字体为小米官方 **MiSans VF** 可变字体，字体文件位于 `src/assets/fonts/misans/MiSansVF.ttf`，通过 `src/styles/fonts.css` 声明为 `MiSans` 字体族（实测 `wght` 轴范围 150–700），并由主大屏、后台和 Cesium 三个入口引入。`body` 与 Element Plus 的 `--el-font-family` 优先使用 MiSans，`.num` 数字专用字体保持 `DIN Alternate/Bahnschrift`。

字体来源：[MiSans 官方下载页](https://hyperos.mi.com/font/zh/download/)。文件保持官方原样，未做子集化或格式转换；许可说明见 `src/assets/fonts/misans/NOTICE.txt`，主大屏右下角数据说明中也标注了「字体 MiSans」。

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

## 公路数据

地图右侧「公路」图层使用 [OpenStreetMap](https://www.openstreetmap.org/copyright) 的公路数据（ODbL 1.0），
由 `node scripts/prepare-roads.mjs` 通过 Overpass API 拉取石家庄市域内：

- 高速：`highway=motorway` 主线（不取匝道）
- 国道 / 省道 / 县道 / 乡道：`ref` 为 `G101–G399`、`S101–S399`、`X`、`Y` 的干线道路

上述道路经 Douglas-Peucker 抽稀后写入 `public/data/shijiazhuang-roads.geojson`（约 670 KB）。

- 每条线仅保留 `kind / ref / label / name / highway` 属性，`kind` 为 `expressway`、`national`、`provincial`、`county` 或 `township`
- 同时带多个等级编号的路段会按类别拆开，便于分别勾选
- 数据文件随前端构建发布，浏览器不直接请求 Overpass；需要更新路网时重新执行脚本并发布
- 脚本会按顺序尝试 Overpass 公共实例；也可用 `OVERPASS_DATA=<已保存的 JSON>` 离线生成

## 运维脚本

```bash
node scripts/prepare-districts.mjs               # 拉 DataV 边界 → build/districts/*.geojson
node scripts/export-districts-sql.mjs            # 生成 PostGIS 导入 SQL（交给 martin 出瓦片）
node scripts/prepare-roads.mjs                   # 拉 OSM 高速 / 国省县乡道 → public/data/shijiazhuang-roads.geojson
node scripts/state-map.mjs http://192.168.1.8/   # 读线上地图状态：class / 滤镜 / 瓦片源 / 填充 / zoom
node scripts/check-header.mjs http://192.168.1.8/ # 检查头部布局是否溢出、指标取值
node scripts/verify-tiles.mjs http://192.168.1.8/    # 验证前端确实走 martin 矢量瓦片
node scripts/check-size.mjs http://192.168.1.8/        # 多分辨率下测舞台缩放与左右留边
node scripts/check-layers.mjs http://192.168.1.8/      # 验证图层控制：面板、底图切换、叠加层开关
node scripts/check-dblclick.mjs http://192.168.1.8/    # 验证双击区县弹出 7 天预报
node scripts/shot-wide.mjs http://192.168.1.8/ preview-wide.png 3440 1440   # 指定视口截图（输出目录已忽略）
node scripts/final-shot.mjs http://192.168.1.8/ preview.png 1   # 等渲染完成后截图（1=1x，2=2x，输出不入库）
```

## 注意事项

- 底图瓦片来自 Esri / OSM 公共服务（需公网）。内网大屏请替换 `MapPanel.vue` 里的 `TILE_SOURCES`：天地图（需 key）或自建 PMTiles
- **不要再接 CARTO**：`basemaps.cartocdn.com` 现在要求 API key，旧路径返回 HTTP 200 + 一张「API key required」占位图（256×256、仅 16 色），状态码正常导致 error 兜底根本不会触发
- Esri 瓦片路径顺序是 `{z}/{y}/{x}`（y 在 x 前），最大只到 z16
- 市域轮廓 `CITY_HULL` 是示意多边形，不是实测行政边界；要精确边界需引入 GeoJSON 行政区划数据
