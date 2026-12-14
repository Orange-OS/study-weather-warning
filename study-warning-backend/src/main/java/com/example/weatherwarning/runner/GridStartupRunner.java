package com.example.weatherwarning.runner;

import com.example.weatherwarning.service.GridSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 启动后立即采一次格点场，便于本地验证。由 weather.grid.run-on-startup 控制（默认关）。
 * <p>一轮格点约 12 批请求，开着会让启动慢十几秒，所以不和点位启动同步捆在一起。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "weather.grid", name = "run-on-startup", havingValue = "true")
public class GridStartupRunner implements ApplicationRunner {

    private final GridSyncService gridSyncService;

    @Override
    public void run(ApplicationArguments args) {
        log.info("weather.grid.run-on-startup=true，启动后先采一轮格点场");
        try {
            gridSyncService.sync();
        } catch (Throwable t) {
            log.error("启动格点场采集失败（不影响服务启动）", t);
        }
    }
}
