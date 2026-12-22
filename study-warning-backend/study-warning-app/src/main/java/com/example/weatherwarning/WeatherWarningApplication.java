package com.example.weatherwarning;

import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.config.WeatherProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 启动类：开启 Spring 自带定时任务支持（@EnableScheduling）。
 */
@EnableScheduling
@MapperScan("com.example.weatherwarning.mapper")
@EnableConfigurationProperties({WeatherProperties.class, GridProperties.class})
@SpringBootApplication
public class WeatherWarningApplication {

    public static void main(String[] args) {
        SpringApplication.run(WeatherWarningApplication.class, args);
    }
}
