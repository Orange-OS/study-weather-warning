package com.example.weatherwarning.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

/**
 * 使用 Spring 自带的 RestTemplate 作为 HTTP 客户端，不引入第三方 HTTP 库。
 */
@Configuration
@RequiredArgsConstructor
public class RestTemplateConfig {

    private final WeatherProperties properties;

    @Bean
    public RestTemplate weatherRestTemplate(RestTemplateBuilder builder) {
        return builder
                .setConnectTimeout(Duration.ofMillis(properties.getApi().getConnectTimeout()))
                .setReadTimeout(Duration.ofMillis(properties.getApi().getReadTimeout()))
                .build();
    }

    /**
     * 格点场专用：一次多点、响应体大，读超时按 weather.grid.read-timeout 单独放宽。
     */
    @Bean
    public RestTemplate gridRestTemplate(RestTemplateBuilder builder) {
        return builder
                .setConnectTimeout(Duration.ofMillis(properties.getGrid().getConnectTimeout()))
                .setReadTimeout(Duration.ofMillis(properties.getGrid().getReadTimeout()))
                .build();
    }

    /**
     * 格点预报专用：一次请求要拿 48 个时次 × 多个要素，响应体比 current 大一个量级。
     */
    @Bean
    public RestTemplate forecastGridRestTemplate(RestTemplateBuilder builder) {
        WeatherProperties.Grid.Forecast forecast = properties.getGrid().getForecast();
        return builder
                .setConnectTimeout(Duration.ofMillis(forecast.getConnectTimeout()))
                .setReadTimeout(Duration.ofMillis(forecast.getReadTimeout()))
                .build();
    }
}
