# study-weather-warning

气象数据采集与监测大屏 —— 前后端分离的工作区。

> **动手前先读 [AGENTS.md](AGENTS.md)**：MySQL 的 SQL 一律并入
> `study-warning-backend/src/main/resources/db/init-all.sql` 单一入口，不得拆成多份分步执行。

```
study-weather-warning/
├── study-warning-backend/     Spring Boot 后端：抓取 Open-Meteo → MySQL → REST 只读接口
├── study-warning-frontend/    1920×1080 气象监测大屏（Vue 3 + Vite + MapLibre GL JS）
├── .idea/                     IDE 配置（IntelliJ 打开根目录，识别子目录 Maven 工程）
└── README.md
```

## 数据链路

```
Open-Meteo /v1/forecast
        │
        ├─ WeatherSyncTask
        │    ├─ 实况：每小时整点（cron 0 0 * * * ?）
        │    └─ 预报：每天 4 次（cron 0 40 4,10,16,22 * * * ?）
        ▼
MySQL  weather_warning
        ├─ weather_location   点位配置（22 个石家庄区县，数据库驱动）
        ├─ weather_current    实况快照，按 (location_code, data_time) 幂等
        └─ weather_daily      逐日预报，按 (location_code, forecast_date) 幂等
        │
        │  GET /api/weather/{locations,current,daily}
        ▼
study-warning-frontend  大屏（MapLibre 地图 + 实况/预报面板）
```

> **格点场已下线（2026-12-15）**
> 原先基于 Open-Meteo 多坐标批量的实况格点 / 格点预报两条链路
> （`GridSyncTask`、`ForecastGridSyncTask`、`/api/weather/grid*`、`weather_grid` 与
> `weather_grid_forecast` 两张表、前端 `GridOverlay` 色斑图层）全部移除。
> 网格数据后续改为下载 ECMWF 网格文件（GRIB）后本地解析读取。

## 快速开始

### 后端

```powershell
cd study-warning-backend
mvn clean package -DskipTests
java -jar target/study-weather-warning-1.0.0.jar
```

- 接口：`http://127.0.0.1:8081/api/weather/current?locationCode=130125`
- 数据库连接、点位来源与表结构见 [study-warning-backend/README.md](study-warning-backend/README.md)

### 前端

```powershell
cd study-warning-frontend
npm install      # 首次
npm run dev      # http://localhost:5173 ，/api 代理到 192.168.1.8:8081
npm run build    # 产物 dist/，可丢给 nginx 或后端 static
```

- 大屏源码：[study-warning-frontend/src/App.vue](study-warning-frontend/src/App.vue)
- 设计稿：[preview.png](study-warning-frontend/preview.png) · [preview@2x.png](study-warning-frontend/preview@2x.png)
- 前端说明：[study-warning-frontend/README.md](study-warning-frontend/README.md)

## 部署

已部署到虚拟机 `192.168.1.8`：

| 服务 | 地址 | 容器 | 更新方式 |
|---|---|---|---|
| 后端接口 | http://192.168.1.8:8081 | `study-weather-warning` | 换 jar + `docker compose up -d` |
| 前端大屏 | http://192.168.1.8/ | `study-warning-web`（nginx） | 换静态包 + `nginx -s reload` |

### 后端

```powershell
cd study-warning-backend
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1
```

一键发布做的事：`mvn package` → 上传 jar 与 docker-compose.yaml → `docker compose up -d weather-warning`（镜像固定不重建）。
完整步骤与运维命令见 [study-warning-backend/deploy/README.md](study-warning-backend/deploy/README.md)。

### 前端

```powershell
cd study-warning-frontend
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1
```

一键发布做的事：`vite build` → 打包 `tar.gz` → 上传替换包 → 解压到 `html.new` 原子替换 `html/` → `nginx -t` + `reload`（镜像与容器不重建）。
nginx 同时把 `/api/` 反代到后端容器，前端与接口同域，无跨域问题。
完整步骤与目录说明见 [study-warning-frontend/deploy/README.md](study-warning-frontend/deploy/README.md)。
