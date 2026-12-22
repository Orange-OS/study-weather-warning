package com.example.weatherwarning.convert;

import com.example.weatherwarning.dto.OpenMeteoResponse;
import com.example.weatherwarning.entity.WeatherCurrent;
import com.example.weatherwarning.entity.WeatherDaily;
import com.example.weatherwarning.entity.WeatherLocation;
import com.example.weatherwarning.enums.WeatherCodeEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 接口响应 → 实体转换。纯函数逻辑，便于单元测试。
 */
@Slf4j
@Component
public class WeatherConverter {

    /**
     * 转换实况数据。
     */
    public WeatherCurrent toCurrent(WeatherLocation location, OpenMeteoResponse response) {
        OpenMeteoResponse.Current current = response.getCurrent();
        if (current == null) {
            throw new IllegalArgumentException("响应缺少 current 节点，地点：" + location.getCode());
        }

        WeatherCurrent entity = new WeatherCurrent();
        entity.setLocationCode(location.getCode());
        entity.setLocationName(location.displayName());
        entity.setLatitude(location.getLatitude());
        entity.setLongitude(location.getLongitude());
        entity.setDataTime(parseDateTime(current.getTime(), location.getCode()));
        entity.setTemperature(toBigDecimal(current.getTemperature2m()));
        entity.setApparentTemp(toBigDecimal(current.getApparentTemperature()));
        entity.setHumidity(current.getRelativeHumidity2m());
        entity.setPrecipitation(toBigDecimal(current.getPrecipitation()));
        entity.setWeatherCode(current.getWeatherCode());
        entity.setWeatherText(WeatherCodeEnum.textOf(current.getWeatherCode()));
        entity.setWindSpeed(toBigDecimal(current.getWindSpeed10m()));
        entity.setWindDir(current.getWindDirection10m());
        entity.setPressure(toBigDecimal(current.getPressureMsl()));
        return entity;
    }

    /**
     * 转换逐日预报。daily 各数组长度可能不一致，按最短长度截断，缺失位置跳过并告警。
     */
    public List<WeatherDaily> toDailyList(WeatherLocation location, OpenMeteoResponse response) {
        OpenMeteoResponse.Daily daily = response.getDaily();
        if (daily == null || daily.getTime() == null || daily.getTime().isEmpty()) {
            log.warn("[{}] 响应缺少 daily 数据，跳过逐日预报入库", location.getCode());
            return Collections.emptyList();
        }

        int size = daily.getTime().size();
        int effectiveSize = Math.min(size, minSizes(daily));
        if (effectiveSize < size) {
            log.warn("[{}] daily 各字段数组长度不一致（time={}，可用={}），按可用长度截断",
                    location.getCode(), size, effectiveSize);
        }

        List<WeatherDaily> list = new ArrayList<>(effectiveSize);
        for (int i = 0; i < effectiveSize; i++) {
            WeatherDaily entity = new WeatherDaily();
            entity.setLocationCode(location.getCode());
            entity.setLocationName(location.displayName());
            entity.setForecastDate(LocalDate.parse(daily.getTime().get(i)));
            Integer code = at(daily.getWeatherCode(), i);
            entity.setWeatherCode(code);
            entity.setWeatherText(WeatherCodeEnum.textOf(code));
            entity.setTempMax(toBigDecimal(at(daily.getTemperature2mMax(), i)));
            entity.setTempMin(toBigDecimal(at(daily.getTemperature2mMin(), i)));
            entity.setPrecipSum(toBigDecimal(at(daily.getPrecipitationSum(), i)));
            entity.setPrecipProb(at(daily.getPrecipitationProbabilityMax(), i));
            entity.setWindSpeedMax(toBigDecimal(at(daily.getWindSpeed10mMax(), i)));
            entity.setWindDirDom(at(daily.getWindDirection10mDominant(), i));
            entity.setSunrise(toTimeText(at(daily.getSunrise(), i)));
            entity.setSunset(toTimeText(at(daily.getSunset(), i)));
            list.add(entity);
        }
        return list;
    }

    private int minSizes(OpenMeteoResponse.Daily daily) {
        int min = daily.getTime().size();
        min = Math.min(min, sizeOf(daily.getWeatherCode()));
        min = Math.min(min, sizeOf(daily.getTemperature2mMax()));
        min = Math.min(min, sizeOf(daily.getTemperature2mMin()));
        min = Math.min(min, sizeOf(daily.getPrecipitationSum()));
        min = Math.min(min, sizeOf(daily.getPrecipitationProbabilityMax()));
        min = Math.min(min, sizeOf(daily.getWindSpeed10mMax()));
        min = Math.min(min, sizeOf(daily.getWindDirection10mDominant()));
        min = Math.min(min, sizeOf(daily.getSunrise()));
        min = Math.min(min, sizeOf(daily.getSunset()));
        return min;
    }

    private int sizeOf(List<?> list) {
        return list == null ? 0 : list.size();
    }

    private <T> T at(List<T> list, int index) {
        return (list == null || index >= list.size()) ? null : list.get(index);
    }

    private LocalDateTime parseDateTime(String text, String locationCode) {
        if (text == null || text.isEmpty()) {
            throw new IllegalArgumentException("current.time 为空，地点：" + locationCode);
        }
        // 接口已按请求时区返回本地时间，如 2026-12-13T13:00，不再做时区换算
        return LocalDateTime.parse(text);
    }

    private BigDecimal toBigDecimal(Double value) {
        return value == null ? null : BigDecimal.valueOf(value);
    }

    /**
     * 2026-12-13T07:28 → 07:28
     */
    private String toTimeText(String isoDateTime) {
        if (isoDateTime == null || isoDateTime.isEmpty()) {
            return null;
        }
        int idx = isoDateTime.indexOf('T');
        String timePart = idx >= 0 ? isoDateTime.substring(idx + 1) : isoDateTime;
        return timePart.length() >= 5 ? timePart.substring(0, 5) : timePart;
    }
}
