# 网格插值与色斑 GeoJSON 服务

这是一个独立的 Python HTTP 服务：请求中直接提交离散站点或规则网格，按指定方法插值到目标经纬网，再按色阶切成填色多边形，以 GeoJSON 返回。输入输出都在 HTTP 正文中完成，没有 CSV、文件上传、任务落盘或数据库。

## 启动

需要 Python 3.10 或更高版本。

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -e ".[dev]"
weather-grid --host 127.0.0.1 --port 8000
```

也可以直接运行 `uvicorn weather_grid.api:app --host 0.0.0.0 --port 8000`。启动后：

- 接口文档：`http://127.0.0.1:8000/docs`
- 存活检查：`GET http://127.0.0.1:8000/healthz`
- 出图接口：`POST http://127.0.0.1:8000/api/v1/filled-contours`

提交完整示例：

```powershell
curl.exe -X POST http://127.0.0.1:8000/api/v1/filled-contours `
  -H "Content-Type: application/json" `
  --data-binary "@examples/stations-idw.json" `
  -o result.geojson
```

```bash
curl -X POST http://127.0.0.1:8000/api/v1/filled-contours \
  -H "Content-Type: application/json" \
  --data-binary @examples/grid-bilinear.json \
  -o result.geojson
```

成功响应为 `application/geo+json`，没有包装层或下载链接。客户端支持时响应使用 gzip。`examples/` 下还有带裁剪面的 RBF 请求。示例数据只用于演示，不是实际站点或行政区边界。

## 请求

请求由五个顶层字段组成，未知字段会被拒绝。

```json
{
  "source": {
    "type": "stations",
    "points": [
      {"id": "S1", "lon": 114.0, "lat": 37.7, "value": 5.2},
      {"id": "S2", "lon": 114.5, "lat": 38.0, "value": 7.1},
      {"id": "S3", "lon": 114.1, "lat": 38.4, "value": 4.4}
    ]
  },
  "grid": {"bbox": [113.9, 37.6, 114.6, 38.5], "step": 0.05},
  "interpolation": {"case": "linear"},
  "palette": {
    "name": "temperature",
    "unit": "°C",
    "bands": [
      {"min": null, "max": 4, "color": "#4575b4"},
      {"min": 4, "max": 6, "color": "#fee090"},
      {"min": 6, "max": null, "color": "#d73027"}
    ]
  },
  "clip": null
}
```

### 数据源

`source.type` 为 `stations` 时，`points` 是站点数组：

- `lon`、`lat` 是 WGS84 经纬度，`value` 是观测值，三者都是有限的 JSON 数字。
- `id` 可省略，仅用于业务标识；插值按坐标识别站点，同一经纬度出现两次会返回 422。
- 没有观测值的站点直接不放进数组。接口不会把 `null` 值当作缺失站点跳过。

`source.type` 为 `grid` 时：

```json
{
  "type": "grid",
  "lon": [113.5, 114.0, 114.5],
  "lat": [38.0, 38.5],
  "values": [[1.0, 2.0, 3.0], [4.0, null, 6.0]]
}
```

`lon`、`lat` 各自严格单调，升序或降序都可；`values` 的行对应 `lat`、列对应 `lon`，形状必须完全匹配。缺失网格值是 `null`。网格来源不做源范围外的计算。

### 目标网格

`bbox` 固定为 `[west, south, east, north]`，经度范围不能绕到日期的另一侧。`step` 与 `size` 必须给一个：

- `step` 是单个经纬度步长，或 `[dx, dy]`，单位是度。服务让实际节点覆盖完整 `bbox`，节点数向上取整后均分范围，所以实际步长不会大于申请的步长。返回的 `metadata.grid.step` 是实际步长。
- `size` 是 `[lon节点数, lat节点数]`，两者至少为 2。

变量顺序始终是 `values[lat, lon]`，纬度和经度轴包含 `bbox` 的两端。

### 插值方法

`interpolation.case` 选择方法，参数随方法变化。

| 来源 | `case` | 行为 | 参数 |
|---|---|---|---|
| stations | `nearest` | 取最近有效站点 | `searchRadiusKm`、`extrapolate` |
| stations | `idw` | 距离反比加权，默认幂次 2 | `power`、`searchRadiusKm`、`neighbors`、`extrapolate` |
| stations | `linear` | Delaunay 三角面内线性插值 | 无 |
| stations | `cubic` | 三角面内分段三次插值，面内一阶连续 | 无 |
| stations | `rbf` | 径向基函数插值 | `kernel`、`smoothing`、`epsilon`、`neighbors`、`extrapolate` |
| grid | `nearest` | 取最近源网格节点 | 无 |
| grid | `bilinear` | 双线性插值 | 无 |

站点方法在局部等距投影的米制坐标中计算距离和三角网，搜索半径单位是 km。`neighbors` 只保留最近的若干个站点；IDW 同时给半径时，先选出半径内的站点，再在其中取最近若干个。IDW 命中站点时直接取观测值，不会因零距离产生除零。

站点方法默认只填站点凸包。`idw`、`nearest`、`rbf` 可以设置 `"extrapolate": true` 计算凸包外的目标节点；IDW 和最近邻的搜索半径仍然生效。`linear`、`cubic` 只按三角网定义，不能开外推，带上该字段会作为未知字段校验失败。

RBF 的 `kernel` 可取 `thin_plate_spline`（默认）、`linear`、`cubic`、`quintic`、`multiquadric`、`inverse_multiquadric`、`inverse_quadratic`、`gaussian`。`epsilon` 只用于后四种带尺度的核。`smoothing` 默认 0，此时结果穿过观测值；给正值会放松插值条件。`neighbors` 为空时用全部站点求解，给出 3 个以上时按每个目标点的邻域求解。邻域模式可能因邻域切换而出现不连续。

`cubic` 和 RBF 可能出现超出观测值范围的过冲，外推时更明显。服务保留计算值，只按色阶判断是否生成面，不会截回观测值的首尾范围。

`searchRadiusKm` 超出所有站点时该节点为缺失值。网格来源的 `nearest` 只按源节点最近值取值，不接受搜索半径或外推开关。网格来源的双线性插值在所需节点含 `null` 时也返回缺失，不在缺口上跨过去补值。

### 色阶

色带在请求中定义，服务不把颜色绑定到具体要素名。每带含 `min`、`max`、`color` 和可选 `label`：

- `color` 是 `#rrggbb`。
- 区间是左闭右开 `[min, max)`。只有首带的 `min` 可以用 `null`，只有末带的 `max` 可以用 `null`。
- 色带按数值递增排列，不能重叠；相邻带可以首尾相接，也可以留空。留空范围的值不填色。
- 整个三角面恒等于一个带的上界时，它只属于下一带，不会同时出现在两个带里。
- 没写 `label` 时自动生成，例如 `[4, 6)`、`< 4`、`>= 6`。

`clip` 可为 `null`，或 GeoJSON 的 Polygon、MultiPolygon、外层 Feature。只接受一个面要素，坐标范围和面有效性在计算前检查。裁剪在插值和分带并集之后进行，不改变插值结果。

## 响应

响应是 FeatureCollection，每个有面积的色带对应一个 Feature。几何为 Polygon 或 MultiPolygon；外环逆时针、内环顺时针。坐标按 `[lon, lat]` 写入，CRS 遵循 RFC 7946 的 WGS84 约定。

```json
{
  "type": "FeatureCollection",
  "features": [
    {
      "type": "Feature",
      "id": "band-0",
      "properties": {
        "bandIndex": 0,
        "lower": null,
        "upper": 4,
        "color": "#4575b4",
        "label": "< 4"
      },
      "geometry": {"type": "Polygon", "coordinates": []}
    }
  ],
  "metadata": {
    "schemaVersion": 1,
    "sourceType": "stations",
    "interpolation": {
      "case": "idw",
      "power": 2.0,
      "searchRadiusKm": 80.0,
      "neighbors": null,
      "extrapolate": true,
      "coverage": "target-grid"
    },
    "grid": {
      "bbox": [113.95, 37.75, 115.05, 38.6],
      "size": [23, 18],
      "step": [0.05, 0.05],
      "validNodes": 414,
      "totalNodes": 414
    },
    "palette": {"name": "temperature", "unit": "°C"},
    "bands": [{"bandIndex": 0, "hasGeometry": true}]
  }
}
```

`metadata.interpolation` 是实际采用的参数，`metadata.grid` 是实际节点和步长，`metadata.bands` 逐个说明色带有无几何。`coverage` 为 `stations-convex-hull`、`target-grid` 或 `source-grid-extent`。时间戳不写入响应，同一请求得到相同的字节内容。

没有有效节点、数值全部落在色阶之外或裁剪后为空时，仍返回 200 和空 `features`。缺失网格单元不生成面，不会用周围值填充；面中间的孔洞保留。

## GRIB2 网格场

除插值出图外，服务还可以按文件、要素与时次读取后端下载的 ECMWF GRIB2 台账文件，供地图网格叠加使用：

```http
POST /api/v1/grib/field
Content-Type: application/json

{
  "path": "20261217/00z/ifs/0p25/oper/20261217000000-oper-fc.grib2",
  "shortName": "2t",
  "step": 24,
  "bbox": [113.025, 36.935, 115.983, 39.263]
}
```

- `path` 是相对 `WEATHER_GRID_GRIB_ROOT` 的路径，解析后必须仍位于该目录内；目录通常以只读卷挂载后端网格数据目录。
- `shortName` 按 ecCodes 的 GRIB 短名匹配，`step` 是起报后的整小时时效，`bbox` 顺序为 `west,south,east,north`。
- 返回值为原始 GRIB 单位，规则子网格统一整理为第 0 行最南、第 0 列最西，缺测为 `null`；单位换算与展示标签由后端负责。
- 首次扫描大文件可能耗时，结果按「路径、修改时间、大小、要素、时效、bbox」做进程内有界缓存；查询节点上限为 `WEATHER_GRID_MAX_GRIB_NODES`（默认 20000）。
- 解码基于 `eccodes` Python 包（`eccodes>=2.50`），能够读取 ECMWF 使用的 CCSDS 打包场。文件损坏或格式不受支持返回 500，未找到场返回 404。

## 错误

错误响应为 `application/problem+json`：

```json
{
  "type": "urn:weather-grid:duplicate-stations",
  "title": "请求数据不符合要求",
  "status": 422,
  "detail": "站点经纬度不能重复。"
}
```

结构错误另有 `errors` 数组，含 `path`、`type`、`message`。状态码含义：

- 413：请求正文、站点数、输入网格节点数或目标网格节点数超限。
- 422：字段结构、参数组合、数据分布、裁剪面、色带或插值计算不成立。
- 429：当前进程同时在计算的请求数已满，带 `Retry-After`。
- 500：未预期的内部故障，响应不包含异常细节。

失败请求不会返回部分 GeoJSON。

## 配置与部署

| 环境变量 | 默认值 | 含义 |
|---|---:|---|
| `WEATHER_GRID_MAX_REQUEST_BYTES` | 5000000 | 正文上限，单位字节 |
| `WEATHER_GRID_MAX_STATIONS` | 50000 | 单请求站点上限 |
| `WEATHER_GRID_MAX_INPUT_GRID_NODES` | 500000 | 输入网格节点上限 |
| `WEATHER_GRID_MAX_TARGET_GRID_NODES` | 250000 | 输出网格节点上限 |
| `WEATHER_GRID_MAX_RBF_GLOBAL_STATIONS` | 2000 | 全量 RBF 的站点上限，局部模式不受此限 |
| `WEATHER_GRID_MAX_CONCURRENCY` | CPU 数 | 每个进程同时计算的请求数 |
| `WEATHER_GRID_CORS_ORIGINS` | 空 | 逗号分隔的允许来源，例如 `http://localhost:5173` |
| `WEATHER_GRID_GZIP_MIN_SIZE` | 1000 | 达到多少字节后压缩响应 |
| `WEATHER_GRID_HOST` | `0.0.0.0` | 启动命令默认监听地址 |
| `WEATHER_GRID_PORT` | 8000 | 启动命令默认端口 |
| `WEATHER_GRID_GRIB_ROOT` | 空 | GRIB2 文件根目录；容器内由只读卷挂载，例如 `/data/grid` |
| `WEATHER_GRID_MAX_GRIB_NODES` | 20000 | 单个网格场查询返回的最大节点数 |
| `WEATHER_GRID_GRIB_CACHE_SIZE` | 16 | 解码后子网格的进程内缓存条数 |

重计算在线程池执行，接口等待时健康检查仍能响应。并发槽满时直接返回 429，不排队。需要更多吞吐时用 `weather-grid --workers N` 启动多个 Uvicorn 进程，并限制单进程并发。同步接口在客户端断开后仍会完成已经开始的纯计算，适合受控规模的即时出图。

```bash
docker build -t study-warning-grid-py .
docker run --rm -p 8000:8000 -e WEATHER_GRID_CORS_ORIGINS=http://localhost:5173 study-warning-grid-py
```

容器以非 root 用户运行一个 Uvicorn 进程。本服务不做鉴权或跨请求任务存储；插值结果不缓存，GRIB 子网格按配置做进程内有界缓存。

### 测试服部署

测试服 `192.168.1.8` 上的目录为 `/opt/study-weather-grid`，容器名 `study-weather-grid`，映射端口 `8082`：

- 接口：`http://192.168.1.8:8082/api/v1/filled-contours`、`http://192.168.1.8:8082/api/v1/grib/field`
- 文档：`http://192.168.1.8:8082/docs`
- 存活检查：`http://192.168.1.8:8082/healthz`

测试服与其他项目共用内存，[docker-compose.yaml](docker-compose.yaml) 把目标网格限制为 5 万节点、输入网格限制为 10 万节点、同时计算数限制为 1，容器内存上限 384 MB，日志保留 3 个 20 MB 文件。需要调整时改远端 `.env` 中同名环境变量，再执行 `docker compose up -d`。

从项目根目录发布：

```powershell
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1
```

脚本只打包 `Dockerfile`、`.dockerignore`、`pyproject.toml`、`README.md`、`src/` 和 `docker-compose.yaml`，上传到测试服后执行 `docker compose up -d --build` 并检查进程健康，不上传本地虚拟环境、测试或示例文件。默认使用 `~/.ssh/study_vm7` 登录；镜像和 pip 源可通过 `docker-compose.yaml` 的 `PYTHON_IMAGE`、`PIP_INDEX_URL` 覆盖。已有镜像且只改了环境变量时可用 `-SkipBuild`。

## 测试与范围

```powershell
pytest
```

测试覆盖每种插值方法、数值场还原、凸包与搜索半径、色带区间、孔洞、缺失单元、裁剪、空结果、错误格式、大小和并发限制，以及 GRIB2 子网格裁剪与缺失值处理。测试不访问网络。

插值接口只处理 WGS84 下连续经度范围的规则经纬网；GRIB2 接口按需读取规则经纬子网格。NetCDF 解码、投影重网格、跨日期变更线、面积守恒重采样和地图渲染不在这个服务中。接入其他网格文件时，先转换成规则 `lon`、`lat`、`values` 再提交，插值选项、色带和 GeoJSON 的结构保持不变。
