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
@ConditionalOnProperty(prefix = "weather.task", name = "run-on-startup", havingValue = "true")
public class StartupSyncRunner implements ApplicationRunner {

    private final WeatherSyncTask weatherSyncTask;

    @Override
    public void run(ApplicationArguments args) {
        log.info("weather.task.run-on-startup=true，启动后先同步一次（实况 + 预报）");
        weatherSyncTask.syncCurrent();
        weatherSyncTask.syncForecast();
    }
}
