package com.example.weatherwarning.task;

import com.example.weatherwarning.model.GridSyncResult;
import com.example.weatherwarning.service.ForecastGridSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 格点预报采集定时任务。
 * <p>与实况格点分开的第四条 cron：默认跟随模式跑批（北京时间 03/09/15/21 点的 20 分），
 * 比实况场的每小时一次稀得多——预报不需要每小时重抓，抓了也是同一轮跑批的结果。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "weather.grid.forecast", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class ForecastGridSyncTask {

    private final ForecastGridSyncService forecastGridSyncService;

    @Scheduled(cron = "${weather.grid.forecast.cron:0 20 3,9,15,21 * * ?}",
            zone = "${weather.task.zone:Asia/Shanghai}")
    public void syncForecastGrid() {
        log.info("=== 格点预报同步任务开始 ===");
        try {
            GridSyncResult result = forecastGridSyncService.sync();
            if (!result.isEnabled()) {
                log.info("=== 格点预报同步任务结束：已关闭（weather.grid.forecast.enabled=false）===");
                return;
            }
            if (result.isSkipped()) {
                log.info("=== 格点预报同步任务结束：上一轮还没跑完，本轮跳过 ===");
                return;
            }
            log.info("=== 格点预报同步任务结束：{} 要素 / {} 行，起报 {} ===",
                    result.getVariables(), result.getRows(), result.getDataTime());
        } catch (Throwable t) {
            // 定时任务内异常必须吞掉，否则调度线程会被取消
            log.error("格点预报同步任务发生未预期异常，本轮终止", t);
        }
    }
}
