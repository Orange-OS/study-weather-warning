package com.example.weatherwarning.service;

import com.example.weatherwarning.client.OpenMeteoGridClient;
import com.example.weatherwarning.config.WeatherProperties;
import com.example.weatherwarning.entity.WeatherGridForecast;
import com.example.weatherwarning.enums.GridVariableEnum;
import com.example.weatherwarning.mapper.WeatherGridForecastMapper;
import com.example.weatherwarning.model.GridSample;
import com.example.weatherwarning.model.GridSpec;
import com.example.weatherwarning.model.GridStats;
import com.example.weatherwarning.model.GridSyncResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 格点预报同步：抓「整片网格 × 多个未来时次」，按时次展开入库。
 *
 * <p>与 {@link GridSyncService}（实况场）的关系：共用网格定义与坐标抓取，但写不同的表、走不同的 cron。
 * 这里多出来的两个维度是「起报时次」与「有效时次」，两者之差就是预报时效。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ForecastGridSyncService {

    private final WeatherProperties properties;
    private final OpenMeteoGridClient gridClient;
    private final WeatherGridForecastMapper forecastMapper;
    private final ObjectMapper objectMapper;

    /** 与实况场同理：一轮要跑好几批 + 可能限流退避，禁止并发跑 */
    private final ReentrantLock running = new ReentrantLock();

    public GridSyncResult sync() {
        GridSyncResult result = new GridSyncResult();
        if (!running.tryLock()) {
            log.warn("[forecast-grid] 上一轮预报采集还没结束，本轮跳过");
            result.setSkipped(true);
            return result;
        }
        try {
            return doSync(result);
        } finally {
            running.unlock();
        }
    }

    private GridSyncResult doSync(GridSyncResult result) {
        WeatherProperties.Grid grid = properties.getGrid();
        WeatherProperties.Grid.Forecast cfg = grid.getForecast();
        if (!cfg.isEnabled()) {
            result.setEnabled(false);
            return result;
        }

        List<GridVariableEnum> variables = resolveVariables(cfg, result);
        result.setVariables(variables.size());
        if (variables.isEmpty()) {
            log.error("[forecast-grid] 没有可用的预报要素，本轮终止");
            return result;
        }

        GridSpec spec;
        try {
            spec = GridSpec.of(grid.getBounds().getMinLon(), grid.getBounds().getMinLat(),
                    grid.getBounds().getMaxLon(), grid.getBounds().getMaxLat(), grid.getStep());
        } catch (IllegalArgumentException e) {
            log.error("[forecast-grid] 网格参数不合法：{}", e.getMessage());
            result.addError("网格参数不合法：" + e.getMessage());
            return result;
        }

        long start = System.currentTimeMillis();
        // 起报时刻：上游不返回真实跑批时间，取抓取开始时刻并截断到分钟
        LocalDateTime issueTime = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        log.info("[forecast-grid] 本轮网格：{}，起报 {}", spec.describe(), issueTime);

        LinkedHashMap<String, List<GridSample>> byTime =
                gridClient.fetchHourly(spec, variables, cfg.getForecastDays());

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS);
        int slots = 0;
        int rows = 0;
        int skippedTime = 0;

        for (Map.Entry<String, List<GridSample>> entry : byTime.entrySet()) {
            String timeText = entry.getKey();
            LocalDateTime validTime;
            try {
                validTime = LocalDateTime.parse(timeText);
            } catch (Exception e) {
                log.warn("[forecast-grid] 时次格式无法解析，跳过：{}", timeText);
                continue;
            }
            // hourly 会从今天 00:00 开始给，过去的时次没用；再按 stepHours 抽稀
            if (validTime.isBefore(now)) {
                skippedTime++;
                continue;
            }
            if (!acceptTime(validTime, now, cfg.getStepHours())) {
                continue;
            }

            List<GridSample> samples = entry.getValue();
            int validPoints = countValid(samples);
            if (validPoints == 0) {
                continue;
            }
            slots++;
            // 起报时刻截断到分钟，直接取整会把「39 分钟之后」算成 0 小时，四舍五入更贴近直觉
            int leadHours = (int) Math.round(Duration.between(issueTime, validTime).toMinutes() / 60.0);

            for (GridVariableEnum variable : variables) {
                List<Double> values = collect(samples, variable);
                GridStats stats = GridStats.of(values);
                if (stats.isEmpty()) {
                    continue;
                }
                try {
                    WeatherGridForecast entity = build(spec, variable, issueTime, validTime,
                            leadHours, values, stats);
                    forecastMapper.upsert(entity);
                    rows++;
                } catch (Exception e) {
                    log.error("[forecast-grid] {} @{} 写库失败：{}", variable.getCode(), validTime, e.getMessage(), e);
                    result.addError(variable.getCode() + "@" + validTime + " 写库失败：" + e.getMessage());
                }
            }
        }

        result.setTotalPoints(spec.size());
        result.setRows(rows);
        result.setDataTime(issueTime.toString());
        result.setPurged(purge(cfg.getRetentionDays()));
        result.setCostMs(System.currentTimeMillis() - start);

        log.info("[forecast-grid] 本轮结束：{} 要素 / {} 行 / {} 个未来时次（跳过过去的 {} 个），清理过期 {} 行，耗时 {}ms",
                variables.size(), rows, slots, skippedTime, result.getPurged(), result.getCostMs());
        return result;
    }

    private List<GridVariableEnum> resolveVariables(WeatherProperties.Grid.Forecast cfg, GridSyncResult result) {
        List<GridVariableEnum> list = new ArrayList<>();
        if (cfg.getVariables() == null) {
            return list;
        }
        for (String code : cfg.getVariables()) {
            GridVariableEnum variable = GridVariableEnum.of(code);
            if (variable == null) {
                log.warn("[forecast-grid] 未知要素 '{}'，已跳过", code);
                result.addError("未知要素：" + code);
                continue;
            }
            if (!list.contains(variable)) {
                list.add(variable);
            }
        }
        return list;
    }

    private int countValid(List<GridSample> samples) {
        int count = 0;
        if (samples == null) {
            return 0;
        }
        for (GridSample sample : samples) {
            if (sample != null) {
                count++;
            }
        }
        return count;
    }

    private List<Double> collect(List<GridSample> samples, GridVariableEnum variable) {
        List<Double> values = new ArrayList<>(samples.size());
        for (GridSample sample : samples) {
            values.add(sample == null ? null : sample.value(variable.getCode()));
        }
        return values;
    }

    private WeatherGridForecast build(GridSpec spec, GridVariableEnum variable, LocalDateTime issueTime,
                                      LocalDateTime validTime, int leadHours, List<Double> values,
                                      GridStats stats) throws Exception {
        WeatherGridForecast entity = new WeatherGridForecast();
        entity.setVariable(variable.getCode());
        entity.setLabel(variable.getLabel());
        entity.setUnit(variable.getUnit());
        entity.setIssueTime(issueTime);
        entity.setValidTime(validTime);
        entity.setLeadHours(leadHours);
        entity.setMinLon(spec.getMinLon());
        entity.setMinLat(spec.getMinLat());
        entity.setMaxLon(spec.getMaxLon());
        entity.setMaxLat(spec.getMaxLat());
        entity.setNx(spec.getNx());
        entity.setNy(spec.getNy());
        entity.setDx(spec.getDx());
        entity.setDy(spec.getDy());
        entity.setGridData(objectMapper.writeValueAsString(values));
        entity.setMinValue(stats.getMin());
        entity.setMaxValue(stats.getMax());
        entity.setAvgValue(stats.getAvg());
        entity.setValidCount(stats.getCount());
        return entity;
    }

    private int purge(int retentionDays) {
        if (retentionDays <= 0) {
            return 0;
        }
        try {
            return forecastMapper.deleteBefore(LocalDateTime.now().minusDays(retentionDays));
        } catch (Exception e) {
            log.warn("[forecast-grid] 清理过期起报失败：{}", e.getMessage());
            return 0;
        }
    }

    /**
     * 时次筛选：只保留未来时次，并按时次间隔抽稀（stepHours ≤ 1 表示不抽稀）。
     * <p>抽稀按「整点小时能被 stepHours 整除」判断，这样不同起报时次选出的档位是对齐的。</p>
     */
    static boolean acceptTime(LocalDateTime validTime, LocalDateTime now, int stepHours) {
        if (validTime.isBefore(now)) {
            return false;
        }
        return stepHours <= 1 || validTime.getHour() % stepHours == 0;
    }

}
