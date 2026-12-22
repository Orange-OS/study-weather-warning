package com.example.weatherwarning.runner;

import com.example.weatherwarning.model.GridSyncResult;
import com.example.weatherwarning.service.GridDownloadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动后立即跑一轮网格下载，便于本地验证。由 weather.grid.run-on-startup 控制。
 * <p>默认关闭：一轮可能几十 MB 到几百 MB，别让每次重启都去拉。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "weather.grid", name = "run-on-startup", havingValue = "true")
public class StartupGridRunner implements ApplicationRunner {

    private final GridDownloadService gridDownloadService;

    @Override
    public void run(ApplicationArguments args) {
        log.info("weather.grid.run-on-startup=true，启动后先跑一轮网格下载");
        try {
            List<GridSyncResult> results = gridDownloadService.syncAll();
            for (GridSyncResult result : results) {
                log.info("网格下载结果 [{}]：init={} ready={} skipped={} 文件={} MB 用时={}ms 说明={}",
                        result.getSourceCode(), result.getInitTime(), result.isReady(), result.isSkipped(),
                        result.getBytes() / (1024 * 1024), result.getCostMs(), result.getMessage());
            }
        } catch (Throwable t) {
            log.error("启动网格下载失败", t);
        }
    }
}
