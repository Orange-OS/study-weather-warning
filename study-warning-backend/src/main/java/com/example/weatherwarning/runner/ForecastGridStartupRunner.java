package com.example.weatherwarning.runner;

import com.example.weatherwarning.config.WeatherProperties;
import com.example.weatherwarning.service.ForecastGridSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 启动后采一轮格点预报，便于验证。由 weather.grid.forecast.run-on-startup 控制（默认关）。
 * <p>同样丢后台线程 + 延迟启动：预报一轮的响应体比实况大，和点位启动同步挤在一起必然撞限流。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "weather.grid.forecast", name = "run-on-startup", havingValue = "true")
public class ForecastGridStartupRunner implements ApplicationRunner {

    private final ForecastGridSyncService forecastGridSyncService;
    private final WeatherProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        long delay = Math.max(0, properties.getGrid().getForecast().getStartupDelayMs());
        log.info("weather.grid.forecast.run-on-startup=true，{}s 后在后台采一轮格点预报", delay / 1000);
        Thread worker = new Thread(() -> {
            try {
                if (delay > 0) {
                    Thread.sleep(delay);
                }
                forecastGridSyncService.sync();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Throwable t) {
                log.error("启动格点预报采集失败（不影响服务启动）", t);
            }
        }, "forecast-grid-startup-sync");
        worker.setDaemon(true);
        worker.start();
    }
}
