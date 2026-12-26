package com.example.weatherwarning.service;

import com.example.weatherwarning.client.OpenMeteoClient;
import com.example.weatherwarning.convert.WeatherConverter;
import com.example.weatherwarning.entity.WeatherCurrent;
import com.example.weatherwarning.entity.WeatherDaily;
import com.example.weatherwarning.entity.WeatherLocation;
import com.example.weatherwarning.model.SyncResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 天气同步编排：从数据库读取点位 → 抓取 → 转换 → 写库。
 * <p>实况与预报是两条独立链路：实况只取整点档（每天 24 轮），daily 为每天 4 次跑批，
 * 两者频率差一个数量级，因此各自一个入口、各自的定时任务与 cron，互不牵连。</p>
 * <p>单地点失败只记录日志并继续，不中断整轮。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeatherSyncService {

    private final WeatherLocationService locationService;
    private final OpenMeteoClient openMeteoClient;
    private final WeatherConverter converter;
    private final WeatherDataWriter dataWriter;

    /**
     * 实况同步（高频）。只请求 current 字段，只写 weather_current。
     */
    public SyncResult syncCurrent() {
        return syncCurrent(Collections.emptyList());
    }

    /**
     * 实况同步，可按点位编码过滤；locationCodes 为空表示全部启用点位。
     */
    public SyncResult syncCurrent(Collection<String> locationCodes) {
        SyncResult result = new SyncResult();
        List<WeatherLocation> locations = enabledLocations(result, locationCodes);
        if (locations.isEmpty()) {
            return result;
        }

        long start = System.currentTimeMillis();
        for (WeatherLocation location : locations) {
            if (!isValid(location)) {
                log.error("地点配置不合法（缺少编码或经纬度），已跳过：id={} code={} name={}",
                        location.getId(), location.getCode(), location.getName());
                result.markFailed("配置不合法：" + location.getCode());
                continue;
            }
            long oneStart = System.currentTimeMillis();
            try {
                WeatherCurrent current = converter.toCurrent(location, openMeteoClient.fetchCurrent(location));
                int rows = dataWriter.writeCurrent(current);
                result.markSuccess(rows, 0);
                log.info("[{} {}] 实况抓取成功：观测时间 {}，耗时 {}ms",
                        location.getCode(), location.getName(), current.getDataTime(),
                        System.currentTimeMillis() - oneStart);
            } catch (Exception e) {
                log.error("[{} {}] 实况抓取或入库失败：{}",
                        location.getCode(), location.getName(), e.getMessage(), e);
                result.markFailed(location.getCode() + "：" + e.getMessage());
            }
        }

        log.info("实况同步结束：共 {} 个地点，成功 {}，失败 {}，写入 {} 行，总耗时 {}ms",
                result.getTotal(), result.getSuccess(), result.getFailed(),
                result.getCurrentRows(), System.currentTimeMillis() - start);
        return result;
    }

    /**
     * 预报同步（低频）。只请求 daily 字段，只写 weather_daily。
     */
    public SyncResult syncForecast() {
        return syncForecast(Collections.emptyList(), null);
    }

    /**
     * 预报同步，可按点位编码过滤，并允许临时覆盖预报天数；参数为空时沿用全局配置。
     */
    public SyncResult syncForecast(Collection<String> locationCodes, Integer forecastDays) {
        SyncResult result = new SyncResult();
        List<WeatherLocation> locations = enabledLocations(result, locationCodes);
        if (locations.isEmpty()) {
            return result;
        }

        long start = System.currentTimeMillis();
        for (WeatherLocation location : locations) {
            if (!isValid(location)) {
                log.error("地点配置不合法（缺少编码或经纬度），已跳过：id={} code={} name={}",
                        location.getId(), location.getCode(), location.getName());
                result.markFailed("配置不合法：" + location.getCode());
                continue;
            }
            long oneStart = System.currentTimeMillis();
            try {
                List<WeatherDaily> dailyList = converter.toDailyList(
                        location,
                        forecastDays == null
                                ? openMeteoClient.fetchDaily(location)
                                : openMeteoClient.fetchDaily(location, forecastDays));
                int rows = dataWriter.writeDaily(dailyList);
                result.markSuccess(0, rows);
                log.info("[{} {}] 预报抓取成功：{} 天，耗时 {}ms",
                        location.getCode(), location.getName(), dailyList.size(),
                        System.currentTimeMillis() - oneStart);
            } catch (Exception e) {
                log.error("[{} {}] 预报抓取或入库失败：{}",
                        location.getCode(), location.getName(), e.getMessage(), e);
                result.markFailed(location.getCode() + "：" + e.getMessage());
            }
        }

        log.info("预报同步结束：共 {} 个地点，成功 {}，失败 {}，写入 {} 行，总耗时 {}ms",
                result.getTotal(), result.getSuccess(), result.getFailed(),
                result.getDailyRows(), System.currentTimeMillis() - start);
        return result;
    }

    /**
     * 一轮完整同步（实况 + 预报），用于启动校验与集成测试。
     * 定时任务不走这里，各自调上面的方法。
     */
    public SyncResult syncAll() {
        SyncResult current = syncCurrent();
        SyncResult forecast = syncForecast();

        SyncResult merged = new SyncResult();
        merged.setTotal(current.getTotal());
        // 两类都要成功才算该地点整体成功
        merged.setSuccess(Math.min(current.getSuccess(), forecast.getSuccess()));
        merged.setFailed(Math.max(current.getFailed(), forecast.getFailed()));
        merged.setCurrentRows(current.getCurrentRows());
        merged.setDailyRows(forecast.getDailyRows());
        merged.getErrors().addAll(current.getErrors());
        merged.getErrors().addAll(forecast.getErrors());
        return merged;
    }

    private List<WeatherLocation> enabledLocations(SyncResult result, Collection<String> locationCodes) {
        List<WeatherLocation> locations = locationService.listEnabled();
        if (!CollectionUtils.isEmpty(locationCodes)) {
            Set<String> allowed = locationCodes.stream()
                    .filter(StringUtils::hasText)
                    .map(String::trim)
                    .collect(Collectors.toSet());
            if (!allowed.isEmpty()) {
                locations = locations.stream()
                        .filter(location -> allowed.contains(location.getCode()))
                        .collect(Collectors.toList());
            }
        }
        if (CollectionUtils.isEmpty(locations)) {
            log.warn("无启用地点，本轮跳过");
            return Collections.emptyList();
        }
        result.setTotal(locations.size());
        return locations;
    }

    private boolean isValid(WeatherLocation location) {
        return location != null
                && StringUtils.hasText(location.getCode())
                && location.getLatitude() != null
                && location.getLongitude() != null;
    }
}
