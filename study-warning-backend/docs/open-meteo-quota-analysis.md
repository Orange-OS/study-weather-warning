# Open-Meteo 接口调用量核算与 1000 次/天预算方案

核算对象：`weather_warning` 后端的实况（`/v1/forecast?current=...`）与预报（`/v1/forecast?daily=...`）两条抓取链路。
约束：上游接口每天累计调用 ≤ 1000 次。

> **状态更新（2026-12-15）：已按方案 A 落地。**
> 实况 cron 由 `0 0/15 * * * ?` 改为 `0 0 * * * ?`（每小时整点一次），每天调用量从 2100 次降到 **约 588 次**，
> 已在 `WeatherPropertiesTest` 里用测试钉住"每天 24 轮 + 全天 ≤ 1000 次"。批量化（方案 C）留作后续加点位时的手段。

---

## 1. 一轮抓取发出多少请求

`WeatherSyncService.syncCurrent()` / `syncForecast()` 都是 **for 循环 + 单点单请求**：

```java
for (WeatherLocation location : locations) {          // 逐点
    converter.toCurrent(location, openMeteoClient.fetchCurrent(location));  // 每点 1 次 HTTP
}
```

`OpenMeteoClient.buildUrl()` 只带一组 `latitude/longitude`，所以：

> **一轮请求数 = 启用点位数**（`weather_location.enabled = 1` 的行数）

当前启用点位：石家庄 8 区 + 11 县 + 3 县级市（含省直管辛集市）= **22 个**（见 `study-warning-app/src/main/resources/db/init-all.sql` 第 2 部分）。

> 第 2~4 节的历史测算按当时 21 个点位记录，保留原值；按现口径实况整点抓为 22 × 24 = 528 次/天，
> 加预报 22 × 4 = 88 次，合计 **616 次/天**，仍在 1000 次预算内。

## 2. 一天调用多少次

| 链路 | cron | 每天轮次 | 每轮请求 | 每天请求 |
|---|---|---|---|---|
| 实况 current | `0 0/15 * * * ?` | 24×4 = 96 | 21 | **2016** |
| 预报 daily | `0 40 4,10,16,22 * * * ?` | 4 | 21 | **84** |
| 合计 | | 100 | | **2100 / 天** |

2100 ÷ 1000 = **2.1 倍，已经超预算**。这不是"将来会超"，是默认配置一上线就超。

## 3. 放大系数（让实际值比 2100 更高）

| 放大器 | 触发条件 | 增量 |
|---|---|---|
| 失败重试 | `weather.api.max-retry: 3`，每点最多 3 次 | 全失败时实况 2016 → 6048，全天 6300 |
| 启动同步 | `weather.task.run-on-startup: true`（compose 里也写死 `"true"`） | 每次 JVM 启动 +42（实况 21 + 预报 21） |
| 容器重启 | `restart: unless-stopped` + 每次 `docker compose restart` 发新 jar | 每次重启 +42；CrashLoop 一天几十次重启就破千 |
| 多实例 | 本地 IDE 调试 + 容器同时跑同一套 cron | 每多一个实例 +2100/天 |

## 4. 三种压到 1000 以内的方案

| 方案 | 实况粒度 | 点位 | 每天请求 | 评价 |
|---|---|---|---|---|
| A. 保持现状，降频到 1 小时 | 60 min（上游是 15 min 一档） | 21 | 504 + 84 = 588 ✅ | 改动最小，但前端时间线从 96 档掉到 24 档，实时性明显退化 |
| B. 保持 15 分钟，砍点位 | 15 min | 9 | 864 + 36 = 900 ✅ | 覆盖面积丢一半以上（21 → 9 区县），不划算 |
| C. 批量合并坐标（推荐） | 15 min | 21（还能继续加） | **96 + 4 = 100** ✅ | 一轮 1 个请求带全部经纬度，余量 900 次/天 |

补几个边界值，避免踩坑：

- 30 分钟一轮 × 21 点 = 1008 + 84 = **1092** ✗（就差 92 次）
- 30 分钟一轮 × 19 点 = 912 + 76 = **988** ⚠️（任何一次重试即突破）
- 15 分钟一轮 × 10 点 = 960 + 40 = **1000** ✗（正好贴线，重试必破）

结论：**只有方案 C 能同时保住 15 分钟粒度和 21 个点位**。

## 5. 方案 C 已验证可行

Open-Meteo 支持一次请求多个坐标，返回 JSON 数组（每个元素自带 `latitude/longitude`，第 2 个起带 `location_id` = 请求顺序下标）：

```
GET /v1/forecast?latitude=38.047501,38.028383&longitude=114.548151,114.462931&current=temperature_2m
```

```json
[{"latitude":38.066784,"longitude":114.5895,"current":{"time":"2026-12-15T23:15","temperature_2m":-3.4}},
 {"latitude":38.066784,"longitude":114.46837,"location_id":1,"current":{"time":"2026-12-15T23:15","temperature_2m":-2.8}}]
```

返回顺序与请求坐标顺序一致，用下标回填 `WeatherLocation` 即可。

### 5.1 客户端：加批量方法

```java
/** 一次请求多个点位，返回顺序与入参一致。 */
public List<OpenMeteoResponse> fetchCurrentBatch(List<WeatherLocation> locations) {
    return requestBatch(locations, true, false);
}

private List<OpenMeteoResponse> requestBatch(List<WeatherLocation> locations, boolean withCurrent, boolean withDaily) {
    String url = buildBatchUrl(locations, withCurrent, withDaily);
    for (int attempt = 1; ; attempt++) {
        try {
            OpenMeteoResponse[] body = weatherRestTemplate.getForObject(url, OpenMeteoResponse[].class);
            if (body == null || body.length != locations.size()) {
                throw new WeatherFetchException("批量响应数量不符：期望 " + locations.size()
                        + "，实际 " + (body == null ? 0 : body.length));
            }
            return Arrays.asList(body);
        } catch (RuntimeException e) {
            if (attempt >= Math.max(1, properties.getApi().getMaxRetry())) {
                throw new WeatherFetchException("批量抓取失败，已重试 " + attempt + " 次", e);
            }
            sleepQuietly(1000L * attempt);
        }
    }
}

private String buildBatchUrl(List<WeatherLocation> locations, boolean withCurrent, boolean withDaily) {
    String lat = locations.stream().map(l -> String.valueOf(l.getLatitude())).collect(Collectors.joining(","));
    String lon = locations.stream().map(l -> String.valueOf(l.getLongitude())).collect(Collectors.joining(","));
    UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(properties.getApi().getBaseUrl())
            .path("/forecast")
            .queryParam("latitude", lat)
            .queryParam("longitude", lon)
            .queryParam("timezone", "Asia/Shanghai");
    if (withCurrent) {
        builder.queryParam("current", CURRENT_FIELDS);
    }
    if (withDaily) {
        builder.queryParam("daily", DAILY_FIELDS)
                .queryParam("forecast_days", properties.getApi().getForecastDays());
    }
    return builder.build().toUriString();
}
```

### 5.2 服务编排：分批 + 下标回填

```java
private static final int BATCH_SIZE = 20;   // 建议 ≤ 50，控制 URL 长度与单响应体大小

public SyncResult syncCurrent() {
    SyncResult result = new SyncResult();
    List<WeatherLocation> locations = enabledLocations(result);
    if (locations.isEmpty()) {
        return result;
    }
    for (int from = 0; from < locations.size(); from += BATCH_SIZE) {
        List<WeatherLocation> batch = locations.subList(from, Math.min(from + BATCH_SIZE, locations.size()));
        List<WeatherLocation> valid = batch.stream().filter(this::isValid).collect(Collectors.toList());
        if (valid.isEmpty()) {
            continue;
        }
        try {
            List<OpenMeteoResponse> responses = openMeteoClient.fetchCurrentBatch(valid);
            for (int i = 0; i < valid.size(); i++) {
                WeatherLocation location = valid.get(i);
                try {
                    WeatherCurrent current = converter.toCurrent(location, responses.get(i));
                    result.markSuccess(dataWriter.writeCurrent(current), 0);
                } catch (Exception e) {
                    log.error("[{}] 实况入库失败：{}", location.getCode(), e.getMessage(), e);
                    result.markFailed(location.getCode() + "：" + e.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("批量实况抓取失败，本批 {} 个地点跳过：{}", valid.size(), e.getMessage(), e);
            valid.forEach(l -> result.markFailed(l.getCode() + "：" + e.getMessage()));
        }
    }
    return result;
}
```

预报链路同构，仅把 `CURRENT_FIELDS` 换成 `DAILY_FIELDS`、`writeCurrent` 换成 `writeDaily`。

### 5.3 配额护栏（必备，防止重试把预算吃掉）

`max-retry: 3` 在批量模式下最坏也只是 1 → 3 次/轮，但启动同步 + 反复重启仍会叠加。加一个进程内日计数器：

```java
@Component
public class ApiCallBudget {

    private final AtomicInteger used = new AtomicInteger();
    private volatile LocalDate day = LocalDate.now();
    private int limit = 1000;   // 读 weather.api.daily-limit

    public synchronized boolean tryAcquire() {
        LocalDate today = LocalDate.now();
        if (!today.equals(day)) {
            day = today;
            used.set(0);
        }
        return used.incrementAndGet() <= limit;
    }

    public int usedToday() {
        return used.get();
    }
}
```

在 `request()/requestBatch()` 发请求前 `if (!budget.tryAcquire()) throw new WeatherFetchException("今日接口预算已用尽")`；预算用尽时本轮直接跳过（日志 WARN 一条），下一自然日自动恢复。

### 5.4 启动同步改成"只在没数据时跑"

`StartupSyncRunner` 现在无条件跑实况 + 预报（每次重启 +42 次）。改成：

```java
if (locationService.listEnabled().isEmpty() || !weatherCurrentQueryService.hasTodayData()) {
    weatherSyncTask.syncCurrent();
    weatherSyncTask.syncForecast();
}
```

或者直接把 compose 的 `WEATHER_TASK_RUN_ON_STARTUP` 默认值改成 `"false"`。

## 6. 改造后账目

| 项 | 每天请求 |
|---|---|
| 实况（96 轮 × 1 批） | 96 |
| 预报（4 轮 × 1 批） | 4 |
| 启动同步（仅首次部署当天） | 2 |
| 余额（可承受的重试/补抓） | ≈ 898 |
| **合计** | **≈ 102 / 1000** |

余量 90%，之后新增点位几乎不增加调用量（只增加单请求体大小），只有新增"批"才会加 1 次/轮。

## 7. 怎么核对真实调用量

1. **代码打点**（最准）：`RestTemplateConfig` 里加 `ClientHttpRequestInterceptor`，每次请求累加 `ApiCallBudget`，并每轮结束打一条 `当天累计调用 N 次`。
2. **反向代理日志**：如果接口前面挂了 nginx，按 `api.open-meteo.com` 统计 access log。
3. **库表侧核对**：`weather_current` 每天行数应 ≈ 21 × 24 = 504 行（改整点抓之前是 21 × 96 = 2016 行，历史非整点档见第 9 节）。
4. 上游返回 `429 Too Many Requests` 时，`OpenMeteoClient` 目前只当普通 `RuntimeException` 重试 3 次——正好把配额再烧一遍，必须配合 5.3 的门闸和"429 不重试"分支。

## 8. 落地顺序

1. 先改 `OpenMeteoClient` 加批量方法 + `ApiCallBudget` 门闸（不删单点方法，保留兼容）。
2. 再改 `WeatherSyncService` 分批循环。
3. `run-on-startup` 改条件执行。
4. 跑一轮 `syncAll()`，看日志里"共 22 个地点，成功 22"且 HTTP 请求数 = 1。
5. 观察 24 小时，`当天累计调用` 应停在 100 上下。

## 9. 已实施改动（方案 A：实况只取整点）

实况频率从 15 分钟降到 1 小时，22 个点位 × 24 轮 = 528 次/天，加预报 22 × 4 = 88 次，**合计 616 次/天**，
在 1000 次预算内留 384 次余量（够重试与启动同步）。

| 文件 | 改动 |
|---|---|
| `src/main/resources/application.yml` | `weather.task.current-cron` → `0 0 * * * ?` |
| `config/WeatherProperties.java` | `currentCron` 默认值同步改为 `0 0 * * * ?`，注释写明预算口径 |
| `task/WeatherSyncTask.java`、`service/WeatherSyncService.java` | 注释改为"整点档、24 轮/天" |
| `deploy/docker-compose.yaml` | `WEATHER_TASK_CURRENT_CRON` 默认值改为 `0 0 * * * ?` |
| `src/test/.../config/WeatherPropertiesTest.java` | 新增：每天 24 轮 / 每天 4 轮 / 588 ≤ 1000 / 只落整点 |
| `study-warning-app/src/main/resources/db/cleanup-non-hourly-current.sql` | 新增：清掉历史上 15 分钟档的非整点实况行（已并入 `init-all.sql` 第 3 部分） |
| 前端 `api/weather.js` | `nextRun` 由写死的 `'—'` 改为按下一个整点实时算 |
| 前端 `TimelineBar.vue`、`TrendChart.vue`、`mock.js`、`main.css` | 文案「间隔 15 分钟 / 逐 15 分钟档」→「间隔 1 小时 / 逐整点档」 |
| `README.md`（根 + 后端） | 数据链路图、配置示例、限流说明同步为整点口径 |

上线注意：

1. 换 jar 后 `docker compose restart weather-warning`，启动同步仍是 `run-on-startup=true`，当天额外 +42 次，不影响预算。
2. 历史非整点档会让前端时间轴混档，执行 `init-all.sql` 第 3 部分（或拆分版 `cleanup-non-hourly-current.sql`），先跑里面的 `SELECT COUNT(*)` 看行数。
3. 之后若要恢复 15 分钟粒度，先做批量化（第 5 节），否则调用量回到 2016 次/天，超预算 2 倍。
