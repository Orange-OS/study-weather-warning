package com.example.weatherwarning.client;

import com.example.weatherwarning.config.WeatherProperties;
import com.example.weatherwarning.dto.OpenMeteoResponse;
import com.example.weatherwarning.entity.WeatherLocation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Open-Meteo 接口客户端。免费、无需 Key。
 *
 * @see <a href="https://open-meteo.com/en/docs">Open-Meteo API 文档</a>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OpenMeteoClient {

    /** 实况字段 */
    private static final String CURRENT_FIELDS =
            "temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,"
                    + "weather_code,pressure_msl,wind_speed_10m,wind_direction_10m";

    /** 逐日字段 */
    private static final String DAILY_FIELDS =
            "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,"
                    + "precipitation_probability_max,wind_speed_10m_max,wind_direction_10m_dominant,"
                    + "sunrise,sunset";

    @Qualifier("weatherRestTemplate")
    private final RestTemplate weatherRestTemplate;
    private final WeatherProperties properties;

    /**
     * 只抓实况（不带 daily 参数），响应体更小、时延更低。
     */
    public OpenMeteoResponse fetchCurrent(WeatherLocation location) {
        OpenMeteoResponse response = request(location, buildUrl(location, true, false));
        if (response.getCurrent() == null) {
            throw new WeatherFetchException("响应缺少 current 节点，地点：" + location.getCode());
        }
        return response;
    }

    /**
     * 只抓逐日预报（不带 current 参数）。
     */
    public OpenMeteoResponse fetchDaily(WeatherLocation location) {
        return fetchDaily(location, properties.getApi().getForecastDays());
    }

    /**
     * 只抓逐日预报，并临时覆盖预报天数（任务参数）。
     */
    public OpenMeteoResponse fetchDaily(WeatherLocation location, int forecastDays) {
        OpenMeteoResponse response = request(location, buildUrl(location, false, true, forecastDays));
        if (response.getDaily() == null || response.getDaily().getTime() == null) {
            throw new WeatherFetchException("响应缺少 daily 节点，地点：" + location.getCode());
        }
        return response;
    }

    /**
     * 发请求并按配置重试，返回非 null 响应。
     */
    private OpenMeteoResponse request(WeatherLocation location, String url) {
        int maxTry = Math.max(1, properties.getApi().getMaxRetry());
        RuntimeException lastError = null;

        for (int attempt = 1; attempt <= maxTry; attempt++) {
            try {
                OpenMeteoResponse response = weatherRestTemplate.getForObject(url, OpenMeteoResponse.class);
                if (response == null) {
                    throw new WeatherFetchException("响应为空");
                }
                if (attempt > 1) {
                    log.info("[{}] 第 {} 次尝试成功", location.getCode(), attempt);
                }
                return response;
            } catch (RuntimeException e) {
                lastError = e;
                log.warn("[{}] 第 {}/{} 次抓取失败: {}", location.getCode(), attempt, maxTry, e.getMessage());
                if (attempt < maxTry) {
                    sleepQuietly(1000L * attempt);
                }
            }
        }
        throw new WeatherFetchException(
                "地点 " + location.getCode() + " 抓取失败，已重试 " + maxTry + " 次", lastError);
    }

    private String buildUrl(WeatherLocation location, boolean withCurrent, boolean withDaily) {
        return buildUrl(location, withCurrent, withDaily, properties.getApi().getForecastDays());
    }

    private String buildUrl(WeatherLocation location, boolean withCurrent, boolean withDaily, int forecastDays) {
        String timezone = StringUtils.hasText(location.getTimezone())
                ? location.getTimezone() : "Asia/Shanghai";
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(properties.getApi().getBaseUrl())
                .path("/forecast")
                .queryParam("latitude", location.getLatitude())
                .queryParam("longitude", location.getLongitude())
                .queryParam("timezone", timezone);
        if (withCurrent) {
            builder.queryParam("current", CURRENT_FIELDS);
        }
        if (withDaily) {
            builder.queryParam("daily", DAILY_FIELDS)
                    .queryParam("forecast_days", Math.max(1, Math.min(16, forecastDays)));
        }
        return builder.build().toUriString();
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
