package com.example.weatherwarning.runner;

import com.example.weatherwarning.config.WeatherProperties;
import com.example.weatherwarning.service.GridSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 启动后采一轮格点场，便于本地验证。由 weather.grid.run-on-startup 控制（默认关）。
 *
 * <p>两个约束：</p>
 * <ul>
 *     <li>一轮格点约 12 批请求，放在启动线程里会把启动拖慢几十秒，所以丢到后台线程；</li>
 *     <li>点位同步也在启动时跑（21 个点位 × 实况 + 预报），两边一起打会撞 Open-Meteo 的
 *     每分钟限流（实测 429），所以默认先等 {@code startup-delay-ms} 再开始。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "weather.grid", name = "run-on-startup", havingValue = "true")
public class GridStartupRunner implements ApplicationRunner {

    private final GridSyncService gridSyncService;
    private final WeatherProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        long delay = Math.max(0, properties.getGrid().getStartupDelayMs());
        log.info("weather.grid.run-on-startup=true，{}s 后在后台采一轮格点场（错开点位启动同步）", delay / 1000);
        Thread worker = new Thread(() -> {
            try {
                if (delay > 0) {
                    Thread.sleep(delay);
                }
                gridSyncService.sync();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Throwable t) {
                log.error("启动格点场采集失败（不影响服务启动）", t);
            }
        }, "grid-startup-sync");
        worker.setDaemon(true);
        worker.start();
    }
}
