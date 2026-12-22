# 项目约定（改代码前必读）

本文件是这个仓库的硬性约定，优先级高于个人习惯和“上次是怎么做的”。
新增文件、改配置、写 SQL、写文档之前先读完这一页。

---

## 1. MySQL 的 SQL 只有一个入口：`db/init-all.sql`

位置：`study-warning-backend/study-warning-app/src/main/resources/db/init-all.sql`

**本项目所有 MySQL 的 DDL / DML 都必须落在这一个文件里** —— 建库、建表、预置数据、
采集点位、历史清理，一律不例外。不要为某个功能另建一个 `xxx.sql`，让使用者自己判断先跑哪个。

`db/` 下另外四份只是它的分段副本，供单独执行某一段时使用：

| 拆分文件 | 对应 `init-all.sql` 的段落 |
|---|---|
| `db/schema.sql` | 第 1 部分：建库 + 建表 + 网格数据源预置 |
| `db/init-shijiazhuang.sql` | 第 2 部分：22 个采集点位 |
| `db/cleanup-non-hourly-current.sql` | 第 3 部分：清历史非整点实况档 |
| `db/migrate-grid-time-to-beijing.sql` | 第 4 部分：网格台账时间 UTC → 北京时间（一次性，靠 `schema_migration` 打标记） |

改 SQL 的规矩：

1. 改动先落在对应拆分文件；
2. 再按执行顺序并进 `init-all.sql` 的同名段落，**并且更新文件头部的分段说明**；
3. 两边内容必须一致 —— 只有一边改了，等于这个约定已经破了；
4. 新增一类 SQL（比如新的表、新的运维脚本）就加一个新段落，段落标题写清楚「第 N 部分：做什么（原 `db/xxx.sql`）」。

所有语句必须幂等，整套 `init-all.sql` 要能反复执行：

- 建表：`CREATE TABLE IF NOT EXISTS`
- 预置数据：`INSERT IGNORE`
- 点位：`INSERT ... ON DUPLICATE KEY UPDATE`
- 清理：带条件的 `DELETE`（不要 `TRUNCATE`）

文档、部署脚本、发布流程里出现的初始化命令**只能**是这一条：

```bash
mysql -uroot -p123456 --default-character-set=utf8mb4 < study-warning-backend/study-warning-app/src/main/resources/db/init-all.sql
# 容器内
docker exec -i study-mysql mysql -uroot -p123456 --default-character-set=utf8mb4 < study-warning-backend/study-warning-app/src/main/resources/db/init-all.sql
```

不要再写成「先跑 schema.sql，再跑 init-shijiazhuang.sql」这种多文件分步。

**唯一例外**：`study-warning-frontend/build/districts/shijiazhuang-districts.sql` 是 PostgreSQL 的
区县边界导入（供 martini / postgis 出矢量瓦片），不属于 MySQL，不要往里并。

---

## 2. 采集点位只存在数据库里

`weather_location` 表是点位的唯一来源，**不要**把点位写回 `application.yml`。
`WeatherLocationService` 每轮抓取前实时查库，增删停用点位只改表数据，不改代码、不重启。

改点位后记得同步 `db/init-all.sql` 第 2 部分和 `db/init-shijiazhuang.sql`，否则重建库会丢。

当前口径：石家庄 8 区 + 11 县 + 3 县级市 = **22 个**，含省直管辛集市 130181
（行政上省直管，但区划代码仍在 130100 下，前端 DataV 边界也是 22 个，必须一一对应）。

---

## 3. 实况抓取只能整点

上游 Open-Meteo 免费额度 1000 次/天，而一轮请求数 = 启用点位数。所以：

- 实况 `current-cron` 固定 `0 0 * * * ?`（22 点位 × 24 轮 = 528 次/天）
- 预报 `forecast-cron` 固定 `0 40 4,10,16,22 * * * ?`（22 × 4 = 88 次/天）
- 合计 616 次/天，余量留给重试与启动同步

改成 15 分钟档就是 2112 + 88 次/天，必撞 429，全天所有点位一起没数据。
真要提频率，先做多坐标批量请求（见 `study-warning-backend/docs/open-meteo-quota-analysis.md` 方案 C），
把一轮压成 1 个请求，再谈 cron。

本地 IDE 起后端调试时用 `--weather.task.enabled=false`，别和容器抢同一个出口 IP 的额度。

---

## 4. 提交习惯

- 只提交本次真正改动的文件；工作区里若是别人的在途改动，留着别顺手带上。
- 纯文档、纯注释的改动也不要和功能改动混在一个 commit 里。
