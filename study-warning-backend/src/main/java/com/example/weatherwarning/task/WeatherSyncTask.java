package com.example.weatherwarning.task;

import com.example.weatherwarning.model.SyncResult;
import com.example.weatherwarning.service.WeatherSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 天气同步定时任务（Spring 自带 @Scheduled）。
 * <p>实况与预报拆成两个独立任务：实况只取整点档（每天 24 轮，避开接口每天 1000 次的调用上限），
 * daily 每天只跑批 4 次，
 * 频率差一个数量级，共用一条 cron 会让预报被高频重复写入。</p>
 * <p>cron 与时区全部走配置，可通过 weather.task.enabled=false 关闭；也可以只关其中一个
 * （对应 cron 置空字符串以外的做法：改 cron 而不删任务）。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "weather.task", name = "enabled", havingValue = "true", matchIfMissing = true)
public class WeatherSyncTask {

    private final WeatherSyncService weatherSyncService;

    /**
     * 实况任务：默认每小时整点一次（weather.task.current-cron）。
     */
    @Scheduled(cron = "${weather.task.current-cron}", zone = "${weather.task.zone:Asia/Shanghai}")
    public void syncCurrent() {
        log.info("=== 实况同步任务开始 ===");
        try {
            SyncResult result = weatherSyncService.syncCurrent();
            log.info("=== 实况同步任务结束：成功 {} / 失败 {} ===", result.getSuccess(), result.getFailed());
        } catch (Throwable t) {
            // 定时任务内异常必须吞掉，否则调度线程会被取消，后续不再触发
            log.error("实况同步任务发生未预期异常，本轮终止", t);
        }
    }

    /**
     * 预报任务：默认每天 4 次（weather.task.forecast-cron）。
     */
    @Scheduled(cron = "${weather.task.forecast-cron}", zone = "${weather.task.zone:Asia/Shanghai}")
    public void syncForecast() {
        log.info("=== 预报同步任务开始 ===");
        try {
            SyncResult result = weatherSyncService.syncForecast();
            log.info("=== 预报同步任务结束：成功 {} / 失败 {} ===", result.getSuccess(), result.getFailed());
        } catch (Throwable t) {
            log.error("预报同步任务发生未预期异常，本轮终止", t);
        }
    }
}
