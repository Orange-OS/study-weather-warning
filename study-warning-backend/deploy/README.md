# 部署到虚拟机 192.168.1.8

部署模型：**运行镜像固定不变，业务 jar 与日志目录都用卷挂载出来**。

```
宿主机 /opt/study-weather-warning/
├── docker-compose.yaml          # 固定镜像 + 两个挂载
├── Dockerfile                   # 运行镜像（只装 JRE，不含业务 jar）
├── .env                         # 数据库连接、cron
├── db/                          # init-all.sql（MySQL 总脚本）及拆分版本
├── docker/artifacts/
│   └── study-weather-warning.jar   ← 挂载到容器 /app/app.jar（只读）
└── logs/
    └── weather-warning.log         ← 挂载到容器 /app/logs
```

所以要**更新版本只需替换 jar 再重启**，不需要重新打镜像、不需要重新部署。

## 目标环境（实测）

| 项 | 值 |
|---|---|
| 主机 | `192.168.1.8`，CentOS 7，x86_64，内存 1.8G（与其他项目共用） |
| 登录 | `root` + 本机私钥 `~/.ssh/study_vm7`（已在 known_hosts） |
| 运行镜像 | `weather-warning-runtime:1.0`（`eclipse-temurin:8-jre`） |
| MySQL | 容器 `study-mysql`，`mysql:8.4.3`，`root/123456`，端口 3306 |
| 应用目录 | `/opt/study-weather-warning` |
| 应用端口 | `8081`（8080 已被 study-publisher 占用） |

> 必须用 Debian 版 `eclipse-temurin:8-jre`：alpine 版 JRE 缺 EC 加密支持，访问 Open-Meteo 的 HTTPS 会 TLS 握手失败。

## 1. 首次部署

### 1.1 初始化数据库

```bash
ssh -i ~/.ssh/study_vm7 root@192.168.1.8
cd /opt/study-weather-warning
docker exec -i study-mysql mysql -uroot -p123456 --default-character-set=utf8mb4 < db/init-all.sql
docker exec study-mysql mysql -uroot -p123456 -e "use weather_warning; show tables; select count(*) from weather_location;"
# 期望：点位 22 条，并存在 sys_user / sys_role / sys_menu / sys_permission 及三张关联表；admin 账号已预置
```

### 1.2 上传文件（本地执行）

```powershell
$k = "$env:USERPROFILE\.ssh\study_vm7"
$r = "root@192.168.1.8:/opt/study-weather-warning"
ssh -i $k root@192.168.1.8 "mkdir -p /opt/study-weather-warning/docker/artifacts /opt/study-weather-warning/logs /opt/study-weather-warning/db"
scp -i $k study-warning-app/target/study-weather-warning-1.0.0.jar "$r/docker/artifacts/study-weather-warning.jar"
scp -i $k deploy/Dockerfile deploy/docker-compose.yaml deploy/.env "$r/"
scp -i $k study-warning-app/src/main/resources/db/*.sql "$r/db/"
```

### 1.3 构建运行镜像并启动（只做一次）

```bash
cd /opt/study-weather-warning
docker compose up -d --build
docker ps --filter name=study-weather-warning
```

## 2. 日常更新：只换 jar

```powershell
# 在 study-warning-backend 目录执行（打包 + 上传 jar 与 compose + 应用配置，不重建镜像）
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1
```

只上传现有 jar（不重新打包）：

```powershell
powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1 -SkipBuild
```

等价的纯手工操作：

```bash
scp study-warning-app/target/study-weather-warning-1.0.0.jar root@192.168.1.8:/opt/study-weather-warning/docker/artifacts/study-weather-warning.jar
scp deploy/docker-compose.yaml root@192.168.1.8:/opt/study-weather-warning/docker-compose.yaml
ssh root@192.168.1.8 "cd /opt/study-weather-warning && docker compose up -d weather-warning"
```

镜像 ID 不会变；`up -d` 只重建容器并应用 compose 里的环境变量（cron、数据源等），
用 `restart` 不会重新注入环境变量。

> 登录版本上线顺序：先在数据库执行新版 `init-all.sql`，再连续发布新后端与新前端。
> 所有页面和接口改为默认登录保护，旧前端访问新后端会返回 401；初始账号为 `admin / Admin@123456`，首次登录必须改密。
> 登录会话保存在后端进程内存中，重启容器后所有用户需要重新登录。

## 3. 挂载说明

| 宿主机 | 容器 | 模式 |
|---|---|---|
| `./docker/artifacts/study-weather-warning.jar` | `/app/app.jar` | 只读 |
| `./logs` | `/app/logs` | 读写 |

```bash
docker inspect study-weather-warning --format '{{range .Mounts}}{{.Source}} -> {{.Destination}} (rw={{.RW}}){{println}}{{end}}'
```

## 4. 日志

- 容器内：`/app/logs/weather-warning.log`（`LOG_PATH=/app/logs` 环境变量）
- 宿主机：`/opt/study-weather-warning/logs/weather-warning.log`
- 滚动策略（[logback-spring.xml](../src/main/resources/logback-spring.xml)）：按天 + 单文件 20MB 滚动，压缩 `.gz`，保留 7 天，总量上限 500MB

```bash
# 宿主机直接看
tail -f /opt/study-weather-warning/logs/weather-warning.log
ls -lh /opt/study-weather-warning/logs/

# 或看容器 stdout
docker logs -f --tail 200 study-weather-warning
```

容器被重建/重装，历史日志仍然留在宿主机 `logs/` 下。

## 5. 验证

```bash
docker logs study-weather-warning 2>&1 | grep -E "实况同步结束|预报同步结束"
tail -3 /opt/study-weather-warning/logs/weather-warning.log
curl -s "http://192.168.1.8:8081/api/weather/locations" | head -c 300
curl -s "http://192.168.1.8:8081/api/weather/current?locationCode=130125"
```

## 6. 日常运维

```bash
cd /opt/study-weather-warning
docker compose restart weather-warning   # 仅重启（compose 环境变量有改动时用 up -d）
docker compose logs -f weather-warning   # 容器 stdout
docker compose down                      # 停止
docker compose up -d                     # 启动（不重建镜像）
docker compose up -d --build             # 仅当 Dockerfile 变了才需要重建镜像
```

改 cron：改 `.env` 的 `CURRENT_CRON` / `FORECAST_CRON` → `docker compose up -d`（环境变量在创建容器时注入，
用 `restart` 不生效）。

## 7. 注意事项

- **点位在数据库里**：`weather_location` 表，改点位不用发版，下一轮 cron 生效。
- **内存**：`-Xmx192m`、容器 `mem_limit: 384m`，实测约 172MB。
- **数据库**：复用宿主机 `study-mysql`，容器通过 `192.168.1.8:3306` 访问，不额外起 MySQL。
- **重启策略**：`restart: unless-stopped`，虚拟机重启后自动拉起。
- **多实例注意**：`@Scheduled` 在每个实例各自触发，若将来水平扩容需加分布式锁。
