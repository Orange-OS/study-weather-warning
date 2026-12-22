# 前端部署（nginx 静态托管 + 替换包更新）

## 线上信息

| 项 | 值 |
|---|---|
| 访问地址 | http://192.168.1.8/ |
| 容器 | `study-warning-web`（`nginx:1.23-alpine`，镜像固定） |
| 端口 | `80:80` |
| 远端目录 | `/opt/study-warning-web` |
| 接口反代 | `/api/` → `http://study-weather-warning:8081`（同一 docker 网络，免跨域） |
| 瓦片反代 | `/tiles/` → `http://martin:3000`（martin 已接入 `study-weather-warning_default` 网络） |

```
/opt/study-warning-web
├── docker-compose.yaml       nginx 容器编排（镜像固定，不重建）
├── nginx/default.conf        站点配置 + /api 反代 + 缓存策略
├── artifacts/web-*.tar.gz    历次上传的替换包
├── html/                     当前生效的静态站点（容器只读挂载）
├── html.old-<时间戳>/        替换下来的历史版本（默认保留 3 份）
└── logs/                     access.log / error.log
```

## 更新流程（替换包，不重建镜像/容器）

```powershell
cd study-warning-frontend

# 构建 + 打包 + 上传 + 替换 + reload（默认）
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1

# 本地 dist 已是新版，只上传替换
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1 -SkipBuild

# 保留更多历史版本
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1 -KeepOld 5
```

脚本内部步骤：

1. `npm run build` → `dist/`
2. 打包成 `.pkg/web-<时间戳>.tar.gz`（打包到 dist 外层，避免把包自身打进去）
3. `scp` 上传 compose、nginx 配置、替换包
4. 远端执行 [`apply.sh`](apply.sh)：解压到 `html.new` → 旧内容归档到 `html.old-<ts>` → **清空 `html/` 内容并拷贝新包**（目录本身保留）
5. `docker compose up -d`（幂等）+ `nginx -t` + `nginx -s reload`
6. 校验容器内 `/usr/share/nginx/html/assets/*.js` 与宿主机一致；不一致则 `up -d --force-recreate` 自愈
7. 清理超出 `KeepOld` 的旧版本目录
8. 校验：`GET /`、`GET /assets/*.js`；`GET /api/weather/current` 未带令牌时返回 401 即说明后端登录保护已生效

### ⚠️ 为什么不能 `mv` 整个 html 目录

docker 的 bind mount 在容器启动时绑定**目录 inode**。如果把 `html` 改名、再把 `html.new` 改名成 `html`，
容器仍挂在旧 inode 上，会继续服务旧文件——现象就是「部署成功、脚本没报错，但页面一直是老版本」。

所以 `apply.sh` 的做法是：**保留 `html/` 目录本身，只替换里面的内容**（`find html -mindepth 1 -delete` + `cp -a html.new/. html/`）。
脚本同时会对比宿主机与容器内的 JS 包名，发现不一致就自动重建容器兜底。

## 首次部署

```powershell
cd study-warning-frontend
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1
```

前提：后端容器 `study-weather-warning` 已在运行，且存在 docker 网络 `study-weather-warning_default`
（compose 里以 external 方式引用，nginx 靠这个网络用容器名反代后端）。

## 运维命令

```bash
cd /opt/study-warning-web

docker ps --filter name=study-warning-web --format '{{.Names}} | {{.Status}} | {{.Ports}}'
docker compose up -d                    # 首次启动 / 配置变更
docker exec study-warning-web nginx -t  # 配置检查
docker exec study-warning-web nginx -s reload
docker logs -f --tail 100 study-warning-web
tail -f logs/access.log
ls -1dt html.old-*                      # 历史版本
```

## 回滚

```bash
cd /opt/study-warning-web
rm -rf html.bad && mv html html.bad
mv html.old-<时间戳> html
docker exec study-warning-web nginx -s reload
```

## 缓存策略

| 路径 | 策略 | 原因 |
|---|---|---|
| `/index.html` | `no-store` | 替换包后立即生效 |
| `/portal`、`/dashboard`、`/admin/color-scales`、`/weather-3d` | 回退到 `/index.html`，继承 `no-store` | Vue Router History 路由直接访问与刷新 |
| `/assets/*.js、*.css` | `max-age=604800, immutable` | 文件名带 hash，可长缓存 |
| `/cesium-assets/` | `max-age=86400` | Cesium 的 Worker 与静态资源不走打包指纹，不做长期不可变缓存 |
| `/api/*` | 不缓存，反代后端 | 实时数据 |
| `/tiles/*` | `max-age=300` | 由 PostGIS 动态生成，短缓存便于改库后快速生效 |

## 排障经验

| 现象 | 原因 | 处理 |
|---|---|---|
| 部署成功但页面还是旧版 | 目录级 `mv` 换掉了 bind mount 的 inode | `apply.sh` 已改为「保留目录、只换内容」，并自检容器内外包名 |
| 地图没有区县填色 | `MapPanel.vue` 填色表达式抛错后被 catch 吞掉，退化成纯点位模式 | `node scripts/state-map.mjs <url>` 看图层与 `queryRenderedFeatures`；页面 console 会打 `[map] 行政区划加载失败` |
| 地图上出现 `API key required` 字样 | 该瓦片服务要求 key，返回 HTTP 200 + 占位图（状态码正常，error 事件不会触发） | 底图已固定为单一 Esri 源，不再接 CARTO / 高德等需 key 的服务 |
| 区县选中或 hover 高亮无效 | 矢量瓦片的 `setFeatureState` 缺 `sourceLayer`，MapLibre 只打一行 console 错 | 调用时带上 `sourceLayer: 'county_boundary'` |
| headless 截图空白或很暗 | `--virtual-time-budget` 抓不到 MapLibre 首帧 | 用 `node scripts/final-shot.mjs`（CDP 真实等待 + 轮询 `areTilesLoaded`） |
