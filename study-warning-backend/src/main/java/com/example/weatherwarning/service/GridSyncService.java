package com.example.weatherwarning.service;

import com.example.weatherwarning.client.OpenMeteoGridClient;
import com.example.weatherwarning.config.WeatherProperties;
import com.example.weatherwarning.entity.WeatherGrid;
import com.example.weatherwarning.enums.GridVariableEnum;
import com.example.weatherwarning.mapper.WeatherGridMapper;
import com.example.weatherwarning.model.GridSample;
import com.example.weatherwarning.model.GridSpec;
import com.example.weatherwarning.model.GridStats;
import com.example.weatherwarning.model.GridSyncResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 格点场同步编排：生成网格 → 分块抓取 → 按要素展开成场 → 统计 → 幂等写库 → 清理过期。
 *
 * <p>和点位采集是两条独立链路：点位是「21 个区县各一个值」，
 * 格点是「整片区域每 5km 一个值」，两者的刷新频率、请求量、存储形态都不同，
 * 因此单独一张表、单独一条 cron，互不牵连。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GridSyncService {

    private final WeatherProperties properties;
    private final OpenMeteoGridClient gridClient;
    private final WeatherGridMapper gridMapper;
    private final ObjectMapper objectMapper;

    /**
     * 防重入：一轮 12 批 + 限流退避可能跑两三分钟，而 cron 每小时一次、
     * 启动采集也可能与 cron 撞上。两轮并发会把上游每分钟限流打满（实测 429），所以只允许一轮在跑。
     */
    private final ReentrantLock running = new ReentrantLock();

    /**
     * 采一轮格点场。
     */
    public GridSyncResult sync() {
        GridSyncResult result = new GridSyncResult();
        if (!running.tryLock()) {
            log.warn("[grid] 上一轮采集还没结束，本轮跳过（避免并发请求打满上游限流）");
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
        WeatherProperties.Grid cfg = properties.getGrid();
        if (!cfg.isEnabled()) {
            result.setEnabled(false);
            log.debug("[grid] weather.grid.enabled=false，本轮跳过");
            return result;
        }

        List<GridVariableEnum> variables = resolveVariables(cfg, result);
        result.setVariables(variables.size());
        if (variables.isEmpty()) {
            log.error("[grid] 没有可用的格点要素，本轮终止");
            return result;
        }

        GridSpec spec;
        try {
            spec = GridSpec.of(cfg.getBounds().getMinLon(), cfg.getBounds().getMinLat(),
                    cfg.getBounds().getMaxLon(), cfg.getBounds().getMaxLat(), cfg.getStep());
        } catch (IllegalArgumentException e) {
            log.error("[grid] 网格参数不合法：{}", e.getMessage());
            result.addError("网格参数不合法：" + e.getMessage());
            return result;
        }
        log.info("[grid] 本轮网格：{}", spec.describe());

        long start = System.currentTimeMillis();
        List<GridSample> samples = gridClient.fetchAll(spec, variables);

        int validPoints = 0;
        String dataTime = null;
        for (GridSample sample : samples) {
            if (sample == null) {
                continue;
            }
            validPoints++;
            if (StringUtils.hasText(sample.getTime())
                    && (dataTime == null || sample.getTime().compareTo(dataTime) > 0)) {
                dataTime = sample.getTime();
            }
        }
        result.setTotalPoints(spec.size());
        result.setValidPoints(validPoints);

        if (validPoints == 0 || dataTime == null) {
            log.error("[grid] 本轮没有任何有效格点（有效 {} / 共 {}），判定上游不可用", validPoints, spec.size());
            result.addError("本轮无有效格点");
            result.setCostMs(System.currentTimeMillis() - start);
            return result;
        }

        LocalDateTime time = LocalDateTime.parse(dataTime);
        result.setDataTime(time.toString());

        for (GridVariableEnum variable : variables) {
            List<Double> values = collect(samples, variable);
            GridStats stats = GridStats.of(values);
            if (stats.isEmpty()) {
                log.warn("[grid] 要素 {} 本轮全部缺测，跳过", variable.getCode());
                result.addError("要素全缺测：" + variable.getCode());
                continue;
            }
            try {
                WeatherGrid grid = build(spec, variable, time, values, stats);
                gridMapper.upsert(grid);
                result.setRows(result.getRows() + 1);
                log.info("[grid] {} 写入：{}（{} ~ {}，均值 {}，有效 {}/{}）",
                        variable.getCode(), grid.getUnit(),
                        round3(stats.getMin()), round3(stats.getMax()), round3(stats.getAvg()),
                        stats.getCount(), spec.size());
            } catch (Exception e) {
                log.error("[grid] 要素 {} 写库失败：{}", variable.getCode(), e.getMessage(), e);
                result.addError(variable.getCode() + " 写库失败：" + e.getMessage());
            }
        }

        int purged = purge(cfg.getRetentionDays());
        result.setPurged(purged);
        result.setCostMs(System.currentTimeMillis() - start);
        log.info("[grid] 本轮结束：{} 要素 / {} 行，有效格点 {}/{}，清理过期 {} 行，耗时 {}ms",
                variables.size(), result.getRows(), validPoints, spec.size(),
                purged, result.getCostMs());
        return result;
    }

    /**
     * 配置里的要素名 → 枚举，未知的告警跳过。
     */
    private List<GridVariableEnum> resolveVariables(WeatherProperties.Grid cfg, GridSyncResult result) {
        List<GridVariableEnum> list = new ArrayList<>();
        if (cfg.getVariables() == null) {
            return list;
        }
        for (String code : cfg.getVariables()) {
            GridVariableEnum variable = GridVariableEnum.of(code);
            if (variable == null) {
                log.warn("[grid] 未知要素 '{}'，已跳过（可选：temperature_2m / relative_humidity_2m / "
                        + "precipitation / wind_speed_10m / wind_direction_10m / pressure_msl 等）", code);
                result.addError("未知要素：" + code);
                continue;
            }
            if (!list.contains(variable)) {
                list.add(variable);
            }
        }
        return list;
    }

    /**
     * 把「点列表」按要素展开成「一维场」，下标与网格一致，缺测为 null。
     */
    private List<Double> collect(List<GridSample> samples, GridVariableEnum variable) {
        List<Double> values = new ArrayList<>(samples.size());
        for (GridSample sample : samples) {
            values.add(sample == null ? null : sample.value(variable.getCode()));
        }
        return values;
    }

    private WeatherGrid build(GridSpec spec, GridVariableEnum variable, LocalDateTime time,
                              List<Double> values, GridStats stats) throws Exception {
        WeatherGrid grid = new WeatherGrid();
        grid.setVariable(variable.getCode());
        grid.setLabel(variable.getLabel());
        grid.setUnit(variable.getUnit());
        grid.setDataTime(time);
        grid.setMinLon(spec.getMinLon());
        grid.setMinLat(spec.getMinLat());
        grid.setMaxLon(spec.getMaxLon());
        grid.setMaxLat(spec.getMaxLat());
        grid.setNx(spec.getNx());
        grid.setNy(spec.getNy());
        grid.setDx(spec.getDx());
        grid.setDy(spec.getDy());
        grid.setGridData(objectMapper.writeValueAsString(values));
        grid.setMinValue(stats.getMin());
        grid.setMaxValue(stats.getMax());
        grid.setAvgValue(stats.getAvg());
        grid.setValidCount(stats.getCount());
        return grid;
    }

    /**
     * 清理过期场次；retentionDays <= 0 表示保留全部。
     */
    private int purge(int retentionDays) {
        if (retentionDays <= 0) {
            return 0;
        }
        try {
            return gridMapper.deleteBefore(LocalDateTime.now().minusDays(retentionDays));
        } catch (Exception e) {
            log.warn("[grid] 清理过期场次失败：{}", e.getMessage());
            return 0;
        }
    }

    private double round3(double v) {
        return Math.round(v * 1000d) / 1000d;
    }
}
