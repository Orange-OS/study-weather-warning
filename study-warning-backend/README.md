# study-warning-backend

Spring 自带定时任务（`@Scheduled`）定时抓取天气数据并落库，并通过 Sa-Token 提供登录、角色、菜单和权限管理的后端工程。

> 工作区总览见上级 [`../README.md`](../README.md)；前端大屏在 [`../study-warning-frontend`](../study-warning-frontend)。

## 技术栈

| 项 | 版本 | 说明 |
|---|---|---|
| JDK | 1.8 | 本机 1.8.0_361，因此 Spring Boot 只能停在 2.7.x |
| Spring Boot | 2.7.18 | `@EnableScheduling` + `@Scheduled` 实现定时任务 |
| MyBatis-Plus | 3.5.12 | 内置 `ON DUPLICATE KEY UPDATE` 幂等写入 |
| MySQL | 5.7.41 | 库名 `weather_warning` |
| HTTP 客户端 | Spring `RestTemplate` | 不引入第三方 HTTP 库 |
| Sa-Token | 1.40.0 | 登录态与接口权限校验 |
| Spring Security Crypto | 5.7.x | 仅用于 BCrypt 密码摘要，不启用 Security 过滤器链 |

## 数据源

[Open-Meteo](https://open-meteo.com/en/docs) —— 免费、无需注册、无需 Key，UTF-8 JSON。

```
GET https://api.open-meteo.com/v1/forecast
    ?latitude=39.9042&longitude=116.4074
    &current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,
             weather_code,pressure_msl,wind_speed_10m,wind_direction_10m
    &daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,
           precipitation_probability_max,wind_speed_10m_max,wind_direction_10m_dominant,
           sunrise,sunset
    &timezone=Asia/Shanghai&forecast_days=7
```

- `current.time` 已按请求时区返回本地时间（如 `2026-12-13T13:30`），代码中直接 `LocalDateTime.parse`，不做二次时区换算。
- 天气码为 WMO 码，`WeatherCodeEnum` 映射成中文（0 晴 / 61 小雨 / 95 雷阵雨 …），未知码兜底「未知」。

## 数据库表

| 表 | 用途 | 唯一键（幂等依据） |
|---|---|---|
| `weather_location` | **采集地点配置（点位来源）** | `uk_code (code)` |
| `weather_current` | 天气实况快照 | `uk_loc_time (location_code, data_time)` |
| `weather_daily` | 逐日预报 | `uk_loc_date (location_code, forecast_date)` |
| `weather_grid_source` | **网格数据源 + 抓取配置**（地址/要素/步长/调度） | `uk_source_code (source_code)` |
| `weather_grid_file` | 网格文件台账（同起报多时效多要素合并为一个文件） | `uk_source_init (source_id, init_time)` |
| `sys_user` / `sys_role` | 登录账号与角色 | `username` / `code` |
| `sys_menu` / `sys_permission` | 导航菜单与按钮/接口权限定义 | `code`、`(scope, route_name)` |
| `sys_user_role` / `sys_role_menu` / `sys_role_permission` | 用户、角色、菜单、权限之间的关系 | 联合主键 |

> 原先的 `weather_grid` / `weather_grid_forecast` 两张表已随格点场下线移除（2026-12-15），
> `schema.sql` 不再建这两张表；线上如需清理：
> `DROP TABLE IF EXISTS weather_grid_forecast; DROP TABLE IF EXISTS weather_grid;`

**MySQL 全部 SQL 的唯一入口**：[`study-warning-app/src/main/resources/db/init-all.sql`](study-warning-app/src/main/resources/db/init-all.sql)
一次跑完建库 + 全部建表 + 基础角色/菜单/权限与初始管理员预置 + 网格数据源预置 + 22 个采集点位（含省直管辛集市）+ 历史非整点档清理，幂等可重复执行。

```bash
mysql -uroot -p123456 --default-character-set=utf8mb4 < study-warning-app/src/main/resources/db/init-all.sql
```

按用途拆开的同内容文件在 `study-warning-app/src/main/resources/db/` 下（单独执行某一段时用）：`schema.sql`（建库建表 + 预置）、
`init-shijiazhuang.sql`（22 个点位）、`cleanup-non-hourly-current.sql`（清历史非整点档）。

> 改 SQL 的硬性要求（见根目录 [AGENTS.md](../AGENTS.md)）：新 SQL 一律并进 `init-all.sql`，
> 同时同步对应拆分文件，两处内容必须一致；不允许新增第四个 `*.sql` 让人自己判断执行顺序。

## 采集点位（数据库驱动）

点位**不再写在配置文件里**，改为从 `weather_location` 表读取，每轮抓取前实时查库：

```sql
-- 新增/修改点位
INSERT INTO weather_location (code, name, province, city, latitude, longitude, timezone, enabled, sort_no)
VALUES ('130125', '行唐县', '河北省', '石家庄市', 38.437422, 114.552734, 'Asia/Shanghai', 1, 110)
ON DUPLICATE KEY UPDATE latitude = VALUES(latitude), longitude = VALUES(longitude);

-- 停用点位（保留历史数据）
UPDATE weather_location SET enabled = 0 WHERE code = '130125';

-- 调整采集顺序
UPDATE weather_location SET sort_no = 5 WHERE code = '130102';
```

改完表数据即生效，**不用改代码、不用重启**（下一轮 cron 自动按新点位抓取）。

| 字段 | 说明 |
|---|---|
| `code` | 主键标识，用国标行政区划代码（如 `130125`） |
| `name` / `province` / `city` | 名称与归属，入库时 `location_name` 存「市+区县」避免同名混淆 |
| `latitude` / `longitude` | WGS84 坐标 |
| `enabled` | `1` 启用 / `0` 停用 |
| `sort_no` | 采集顺序 |

当前点位：石家庄市 **8 区 + 11 县 + 3 县级市 = 22 个**。

其中辛集市 130181 自 2013 年起为河北省直管县级市，行政上不由石家庄市直接管辖，但统计用区划代码仍列在 130100 下，
前端 DataV 边界数据（`130100_full`）也把辛集计入，为保持「地图边界 = 采集点位」一一对应，这里一并采集。

## 网格文件下载（ECMWF GRIB2）

取代原 Open-Meteo 格点场：直接从 ECMWF 开放数据下载 GRIB2，**同一起报的多个时效、多个要素在落盘前就拼成一个文件**，
台账一行对应一个文件，后续本地解析只读一个入口。

### 目录与命名（实测口径）

```
[ROOT]/{yyyymmdd}/{HH}z/{model}/{resol}/{stream}/{yyyymmddHH}0000-{step}h-{stream}-{type}[-{sfc|pl}].{grib2|index}

https://data.ecmwf.int/forecasts/20261215/00z/ifs/0p25/oper/20261215000000-24h-oper-fc.grib2
https://data.ecmwf.int/forecasts/20261215/00z/ifs/0p25/oper/20261215000000-24h-oper-fc.index   ← 场的字节区间
https://data.ecmwf.int/forecasts/20261215/00z/ifs/0p1/oper/20261215000000-0h-oper-fc-sfc.grib2  ← 0.1° 分层
```

- 每个 grib2 旁边有同名 `.index`（JSON Lines，一行一个场，含 `_offset`/`_length`）：既用来判断起报是否发布完整，也用来按要素做 Range 下载。
- 0.25° 一步一个合并文件；0.1° 拆 `-sfc` / `-pl` 且晚 2 小时发布。
- `step=0` 的累积量是 224 字节空占位场，按要素过滤时直接丢弃。

### 两张表怎么分工

| 表 | 放什么 | 为什么要拆 |
|---|---|---|
| `weather_grid_source` | 源 + 配置：base_url、model、resolution、stream、data_type、init_hours、steps_spec、param_codes、poll_cron、retention_days | 后面还要接集合概率、AIFS、别家厂商，**接新源只插一行**，代码与配置都不用动 |
| `weather_grid_file` | 台账：source_id、init_time（**北京时间**）、时效范围、场数、文件路径/大小/SHA-256、状态 | 一行 = 一个合并文件；`uk_source_init` 保证同一轮重跑不会产生重复文件 |

### 一轮任务做什么

```
GridScheduleRegistry（读表注册 cron，改 poll_cron 一分钟内生效，不重启）
        │
        ▼
GridDownloadService
  1. 按 lookback_hours 回溯候选起报（按 init_hours 过滤，计算口径是 **UTC**，与 ECMWF 时次一致），从新到旧探活
  2. 末时效索引存在 ⇒ 该起报已发布完整；
     台账已有 READY 且文件还在、**且口径一致**（param_codes/steps_spec/分辨率都没改）⇒ 跳过，
     但**继续往前看**更早的起报，把漏采的完整起报补上（每轮最多 `weather.grid.max-inits-per-round` 个，默认 2）
  3. 对每个待采起报落一行 DOWNLOADING → GribMerger 合并（按 param_codes 做 Range 下载）→ 置 READY
     失败置 FAILED 留 error_msg，下一轮自动重试
  4. 按 retention_days 清理过期文件与台账行
```

合并方式是把 GRIB2 消息按「时效升序」顺序写进同一个文件（GRIB2 本身支持多消息），
ecCodes / wgrib2 / NetCDF-Java 都能直接按 step 读。要素过滤时相邻字节区间会合并成连续段，减少请求数。

> **为什么要补漏**：ECMWF `00z` 的 360h 末时效索引要到北京时间 17:30 之后才发布。
> 旧逻辑「只取最新一个完整起报」在 17:30 探活失败后会去采上一轮；等 23:30 再看时，
> 更新的 `06z` 已经完整并成为目标，`00z` 就永远轮不到了（台账里 08:00 的起报会一直缺失）。
> 现在按候选顺序逐个判断，已就绪的跳过、缺的补上，`00z` 会在 23:30 那轮和 `06z` 一起采到。

> **时区口径（容易踩）**：台账 `init_time` / `start_time` / `finish_time` 与日志一律是**北京时间**；
> URL 拼装、探活、候选起报仍按 **UTC** 计算，换算只放在 `util/GridTimes` 一处。
> 对照：`00z`=北京 08:00、`06z`=14:00、`12z`=20:00、`18z`=次日 02:00。

### 接一个新源

```sql
-- 集合概率产品：文件名里时效固定为 240/360，所以 steps_spec 就写 *:240
INSERT INTO weather_grid_source
(source_code, source_name, source_type, enabled, base_url, model, resolution, stream, data_type,
 level_files, init_hours, steps_spec, param_codes, poll_cron, retention_days, priority)
VALUES ('ECMWF_IFS_ENFO_EP', 'ECMWF 集合概率 0.25°', 'ECMWF_OPEN_DATA', 1,
        'https://data.ecmwf.int/forecasts', 'ifs', '0p25', 'enfo', 'ep',
        '', '0,6,12,18', '*:240', 'tp,10fg6,2t', '0 50 5,11,17,23 * * ?', 3, 90);
```

`param_codes` 置空（或写 `*`）即该文件全量要素；0.1° 源把 `resolution` 改成 `0p1`、`level_files` 改成 `sfc,pl`。

### 实测（2026-12-15，本机 + 虚拟机 192.168.1.8）

| 场景 | 口径 | 结果 |
|---|---|---|
| 本机 | 06z，5 个时效 × 3 要素（`2t,tp,10u`） | 14 场 / 6.33 MB / 427 s，文件结构校验通过（14 条 GRIB 消息首尾完整） |
| 虚拟机容器 | 06z，1 个时效 × 1 要素（`2t`） | 1 场 / 312 KB / 25 s，落 `/app/data/grid`（宿主机 `data/grid`） |

> **上游带宽是当前瓶颈**：实测 `data.ecmwf.int` 与 AWS 镜像都只有 **10~13 KB/s**，
> 按此速率，默认口径（14 要素 × 85 时效 ≈ 500 MB）一轮要 11 小时以上。
> 链路改善前建议先缩小口径，例如：
>
> ```sql
> -- 先跑通 3 要素 × 前 72 小时（约 72 场 ≈ 30 MB，约 40 分钟）
> UPDATE weather_grid_source
>    SET param_codes = '2t,tp,10u',
>        steps_spec  = '*:0-72/3'
>  WHERE source_code = 'ECMWF_IFS_OPER_0P25';
> ```

> **本地 JDK 8 可能报 PKIX `unable to find valid certification path`**：
> `data.ecmwf.int` 用的是 HARICA TLS ECC Root CA 2021，老的 JDK `cacerts` 里没有。
> 两种处理：换用自带新根证书的 JDK/JRE（虚拟机容器里的 `eclipse-temurin:8-jre` 就没问题），
> 或把该根证书导入 JVM 信任库后用
> `-Djavax.net.ssl.trustStore=<your.jks> -Djavax.net.ssl.trustStorePassword=changeit` 启动。

### 网格场接口（地图叠加）

`GET /api/weather/grid/field?fileId=7&param=2t&step=24&bbox=113.025,36.935,115.983,39.263`

- 读取 READY 文件、校验要素在 `paramCodes` 中、时效符合该文件的 `steps_spec`，并限制文件路径必须位于 `weather.grid.root-dir` 下。
- 实际 GRIB2 解码由独立的网格服务完成：后端把「相对 root-dir 的文件路径、GRIB shortName、step、bbox」发到
  `weather.grid.decoder-url`（默认 `http://192.168.1.8:8082`，对应 `WEATHER_GRID_DECODER_URL`）的
  `POST /api/v1/grib/field`。该服务需要只读挂载网格数据目录，并在环境变量 `WEATHER_GRID_GRIB_ROOT` 指向挂载点。
- 返回体是已经换算单位的子网格：`nx`、`ny`、`west/south/east/north`、`dlon/dlat`、`values`（行优先，第 0 行最南、第 0 列最西，缺测为 `null`）、`min/max/validCount`，以及文件与时间信息。一次最多 20000 个节点。
- 初版支持 `2t、2d、mn2t6、mx2t6、tp、tprate、10u、10v、10fg6、msl、mucape`；温度 K→℃、降水 m→mm、降水率 m/s→mm/h、风 m/s→km/h、气压 Pa→hPa，CAPE 保持 J/kg。
- 解码服务不可用返回 503，要素在该时次没有场返回 404；后端对相同查询与裁剪后的响应做 32 条有界缓存，缓存键带文件大小与修改时间。

## 格点场（网格数据）· 已下线

> **2026-12-15 下线说明**
>
> 本节描述的实况格点链路（`OpenMeteoGridClient` / `GridSyncService` / `GridQueryService` /
> `GridSyncTask` / `GridController` / `weather_grid` 表 / `/api/weather/grid*` 接口）
> 以及下一节「格点预报」的对应实现**已整体删除**，`weather.grid.*` 配置也一并移除。
> 迁移原因：多点批量抓取吃满 Open-Meteo 每日额度，且分辨率与要素都受上游接口限制。
> 网格数据后续改为**下载 ECMWF 网格文件（GRIB）后本地解析**，届时重新设计表与接口。
> 下文保留作为历史实现记录。

除了「22 个区县各一个值」，还需要「整片区域每 5km 一个值」来画连续色斑。这就是格点场，和点位是两条独立链路：
点位每分钟都不便宜（22 个请求），格点一次就是十几批请求、几十万字符的场数据，频率和存储形态完全不同，
所以**单独一张表、单独一条 cron、单独一组接口**。

### 抓取方式：多坐标批量请求

Open-Meteo 支持一次传多组经纬度，返回 JSON **数组**（单坐标时返回对象，客户端两种都能解析）：

```
GET https://api.open-meteo.com/v1/forecast
    ?latitude=37.435,37.435,...,38.763
    &longitude=113.525,113.575,...,115.483
    &current=temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m,wind_direction_10m,pressure_msl
    &timezone=Asia/Shanghai
```

- 默认网格：市域外框 `113.525~115.483 / 37.435~38.763`、格距 `0.05°` → **40×28 = 1120 点**
- 每批 `chunk-size=100` 个坐标 → **每轮 12 次请求**；逐小时跑一轮 ≈ 288 次/天，
  加上点位采集约 2100 次/天，仍在免费额度（约 1 万/天）内
- 点数按 `round(跨度/格距)+1` 算，再由点数反算精确格距，两端格点正好落在边界上（前端按 bbox 贴图不错位）
- 单批失败只记 WARN 并跳过该批（对应点缺测），不中断整轮；全轮无有效点才判上游不可用

### 存储形态：一个时次 × 一个要素 = 一行

`grid_data` 存**行优先的一维 JSON 数组**，下标 `row * nx + col`（row 0 最南、col 0 最西），
缺测为 `null`。1120 个数字约 4.4KB，一次抓取只写 6 行。

> 为什么不一个格点一行：1120 点 × 6 要素 × 逐小时，一天就是 16 万行，查询和清理都会变成负担；
> 而前端的用法就是「一次要整场」，一维数组反而是最合适的形态。

同一时次重复采集按 `uk_var_time` 幂等；`retention-days` 默认 3 天，每轮结束顺手删过期场次。

### 代码结构

| 类 | 职责 |
|---|---|
| `model/GridSpec` | 网格定义（范围 + 格距 → nx/ny/dx/dy，行优先下标），纯计算、可单测 |
| `client/OpenMeteoGridClient` | 多坐标分批抓取，兼容数组/对象两种响应，单批重试与失败跳过 |
| `service/GridSyncService` | 编排：生成网格 → 抓取 → 按要素展开成场 → 统计 min/max/avg → 幂等写库 → 清理过期 |
| `service/GridQueryService` | 只读查询：最新一场、可用时次、要素清单；JSON 数组解析回 `List<Double>` |
| `task/GridSyncTask` | `@Scheduled`，默认每小时第 5 分（`weather.grid.cron`），与点位任务错开 |
| `controller/GridController` | `/api/weather/grid`、`/grid/times`、`/grid/fields` |

### 接口

| 接口 | 说明 |
|---|---|
| `GET /api/weather/grid?variable=temperature_2m` | 最新一场；无数据返回 **404**，前端据此回退 |
| `GET /api/weather/grid/times?variable=temperature_2m&limit=12` | 最近可用时次（倒序 ISO 字符串） |
| `GET /api/weather/grid/fields` | 支持的要素清单（code / 中文名 / 单位） |

返回体是「网格元数据 + 一维数组」，前端按 bbox 与 nx/ny 自己还原二维场并插值渲染：

```json
{
  "variable": "temperature_2m", "label": "气温", "unit": "℃", "dataTime": "2026-12-14T21:00",
  "minLon": 113.525, "minLat": 37.435, "maxLon": 115.483, "maxLat": 38.763,
  "nx": 40, "ny": 28, "dx": 0.050205, "dy": 0.049185,
  "minValue": 1.0, "maxValue": 13.0, "avgValue": 7.0, "validCount": 1120,
  "values": [7.0, 7.2, "…", null]
}
```

### 想加新要素

1. `enums/GridVariableEnum` 加一项（Open-Meteo 字段名 + 中文名 + 单位）
2. `weather.grid.variables` 里加上它的字段名
3. 前端 `utils/gridScale.js` 的 `GRID_SCALES` 加一套色阶（不加也能跑，会退到气温色阶）

### 限流与并发（线上实测踩过的坑）

Open-Meteo 免费档有**每分钟请求上限**，且多点请求按坐标数折算权重——一「批」100 坐标 × 6 要素的权重远不止 1 次。
上线第一轮就撞上了：

```
429 Too Many Requests: {"reason":"Minutely API request limit exceeded. Please try again in one minute."}
→ 12 批里 5 批失败，1120 点只拿到 700 点
```

三个修正，缺一不可：

| 问题 | 处理 |
|---|---|
| 12 批连着打，约 75s 就撞限流 | `batch-interval-ms` 默认 **7000**，一轮拉长到约 2 分钟（每小时一次，无所谓） |
| 429 被当成普通失败按 1s/2s 重试，等于硬撞 | 识别 429 后等 `rate-limit-wait-ms`（**61s**，上游说 one minute）再试，且不占普通重试次数；`rate-limit-retry` 限定最多等 2 次 |
| 启动那轮与 `scheduling-1` 的 cron 轮同时跑，两轮互抢额度 | `GridSyncService.sync()` 用 `ReentrantLock.tryLock()` **防重入**，抢不到锁直接跳过本轮并记日志；启动采集再额外延迟 `startup-delay-ms`（90s），给点位启动同步让路 |

修正后同一环境实测：**1120/1120 点、0/12 批失败、耗时 120s**。

> 如果以后把 `step` 调小（点数翻几倍），批数会同步翻倍，记得把 `batch-interval-ms` 一起调大，
> 或者干脆接受一轮跑三五分钟——反正每小时只跑一次。

## 格点预报（weather_grid_forecast）· 已下线

> 与上一节同时下线：`ForecastGridSyncService` / `ForecastGridQueryService` /
> `ForecastGridSyncTask` / `ForecastGridStartupRunner` / `weather_grid_forecast` 表 /
> `/api/weather/grid/forecast*` 接口均已删除。下文保留作为历史实现记录。

`weather_grid` 那一节讲的是**实况场**（`current`，一个格点一个值）。预报场是另一张表、另一条链路：
它多了「起报时次」和「有效时次」两个维度，表达的是「哪一轮预报说的未来某一刻」。

两张表完全独立：表不同、要素不同、cron 不同、接口不同，任何一边出问题都不影响另一边。

### 抓取方式：current → hourly

同一个 endpoint，把参数换成 `hourly`，一个格点就从「一个值」变成「一条时间序列」：

```
GET /v1/forecast
  ?latitude=37.435,37.435,...,38.763
  &longitude=113.525,...,115.483
  &hourly=temperature_2m,precipitation
  &forecast_days=2              # → 每个格点 48 个逐时次
  &timezone=Asia/Shanghai
```

抓取层与实况场共用（分批、下标对齐、429 退避、防重入），差别只在解析：响应里是
`hourly.time[]` + `hourly.<要素>[]` 两条等长数组，按 `t` 配对即成「时次 → 该批各点的值」。

### 两个时次怎么来的

| 列 | 来源 | 说明 |
|---|---|---|
| `issue_time` | **自己打** | Open-Meteo 不返回真实模式跑批时间，取抓取开始时刻截断到分钟，同一轮的所有时次共用 |
| `valid_time` | `hourly.time[t]` | 预报有效时刻 |
| `lead_hours` | `round((valid - issue) / 1h)` | 预报时效；用四舍五入，否则「39 分钟之后」会被截成 0 |

时次筛选两条规则（`ForecastGridSyncService.acceptTime`）：

1. **只要未来时次**：`hourly` 会从当天 00:00 开始给，过去的那部分直接丢（实测一轮 48 个时次里丢掉 23 个）
2. **按 `step-hours` 抽稀**：只保留整点小时能被它整除的档位，默认 3（逐 3 小时一档），
   这样不同起报选出的档位是对齐的，前端做动画也不会跳档

### 实测数据量（首轮线上）

```
预报抓取完成：2 要素，1120 点，48 个时次，有效格点 53760 个次，失败 0/12 批，耗时 240618ms
本轮结束：2 要素 / 16 行 / 8 个未来时次（跳过过去的 23 个）
```

- 48 时次 × 1120 点 × 2 要素 = 53,760 个数值全拿到
- 入库只有 **16 行**（2 要素 × 8 个未来时次），每行 ~4.4KB ≈ 70KB/轮
- 频率是每 6 小时一轮（跟随跑批），一天 4 轮 ≈ 280KB/天，`retention-days` 默认 2

> 一轮要 4 分钟，比实况场（2 分钟）慢一倍：`hourly` 的响应体大一个量级，每批请求更慢。
> 这也是为什么给它单独配 `read-timeout: 40000`，而不是复用实况场的 20s。

### 接口

| 接口 | 说明 |
|---|---|
| `GET /api/weather/grid/forecast?variable=temperature_2m` | 最新起报下**最早一个未来时次**；无数据 404 |
| `GET /api/weather/grid/forecast?variable=temperature_2m&time=2026-12-15T09:00` | 指定有效时次（并列时取最新起报） |
| `GET /api/weather/grid/forecast/times?variable=temperature_2m&limit=24` | 未来有效时次列表（升序，给时间轴/动画用） |

返回体在实况场的基础上多了三个字段，其余（`nx/ny/bbox/values`）完全一致，
所以前端可以直接复用同一套 `GridOverlay` 渲染：

```json
{
  "variable": "temperature_2m", "unit": "℃",
  "issueTime": "2026-12-14T23:21", "validTime": "2026-12-15T09:00", "leadHours": 9,
  "nx": 40, "ny": 28, "validCount": 1120, "values": ["…1120 个数字"] 
}
```

### 配置

挂在 `weather.grid.forecast.*` 下（与实况场共用网格范围、格距与 bounds，其余独立）：

```yaml
weather:
  grid:
    forecast:
      enabled: true
      variables: [temperature_2m, precipitation]   # 先只做两个，6 个要素行数翻三倍
      forecast-days: 2          # 48 个逐时次
      step-hours: 3             # 抽稀到逐 3 小时
      chunk-size: 100           # 每轮 12 批
      read-timeout: 40000       # hourly 响应大，单独放宽
      batch-interval-ms: 7000   # 同样为避开每分钟限流
      cron: "0 20 3,9,15,21 * * ?"   # 跟随跑批，避开实况的第 5 分
      retention-days: 2
```

## 配置

[`application.yml`](src/main/resources/application.yml) 只保留接口与调度参数，点位在数据库里：

```yaml
weather:
  api:
    base-url: https://api.open-meteo.com/v1
    connect-timeout: 5000
    read-timeout: 10000
    max-retry: 3
    forecast-days: 7
  task:
    enabled: true             # false 关闭定时任务
    current-cron: "0 0 * * * ?"               # 实况：每小时整点（21 点 × 24 轮 = 504 次/天）
    forecast-cron: "0 40 4,10,16,22 * * ?"    # 预报：每天 4 次
    zone: Asia/Shanghai
    run-on-startup: true      # 启动先跑一次，便于验证
  grid:                       # 网格文件下载（ECMWF GRIB2），见「网格文件下载」一节
    enabled: true
    root-dir: data/grid              # 合并后文件的落盘根目录
    connect-timeout: 15000           # 毫秒
    read-timeout: 180000             # 毫秒，单次请求可能几十 MB
    max-retry: 3
    retry-backoff-ms: 3000
    default-cron: "0 30 5,11,17,23 * * ?"   # 表里没写 poll_cron 时的兜底
    zone: Asia/Shanghai
    run-on-startup: false            # 一轮几百 MB，默认不在启动时拉
    max-inits-per-round: 2           # 每轮最多补采几个起报（含最新；00z 发布晚于轮询点，靠它补漏）
    reconcile-interval-ms: 60000     # 与 weather_grid_source 对账间隔
    max-concurrent-source: 2
```

> 抓哪个源、抓哪些要素、步长口径、调度 cron、保留期都在表 `weather_grid_source` 里，
> 配置文件只留进程级参数（超时/重试/落盘根目录）。

实况与预报是两条独立任务：实况只取整点档（按 15 分钟抓就是 21 × 96 = 2016 次/天，超出接口每天 1000 次的预算），
`daily` 每天仅 4 次跑批，频率差一个数量级，
因此拆成两个 `@Scheduled` 方法、两条 cron、两个独立事务（详见 [`WeatherSyncTask`](src/main/java/com/example/weatherwarning/task/WeatherSyncTask.java)）。
只想停其中一个时，把对应 cron 设为 `"-"`（Spring 的 `CRON_DISABLED`）即可。

> 非行政区点位（如某个村）也可以写进同一张表，按 `code` 自定义唯一编码、`sort_no` 控制顺序即可；
> 中文小地名容易重名，坐标建议直接查准（如「北协神村」= `38.36818, 114.55518`，GeoNames 8561874）。

## 运行

```bash
mvn clean package -DskipTests
java -jar study-warning-app/target/study-weather-warning-1.0.0.jar
```

工程分为两个 Maven 模块：

- `study-warning-base`：Sa-Token 登录与账号状态校验、用户/角色/菜单/权限管理接口、BCrypt 密码工具和统一异常处理。
- `study-warning-app`：已有天气抓取、查询、网格与色卡业务，以及启动类和 `application.yml`、SQL 资源。

## 登录与权限

- 初始账号 `admin / Admin@123456`，首次登录必须改密；`init-all.sql` 使用 `INSERT IGNORE`，重复执行不会重置已修改的密码。
- 除 `POST /api/auth/login` 外，所有接口都要求登录。未登录或令牌失效返回 401，缺少权限返回 403，首次登录未改密时只允许访问 `me`、改密和退出。
- 令牌放在 `Authorization: Bearer <token>`，不读写 Cookie。普通登录默认 8 小时，勾选“记住登录状态”为 7 天。
- 会话默认保存在单实例内存中，后端重启后需要重新登录；部署多个实例前应改用 Redis 会话存储。
- 菜单（`sys_menu`）只控制导航与页面准入，权限（`sys_permission`）才控制按钮和接口；角色需要分别授权。超级管理员拥有通配权限，不受权限停用/删除影响，且始终保留一个启用的超级管理员由服务层保护。
- 菜单作用域分 `ADMIN`（后台）和 `SCREEN`（门户大屏入口）；色卡管理已并入后台菜单。`SCREEN` 是不分组的平铺入口，允许 `route_name` 为空表示待接入大屏；绑定 `dashboard` 的入口同时控制 `/dashboard` 的页面准入。
- 当前验证接口：`POST /api/auth/login`、`POST /api/auth/logout`、`GET /api/auth/me`、`PUT /api/auth/password`；用户、角色、菜单、权限管理接口位于 `/api/system/**`。
- 登录失败按“账号 + 来源地址”在内存中限流，达到 5 次后短时间返回 429；登录错误不区分账号不存在、密码错误或账号停用。

## 部署

已部署到虚拟机 `192.168.1.8`：容器 `study-weather-warning`，端口 `8081`，复用宿主机 `study-mysql` 的 `weather_warning` 库。

部署模型：**运行镜像固定（只含 JRE），jar 与日志用卷挂载**。更新版本只换 jar、重启容器，不重建镜像。

| 宿主机 | 容器 | 说明 |
|---|---|---|
| `docker/artifacts/study-weather-warning.jar` | `/app/app.jar` | 只读挂载，换 jar 即更新 |
| `logs/` | `/app/logs` | 日志落宿主机，容器重建不丢 |

```powershell
# 一键发布：打包 + 上传 jar + 重启（不重建镜像）
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1
```

- 接口：`http://192.168.1.8:8081/api/weather/locations`
- 日志：`/opt/study-weather-warning/logs/weather-warning.log`（按天 + 20MB 滚动，留 7 天）
- 部署文件：[`deploy/`](deploy)（Dockerfile、docker-compose.yaml、release.ps1、.env.example）
- 完整步骤与运维命令：[`deploy/README.md`](deploy/README.md)

## 查询接口（验证用）

| 接口 | 说明 |
|---|---|
| `GET /api/weather/locations` | 当前启用的采集点位（读 `weather_location` 表） |
| `GET /api/weather/current?locationCode=130125` | 最近 50 条实况（不传则全部点位） |
| `GET /api/weather/daily?locationCode=130125` | 今天起的逐日预报 |
| `GET /api/weather/grid?variable=temperature_2m` | 最新一场格点数据（无数据 404） |
| `GET /api/weather/grid/times?variable=temperature_2m&limit=12` | 格点可用时次 |
| `GET /api/weather/grid/fields` | 支持的格点要素清单 |
| `GET /api/weather/grid/forecast?variable=temperature_2m` | 格点预报：最新起报下最早的未来时次 |
| `GET /api/weather/grid/forecast/times?variable=temperature_2m&limit=24` | 格点预报的未来有效时次 |

## 代码结构

```
com.example.weatherwarning
├── WeatherWarningApplication   @EnableScheduling + @MapperScan
├── config/WeatherProperties    weather.* 配置绑定（api / task；点位不在配置里）
├── config/RestTemplateConfig   RestTemplate + 超时
├── config/GridProperties       weather.grid.* 进程级参数（源配置在表里）
├── client/OpenMeteoClient      调接口，失败按 max-retry 重试（1s、2s 退避）
├── client/EcmwfGridClient      ECMWF 开放数据：探活 / 读 .index / Range 下载（原生 HttpURLConnection）
├── client/OpenMeteoGridClient  格点多坐标分批抓取（数组/对象两种响应都兼容）
├── dto/OpenMeteoResponse       响应体（@JsonProperty 映射蛇形字段）
├── convert/WeatherConverter    响应 → 实体（纯函数，可单测）
├── enums/WeatherCodeEnum       WMO 码 → 中文
├── enums/GridVariableEnum      格点要素 → 中文名 + 单位
├── model/GridSpec             网格定义（范围 + 格距 → nx/ny/下标/坐标，纯计算）
├── model/GridSample           单个格点的抓取结果
├── model/GridStats            场统计（min/max/avg/有效点数）
├── entity/ mapper/             MP 实体与 Mapper（location / current / daily / grid / grid_forecast）
├── service/WeatherLocationService  从 weather_location 表读取启用点位
├── service/WeatherDataWriter   单地点独立事务（REQUIRES_NEW）
├── service/WeatherSyncService  遍历数据库点位编排，单地点失败不中断整轮
├── service/GridSyncService     格点编排：生成网格 → 抓取 → 展开成场 → 统计 → 写库 → 清理
├── service/GribMerger          GRIB2 合并：同起报多时效多要素 → 一个文件（含 SHA-256）
├── service/GridDownloadService 网格编排：选最新完整起报 → 合并落盘 → 台账幂等 → 过期清理
├── service/GridQueryService    格点只读查询（最新场 / 时次 / 要素）
├── service/ForecastGridSyncService   格点预报编排：时次筛选 → 展开成场 → 起报/时效 → 写库
├── service/ForecastGridQueryService  格点预报只读查询（最早未来时次 / 指定时次 / 时次列表）
├── task/WeatherSyncTask        @Scheduled 定时任务（syncCurrent 整点 1 次 / syncForecast 4 次每日）
├── task/GridSyncTask           @Scheduled 格点任务（默认每小时第 5 分）
├── schedule/GridScheduleRegistry  读 weather_grid_source 注册 cron，改表一分钟内生效
├── task/ForecastGridSyncTask   @Scheduled 格点预报任务（默认 03/09/15/21 点的 20 分）
├── runner/StartupSyncRunner    启动即跑一次（可关闭）
├── runner/GridStartupRunner    启动即采一轮格点（默认关闭）
├── runner/StartupGridRunner    启动即跑一轮网格下载（默认关闭，weather.grid.run-on-startup）
├── util/GridStepSpec           步长公式解析（*:0-144/3,150-360/6;6:0-90/3）
├── runner/ForecastGridStartupRunner 启动即采一轮格点预报（默认关闭）
└── controller/                只读查询接口（WeatherController / GridController）
```

## 关键设计

1. **幂等**：只靠唯一键 + `INSERT ... ON DUPLICATE KEY UPDATE`，不先删后插，重复执行行数稳定。
2. **故障隔离**：单个地点抓取/入库异常只记 ERROR 并继续；定时任务方法整体 `try/catch(Throwable)`，避免调度线程被取消。
3. **数组越界防护**：`daily.*` 各数组长度可能不一致，按最短长度截断并 WARN。
4. **事务边界**：每个地点一个 `REQUIRES_NEW` 事务，避免一个地点失败污染整轮。
5. **点位数据库驱动**：`weather_location` 每轮实时读取，增删停用点位无需改代码、无需重启。
6. **限流**：实况只取整点档，22 个点位 ×（实况 24 轮 + 预报 4 轮）≈ 616 次/天，在 1000 次/天的调用预算内。
   若改成 15 分钟抓，实况就是 96 轮、全天 2200 次，直接超预算 2 倍。
7. **格点场与点位解耦**：单独表、单独 cron、单独接口；单批抓取失败只跳过该批（点缺测），
   全轮一个有效点都没有才判失败；每轮结束顺手清理过期场次，避免 `weather_grid` 无限增长。
8. **色斑不在后端画**：后端只给「元数据 + 一维场」，插值、配色、行政区裁剪都在前端 canvas 里做，
   换配色/换插值方式不用重新发后端。
9. **上游限流当一等公民对待**：批间节流、429 长退避、一轮防重入，三者是一套；
   只做其中一个都会在线上某个时刻翻车（详见上一节实测）。

## 扩展点

- 新增数据源（中央气象台预警 `http://www.nmc.cn/rest/findAlarm`、Open-Meteo 空气质量等）：抽出 `WeatherProvider` 接口，新增实现即可，调度层不用改。
- 多实例部署：`@Scheduled` 会在每个实例触发，需要引入分布式锁（如 ShedLock）或改用调度中心（xxl-job）。

## 测试

```bash
mvn test
```

- `WeatherCodeEnumTest`：天气码映射与未知码兜底
- `WeatherConverterTest`：用真实响应 fixture `src/test/resources/open-meteo-sample.json` 验证字段解析、数组不等长截断、缺失节点异常
- `GridSpecTest`：网格尺寸/边界/下标可逆、非法参数拦截、场统计忽略缺测
- `GridStepSpecTest`：ECMWF 步长公式（00/12z 85 步到 360h、06/18z 31 步到 90h、空配置兜底、非法公式拦截）
- `GridSyncServiceTest`：mock 掉 HTTP 与 Mapper，验证「点 → 场 → 统计 → 每要素一行」「全缺测不写库」「未知要素只告警」
- `ForecastGridSyncServiceTest`：时次筛选（未来 + 抽稀）、每要素每时次一行、时效计算、全缺测不写库、开关关闭不请求上游
- `WeatherSyncIT`：真实联网 + 真实入库，默认 `@Disabled`，需要时手动开启
