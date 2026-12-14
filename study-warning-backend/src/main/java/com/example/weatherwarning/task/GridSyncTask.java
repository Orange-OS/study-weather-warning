package com.example.weatherwarning.task;

import com.example.weatherwarning.model.GridSyncResult;
import com.example.weatherwarning.service.GridSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 格点场采集定时任务。
 * <p>与点位采集分开的第三条 cron：格点一轮是 10 多批请求、几十万字符的场数据，
 * 不能挂在 15 分钟一档的点位任务上。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "weather.grid", name = "enabled", havingValue = "true", matchIfMissing = true)
public class GridSyncTask {

    private final GridSyncService gridSyncService;

    /**
     * 默认每小时第 5 分采一次（weather.grid.cron），错开点位任务。
     */
    @Scheduled(cron = "${weather.grid.cron:0 5 * * * ?}", zone = "${weather.task.zone:Asia/Shanghai}")
    public void syncGrid() {
        log.info("=== 格点场同步任务开始 ===");
        try {
            GridSyncResult result = gridSyncService.sync();
            if (!result.isEnabled()) {
                log.info("=== 格点场同步任务结束：已关闭（weather.grid.enabled=false）===");
                return;
            }
            if (result.isSkipped()) {
                log.info("=== 格点场同步任务结束：上一轮还没跑完，本轮跳过 ===");
                return;
            }
            log.info("=== 格点场同步任务结束：{} 要素 / {} 行，有效格点 {}/{} ===",
                    result.getVariables(), result.getRows(), result.getValidPoints(), result.getTotalPoints());
        } catch (Throwable t) {
            // 定时任务内异常必须吞掉，否则调度线程会被取消，后续不再触发
            log.error("格点场同步任务发生未预期异常，本轮终止", t);
        }
    }
}
