package com.example.weatherwarning.schedule;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.config.WeatherProperties;
import com.example.weatherwarning.dto.ScheduleTaskUpdateRequest;
import com.example.weatherwarning.dto.ScheduleTaskView;
import com.example.weatherwarning.entity.GridSource;
import com.example.weatherwarning.entity.ScheduleTask;
import com.example.weatherwarning.entity.ScheduleTaskLog;
import com.example.weatherwarning.entity.ScheduleTaskLogLine;
import com.example.weatherwarning.mapper.GridSourceMapper;
import com.example.weatherwarning.mapper.ScheduleTaskMapper;
import com.example.weatherwarning.model.SyncResult;
import com.example.weatherwarning.task.WeatherSyncTask;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 任务调度管理器。
 *
 * <p>系统天气任务（sys_schedule_task）与网格下载任务（weather_grid_source）统一在这里
 * 查看、启停、改 cron、改参数和查日志。天气任务使用独立线程池按 DB 里的 cron 动态注册，
 * 网格任务仍由 {@link GridScheduleRegistry} 按数据源表调度，修改后立即对账生效。</p>
 */
@Slf4j
@Service
@Order(0)
@RequiredArgsConstructor
public class ScheduleTaskManager implements ApplicationRunner {

    public static final String WEATHER_CURRENT_KEY = "weather-current";
    public static final String WEATHER_FORECAST_KEY = "weather-forecast";
    public static final String TYPE_WEATHER_CURRENT = "WEATHER_CURRENT";
    public static final String TYPE_WEATHER_FORECAST = "WEATHER_FORECAST";
    public static final String TYPE_GRID_SOURCE = "GRID_SOURCE";

    private static final String GRID_KEY_PREFIX = "grid-source-";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int SCHEDULER_POOL_SIZE = 4;

    private final ScheduleTaskMapper taskMapper;
    private final GridSourceMapper gridSourceMapper;
    private final GridProperties gridProperties;
    private final WeatherProperties weatherProperties;
    private final WeatherSyncTask weatherSyncTask;
    private final ScheduleTaskLogService logService;
    private final GridScheduleRegistry gridScheduleRegistry;
    private final GridScheduleTaskRunner gridTaskRunner;

    private final Map<String, Registration> registrations = new ConcurrentHashMap<>();
    private final Map<String, AtomicBoolean> running = new ConcurrentHashMap<>();

    private ThreadPoolTaskScheduler scheduler;

    @PostConstruct
    public void init() {
        scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(SCHEDULER_POOL_SIZE);
        scheduler.setThreadNamePrefix("schedule-task-");
        scheduler.setDaemon(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
    }

    /**
     * 在启动同步任务（StartupSyncRunner）之前注册调度，避免启动同步耗时较长时调度器迟迟不生效。
     */
    @Override
    public synchronized void run(ApplicationArguments args) {
        try {
            ensureBuiltInTasks();
            List<ScheduleTask> tasks = taskMapper.selectList(Wrappers.<ScheduleTask>lambdaQuery()
                    .in(ScheduleTask::getTaskType, Arrays.asList(TYPE_WEATHER_CURRENT, TYPE_WEATHER_FORECAST))
                    .orderByAsc(ScheduleTask::getId));
            for (ScheduleTask task : tasks) {
                applyWeatherTask(task);
            }
            log.info("任务调度器已加载 {} 个系统任务", registrations.size());
        } catch (Exception e) {
            log.error("加载系统任务调度配置失败，请确认已执行最新 init-all.sql", e);
        }
        try {
            gridScheduleRegistry.reconcileNow();
        } catch (Exception e) {
            log.error("加载网格下载任务调度配置失败", e);
        }
    }

    @PreDestroy
    public void destroy() {
        for (Registration registration : registrations.values()) {
            registration.future.cancel(false);
        }
        registrations.clear();
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }

    /* ── 对外管理操作 ─────────────────────────────────────── */

    public List<ScheduleTaskView> listTasks() {
        List<ScheduleTaskView> result = new ArrayList<>();
        List<ScheduleTask> tasks = taskMapper.selectList(Wrappers.<ScheduleTask>lambdaQuery()
                .in(ScheduleTask::getTaskType, Arrays.asList(TYPE_WEATHER_CURRENT, TYPE_WEATHER_FORECAST))
                .orderByAsc(ScheduleTask::getId));
        for (ScheduleTask task : tasks) {
            result.add(toView(task));
        }
        List<GridSource> sources = gridSourceMapper.selectList(Wrappers.<GridSource>lambdaQuery()
                .orderByDesc(GridSource::getPriority)
                .orderByAsc(GridSource::getId));
        for (GridSource source : sources) {
            result.add(toView(source));
        }
        return result;
    }

    public synchronized ScheduleTaskView updateTask(String key, ScheduleTaskUpdateRequest request) {
        if (request == null) {
            throw ApiException.badRequest("请求体不能为空");
        }
        if (isGridKey(key)) {
            return updateGridTask(key, request);
        }
        return updateWeatherTask(key, request);
    }

    public synchronized ScheduleTaskView setEnabled(String key, boolean enabled) {
        if (isGridKey(key)) {
            GridSource source = requireGridSource(key);
            source.setEnabled(enabled ? 1 : 0);
            gridSourceMapper.updateById(source);
            gridScheduleRegistry.reconcileNow();
            return findView(key);
        }
        ScheduleTask task = requireWeatherTask(key);
        task.setEnabled(enabled ? 1 : 0);
        taskMapper.updateById(task);
        applyWeatherTask(task);
        return toView(task);
    }

    public ScheduleTaskView runTask(String key) {
        ScheduleTaskView view = findView(key);
        if (view == null) {
            throw ApiException.notFound("任务不存在：" + key);
        }
        AtomicBoolean flag = running.computeIfAbsent(key, k -> new AtomicBoolean(false));
        if (flag.get()) {
            throw ApiException.conflict("任务正在执行中，请稍后再试");
        }
        scheduler.execute(() -> runGuarded(key, view.getName(), ScheduleTaskLogService.TRIGGER_MANUAL,
                () -> executeTask(key, ScheduleTaskLogService.TRIGGER_MANUAL)));
        return view;
    }

    public List<ScheduleTaskLog> listLogs(String key, int limit) {
        if (findView(key) == null) {
            throw ApiException.notFound("任务不存在：" + key);
        }
        return logService.recent(key, limit);
    }

    public List<ScheduleTaskLogLine> listLogLines(Long logId) {
        return logService.lines(logId);
    }

    /* ── 天气任务 ─────────────────────────────────────────── */

    private void ensureBuiltInTasks() {
        WeatherProperties.Task config = weatherProperties.getTask();
        ensureWeatherTask(WEATHER_CURRENT_KEY, "实况同步", TYPE_WEATHER_CURRENT,
                "按整点抓取全部启用点位的实况数据",
                config.getCurrentCron(), config.getZone());
        ensureWeatherTask(WEATHER_FORECAST_KEY, "预报同步", TYPE_WEATHER_FORECAST,
                "抓取未来逐日预报数据",
                config.getForecastCron(), config.getZone());
    }

    private void ensureWeatherTask(String key, String name, String type, String description,
                                   String cron, String zone) {
        ScheduleTask existing = taskMapper.selectOne(Wrappers.<ScheduleTask>lambdaQuery()
                .eq(ScheduleTask::getTaskKey, key));
        if (existing != null) {
            return;
        }
        ScheduleTask task = new ScheduleTask();
        task.setTaskKey(key);
        task.setTaskName(name);
        task.setTaskType(type);
        task.setDescription(description);
        task.setCronExpression(cron);
        task.setZone(StringUtils.hasText(zone) ? zone : "Asia/Shanghai");
        task.setEnabled(1);
        task.setParamsJson("{}");
        taskMapper.insert(task);
    }

    private void applyWeatherTask(ScheduleTask task) {
        String key = task.getTaskKey();
        Registration old = registrations.remove(key);
        if (old != null) {
            old.future.cancel(false);
        }
        if (!task.isActive()) {
            log.info("系统任务 [{}] 已停用", key);
            return;
        }
        if (!weatherProperties.getTask().isEnabled()) {
            log.info("weather.task.enabled=false，系统任务 [{}] 不注册", key);
            return;
        }
        String cron = trimToNull(task.getCronExpression());
        String zone = trimToNull(task.getZone());
        if (zone == null) {
            zone = weatherProperties.getTask().getZone();
        }
        if (cron == null || !CronExpression.isValidExpression(cron)) {
            log.error("系统任务 [{}] cron 非法，已跳过：{}", key, task.getCronExpression());
            return;
        }
        if (!isValidZone(zone)) {
            log.error("系统任务 [{}] 时区非法，已跳过：{}", key, zone);
            return;
        }
        try {
            String taskName = task.getTaskName();
            ScheduledFuture<?> future = scheduler.schedule(
                    () -> runGuarded(key, taskName, ScheduleTaskLogService.TRIGGER_SCHEDULE,
                            () -> executeTask(key, ScheduleTaskLogService.TRIGGER_SCHEDULE)),
                    new CronTrigger(cron, TimeZone.getTimeZone(zone)));
            registrations.put(key, new Registration(cron, zone, future));
            log.info("系统任务 [{}] 已注册调度：cron={} ({})", key, cron, zone);
        } catch (Exception e) {
            log.error("注册系统任务 [{}] 调度失败", key, e);
        }
    }

    private ScheduleTaskView updateWeatherTask(String key, ScheduleTaskUpdateRequest request) {
        ScheduleTask task = requireWeatherTask(key);
        String cron = request.getCron() != null ? trimToNull(request.getCron()) : task.getCronExpression();
        String zone = request.getZone() != null ? trimToNull(request.getZone()) : task.getZone();
        if (!StringUtils.hasText(zone)) {
            zone = weatherProperties.getTask().getZone();
        }
        JsonNode params = request.getParams() != null ? request.getParams() : parseParams(task.getParamsJson());
        validateCronAndZone(cron, zone);
        validateWeatherParams(task.getTaskType(), params);
        task.setCronExpression(cron);
        task.setZone(zone);
        task.setParamsJson(writeJson(params));
        taskMapper.updateById(task);
        applyWeatherTask(task);
        return toView(task);
    }

    private void executeTask(String key, String triggerType) {
        if (isGridKey(key)) {
            executeGrid(key, triggerType);
        } else {
            executeWeather(key, triggerType);
        }
    }

    private void executeWeather(String key, String triggerType) {
        ScheduleTask task = findWeatherTask(key);
        if (task == null) {
            log.warn("系统任务不存在：{}", key);
            return;
        }
        JsonNode params = parseParams(task.getParamsJson());
        Collection<String> locationCodes = parseLocationCodes(params.get("locationCodes"));
        Integer forecastDays = params.has("forecastDays") && params.get("forecastDays").isNumber()
                ? params.get("forecastDays").asInt() : null;
        LocalDateTime startedAt = LocalDateTime.now();
        Long logId = logService.start(key, task.getTaskName(), triggerType);
        try {
            SyncResult result;
            if (TYPE_WEATHER_FORECAST.equals(task.getTaskType())) {
                result = weatherSyncTask.syncForecast(locationCodes, forecastDays);
            } else {
                result = weatherSyncTask.syncCurrent(locationCodes);
            }
            String status = result.getTotal() > 0 && result.getSuccess() == 0 && result.getFailed() > 0
                    ? ScheduleTaskLogService.STATUS_FAILED
                    : ScheduleTaskLogService.STATUS_SUCCESS;
            logService.finish(logId, key, status, buildSyncMessage(result), startedAt);
        } catch (Throwable t) {
            log.error("系统任务 [{}] 执行异常", key, t);
            logService.finish(logId, key, ScheduleTaskLogService.STATUS_FAILED,
                    "异常：" + t.getMessage(), startedAt);
        }
    }

    /* ── 网格任务 ─────────────────────────────────────────── */

    private ScheduleTaskView updateGridTask(String key, ScheduleTaskUpdateRequest request) {
        GridSource source = requireGridSource(key);
        String cron = request.getCron() != null
                ? trimToNull(request.getCron()) : effectiveGridCron(source);
        String zone = request.getZone() != null
                ? trimToNull(request.getZone()) : effectiveGridZone(source);
        validateCronAndZone(cron, zone);

        ObjectNode merged = gridParams(source);
        if (request.getParams() != null) {
            JsonNode input = request.getParams();
            if (!input.isObject()) {
                throw ApiException.badRequest("参数必须是 JSON 对象");
            }
            Iterator<Map.Entry<String, JsonNode>> fields = input.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (!GRID_PARAM_KEYS.contains(field.getKey())) {
                    throw ApiException.badRequest("不支持的参数：" + field.getKey());
                }
                merged.set(field.getKey(), field.getValue());
            }
        }
        validateGridParams(merged);
        applyGridParams(source, merged);
        source.setPollCron(cron);
        source.setZone(zone);
        gridSourceMapper.updateById(source);
        gridScheduleRegistry.reconcileNow();
        return findView(key);
    }

    private void executeGrid(String key, String triggerType) {
        Long sourceId = gridSourceId(key);
        GridSource source = sourceId == null ? null : gridSourceMapper.selectById(sourceId);
        if (source == null) {
            log.warn("网格任务数据源不存在：{}", key);
            return;
        }
        gridTaskRunner.run(source.getId(), source.getSourceCode(), source.getSourceName(), triggerType);
    }

    private ObjectNode gridParams(GridSource source) {
        ObjectNode node = MAPPER.createObjectNode();
        if (source.getLookbackHours() != null) {
            node.put("lookbackHours", source.getLookbackHours());
        }
        if (source.getRetentionDays() != null) {
            node.put("retentionDays", source.getRetentionDays());
        }
        if (source.getPriority() != null) {
            node.put("priority", source.getPriority());
        }
        node.put("paramCodes", source.getParamCodes());
        node.put("initHours", source.getInitHours());
        node.put("stepsSpec", source.getStepsSpec());
        return node;
    }

    private void validateGridParams(JsonNode params) {
        if (params == null || !params.isObject()) {
            throw ApiException.badRequest("参数必须是 JSON 对象");
        }
        Iterator<String> names = params.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!GRID_PARAM_KEYS.contains(name)) {
                throw ApiException.badRequest("不支持的参数：" + name);
            }
        }
        if (params.has("lookbackHours") && !params.get("lookbackHours").isNull()) {
            int value = requireInt(params, "lookbackHours");
            if (value < 6 || value > 720) {
                throw ApiException.badRequest("lookbackHours 需在 6~720 之间");
            }
        }
        if (params.has("retentionDays") && !params.get("retentionDays").isNull()) {
            int value = requireInt(params, "retentionDays");
            if (value < 0 || value > 365) {
                throw ApiException.badRequest("retentionDays 需在 0~365 之间");
            }
        }
        if (params.has("priority") && !params.get("priority").isNull()) {
            requireInt(params, "priority");
        }
        if (params.has("initHours") && !params.get("initHours").isNull()) {
            String text = params.get("initHours").isTextual()
                    ? params.get("initHours").asText() : null;
            if (text == null || !validInitHours(text)) {
                throw ApiException.badRequest("initHours 需为 0~23 的逗号分隔时次");
            }
        }
        if (params.has("paramCodes") && !params.get("paramCodes").isNull()
                && !params.get("paramCodes").isTextual()) {
            throw ApiException.badRequest("paramCodes 需为字符串或 null");
        }
        if (params.has("stepsSpec") && !params.get("stepsSpec").isNull()) {
            if (!params.get("stepsSpec").isTextual()
                    || !StringUtils.hasText(params.get("stepsSpec").asText())) {
                throw ApiException.badRequest("stepsSpec 不能为空");
            }
        }
    }

    private void applyGridParams(GridSource source, JsonNode params) {
        if (params.has("lookbackHours")) {
            source.setLookbackHours(params.get("lookbackHours").isNull() ? null : params.get("lookbackHours").asInt());
        }
        if (params.has("retentionDays")) {
            source.setRetentionDays(params.get("retentionDays").isNull() ? null : params.get("retentionDays").asInt());
        }
        if (params.has("priority")) {
            source.setPriority(params.get("priority").isNull() ? null : params.get("priority").asInt());
        }
        if (params.has("paramCodes")) {
            source.setParamCodes(params.get("paramCodes").isNull() ? null : params.get("paramCodes").asText());
        }
        if (params.has("initHours")) {
            source.setInitHours(params.get("initHours").isNull() ? null : params.get("initHours").asText());
        }
        if (params.has("stepsSpec")) {
            source.setStepsSpec(params.get("stepsSpec").isNull() ? null : params.get("stepsSpec").asText());
        }
    }

    private String effectiveGridCron(GridSource source) {
        return StringUtils.hasText(source.getPollCron()) ? source.getPollCron().trim() : gridProperties.getDefaultCron();
    }

    private String effectiveGridZone(GridSource source) {
        return StringUtils.hasText(source.getZone()) ? source.getZone().trim() : gridProperties.getZone();
    }

    /* ── 参数校验与转换 ───────────────────────────────────── */

    private void validateWeatherParams(String taskType, JsonNode params) {
        if (params == null || !params.isObject()) {
            throw ApiException.badRequest("参数必须是 JSON 对象");
        }
        List<String> allowed = TYPE_WEATHER_FORECAST.equals(taskType)
                ? Arrays.asList("locationCodes", "forecastDays")
                : Collections.singletonList("locationCodes");
        Iterator<String> names = params.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!allowed.contains(name)) {
                throw ApiException.badRequest("不支持的参数：" + name);
            }
        }
        if (params.has("locationCodes") && !params.get("locationCodes").isNull()) {
            JsonNode codes = params.get("locationCodes");
            if (!codes.isArray() && !codes.isTextual()) {
                throw ApiException.badRequest("locationCodes 需为字符串或字符串数组");
            }
            if (codes.isArray()) {
                for (JsonNode code : codes) {
                    if (!code.isTextual()) {
                        throw ApiException.badRequest("locationCodes 数组只能包含字符串");
                    }
                }
            }
        }
        if (params.has("forecastDays") && !params.get("forecastDays").isNull()) {
            int days = requireInt(params, "forecastDays");
            if (days < 1 || days > 16) {
                throw ApiException.badRequest("forecastDays 需在 1~16 之间");
            }
        }
    }

    private void validateCronAndZone(String cron, String zone) {
        if (!StringUtils.hasText(cron) || !CronExpression.isValidExpression(cron)) {
            throw ApiException.badRequest("cron 表达式不合法：" + cron);
        }
        if (!isValidZone(zone)) {
            throw ApiException.badRequest("时区不合法：" + zone);
        }
    }

    private int requireInt(JsonNode params, String field) {
        JsonNode value = params.get(field);
        if (value == null || !value.isIntegralNumber()) {
            throw ApiException.badRequest(field + " 需为整数");
        }
        return value.asInt();
    }

    private boolean validInitHours(String text) {
        String[] parts = text.split(",");
        for (String part : parts) {
            String value = part.trim();
            if (value.isEmpty()) {
                continue;
            }
            try {
                int hour = Integer.parseInt(value);
                if (hour < 0 || hour > 23) {
                    return false;
                }
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    private boolean isValidZone(String zone) {
        if (!StringUtils.hasText(zone)) {
            return false;
        }
        try {
            ZoneId.of(zone.trim());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Collection<String> parseLocationCodes(JsonNode node) {
        if (node == null || node.isNull()) {
            return Collections.emptyList();
        }
        List<String> codes = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode item : node) {
                if (item.isTextual() && StringUtils.hasText(item.asText())) {
                    codes.add(item.asText().trim());
                }
            }
        } else if (node.isTextual()) {
            for (String item : node.asText().split(",")) {
                if (StringUtils.hasText(item)) {
                    codes.add(item.trim());
                }
            }
        }
        return codes;
    }

    private JsonNode parseParams(String json) {
        if (!StringUtils.hasText(json)) {
            return MAPPER.createObjectNode();
        }
        try {
            JsonNode node = MAPPER.readTree(json);
            return node != null && node.isObject() ? node : MAPPER.createObjectNode();
        } catch (Exception e) {
            log.warn("任务参数不是合法 JSON，已忽略：{}", json);
            return MAPPER.createObjectNode();
        }
    }

    private String writeJson(JsonNode node) {
        try {
            return MAPPER.writeValueAsString(node);
        } catch (Exception e) {
            throw ApiException.badRequest("参数无法序列化");
        }
    }

    private String buildSyncMessage(SyncResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append("共 ").append(result.getTotal()).append(" 个点位，成功 ")
                .append(result.getSuccess()).append("，失败 ").append(result.getFailed());
        if (result.getCurrentRows() > 0) {
            sb.append("，写入实况 ").append(result.getCurrentRows()).append(" 行");
        }
        if (result.getDailyRows() > 0) {
            sb.append("，写入预报 ").append(result.getDailyRows()).append(" 行");
        }
        if (!result.getErrors().isEmpty()) {
            sb.append("；").append(result.getErrors().get(0));
        }
        return sb.toString();
    }

    /* ── 视图与查询 ───────────────────────────────────────── */

    private ScheduleTaskView findView(String key) {
        for (ScheduleTaskView view : listTasks()) {
            if (key.equals(view.getKey())) {
                return view;
            }
        }
        return null;
    }

    private ScheduleTaskView toView(ScheduleTask task) {
        ScheduleTaskView view = new ScheduleTaskView();
        view.setKey(task.getTaskKey());
        view.setName(task.getTaskName());
        view.setType(task.getTaskType());
        view.setDescription(task.getDescription());
        view.setCron(trimToNull(task.getCronExpression()));
        view.setZone(StringUtils.hasText(task.getZone())
                ? task.getZone().trim() : weatherProperties.getTask().getZone());
        view.setEnabled(task.isActive());
        view.setParams(parseParams(task.getParamsJson()));
        view.setLastRunAt(task.getLastRunAt());
        view.setLastStatus(task.getLastStatus());
        view.setLastMessage(task.getLastMessage());
        view.setLastCostMs(task.getLastCostMs());
        boolean effective = task.isActive() && weatherProperties.getTask().isEnabled();
        view.setNextRunAt(nextRun(task.getCronExpression(), view.getZone(), effective));
        return view;
    }

    private ScheduleTaskView toView(GridSource source) {
        ScheduleTaskView view = new ScheduleTaskView();
        String key = GridScheduleTaskRunner.taskKey(source.getId());
        view.setKey(key);
        view.setName(GridScheduleTaskRunner.buildTaskName(source.getSourceName(), source.getSourceCode()));
        view.setType(TYPE_GRID_SOURCE);
        view.setDescription("网格数据源：" + source.getSourceCode());
        view.setCron(effectiveGridCron(source));
        view.setZone(effectiveGridZone(source));
        view.setEnabled(source.isActive());
        view.setParams(gridParams(source));
        ScheduleTaskLog latest = logService.latest(key);
        if (latest != null) {
            view.setLastRunAt(latest.getFinishedAt() != null ? latest.getFinishedAt() : latest.getStartedAt());
            view.setLastStatus(latest.getStatus());
            view.setLastMessage(latest.getMessage());
            view.setLastCostMs(latest.getCostMs());
        }
        boolean effective = source.isActive() && gridProperties.isEnabled();
        view.setNextRunAt(nextRun(view.getCron(), view.getZone(), effective));
        return view;
    }

    private LocalDateTime nextRun(String cron, String zone, boolean effective) {
        if (!effective || !StringUtils.hasText(cron) || !StringUtils.hasText(zone)) {
            return null;
        }
        try {
            if (!CronExpression.isValidExpression(cron) || !isValidZone(zone)) {
                return null;
            }
            LocalDateTime now = LocalDateTime.now(ZoneId.of(zone.trim()));
            return CronExpression.parse(cron.trim()).next(now);
        } catch (Exception e) {
            return null;
        }
    }

    private ScheduleTask findWeatherTask(String key) {
        return taskMapper.selectOne(Wrappers.<ScheduleTask>lambdaQuery()
                .eq(ScheduleTask::getTaskKey, key));
    }

    private ScheduleTask requireWeatherTask(String key) {
        ScheduleTask task = findWeatherTask(key);
        if (task == null) {
            throw ApiException.notFound("任务不存在：" + key);
        }
        return task;
    }

    private GridSource requireGridSource(String key) {
        Long id = gridSourceId(key);
        GridSource source = id == null ? null : gridSourceMapper.selectById(id);
        if (source == null) {
            throw ApiException.notFound("任务不存在：" + key);
        }
        return source;
    }

    private boolean isGridKey(String key) {
        return key != null && key.startsWith(GRID_KEY_PREFIX);
    }

    private Long gridSourceId(String key) {
        if (!isGridKey(key)) {
            return null;
        }
        try {
            return Long.valueOf(key.substring(GRID_KEY_PREFIX.length()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private void runGuarded(String key, String taskName, String triggerType, Runnable body) {
        AtomicBoolean flag = running.computeIfAbsent(key, k -> new AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            logService.recordSkipped(key, taskName, triggerType, "上一轮仍在执行，本轮跳过");
            return;
        }
        try {
            body.run();
        } finally {
            flag.set(false);
        }
    }

    private static final Set<String> GRID_PARAM_KEYS = new HashSet<>(Arrays.asList(
            "lookbackHours", "retentionDays", "priority", "paramCodes", "initHours", "stepsSpec"));

    private static class Registration {
        private final String cron;
        private final String zone;
        private final ScheduledFuture<?> future;

        private Registration(String cron, String zone, ScheduledFuture<?> future) {
            this.cron = cron;
            this.zone = zone;
            this.future = future;
        }
    }
}
