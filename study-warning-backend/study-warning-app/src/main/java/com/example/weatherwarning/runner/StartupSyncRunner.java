package com.example.weatherwarning.runner;

import com.example.weatherwarning.task.WeatherSyncTask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 启动后立即执行一次同步，便于本地验证。由 weather.task.run-on-startup 控制。
 * 实况与预报各跑一次，与定时任务口径保持一致。
 */
@Slf4j
@Component
@RequiredArgsConstructor
// 同时要求 weather.task.enabled=true：任务 Bean 在 enabled=false 时不存在，
// 只判 run-on-startup 会让「关任务但留启动自检」直接启动失败
@ConditionalOnProperty(prefix = "weather.task", name = {"enabled", "run-on-startup"}, havingValue = "true")
public class StartupSyncRunner implements ApplicationRunner {

    private final WeatherSyncTask weatherSyncTask;

    @Override
    public void run(ApplicationArguments args) {
        log.info("weather.task.run-on-startup=true，启动后先同步一次（实况 + 预报）");
        try {
            weatherSyncTask.syncCurrent();
        } catch (Throwable t) {
            log.error("启动实况同步失败", t);
        }
        try {
            weatherSyncTask.syncForecast();
        } catch (Throwable t) {
            log.error("启动预报同步失败", t);
        }
    }
}
