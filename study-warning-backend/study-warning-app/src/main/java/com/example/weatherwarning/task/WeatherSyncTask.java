package com.example.weatherwarning.task;

import com.example.weatherwarning.model.SyncResult;
import com.example.weatherwarning.service.WeatherSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;

/**
 * 天气同步任务执行器。
 * <p>调度由 {@code ScheduleTaskManager} 统一接管，cron、启停和参数保存在
 * sys_schedule_task，修改后立即生效，不再使用启动期固定的 @Scheduled。</p>
 * <p>实况与预报拆成两个独立任务：实况只取整点档（每天 24 轮，避开接口每天 1000 次的调用上限），
 * daily 每天只跑批 4 次，
 * 频率差一个数量级，共用一条 cron 会让预报被高频重复写入。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeatherSyncTask {

    private final WeatherSyncService weatherSyncService;

    public SyncResult syncCurrent() {
        return syncCurrent(Collections.emptyList());
    }

    public SyncResult syncCurrent(Collection<String> locationCodes) {
        log.info("=== 实况同步任务开始 ===");
        SyncResult result = weatherSyncService.syncCurrent(locationCodes);
        log.info("=== 实况同步任务结束：成功 {} / 失败 {} ===", result.getSuccess(), result.getFailed());
        return result;
    }

    public SyncResult syncForecast() {
        return syncForecast(Collections.emptyList(), null);
    }

    public SyncResult syncForecast(Collection<String> locationCodes, Integer forecastDays) {
        log.info("=== 预报同步任务开始 ===");
        SyncResult result = weatherSyncService.syncForecast(locationCodes, forecastDays);
        log.info("=== 预报同步任务结束：成功 {} / 失败 {} ===", result.getSuccess(), result.getFailed());
        return result;
    }
}
