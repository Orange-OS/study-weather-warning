package com.example.weatherwarning.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.entity.WeatherCurrent;
import com.example.weatherwarning.entity.WeatherDaily;
import com.example.weatherwarning.entity.WeatherLocation;
import com.example.weatherwarning.mapper.WeatherCurrentMapper;
import com.example.weatherwarning.mapper.WeatherDailyMapper;
import com.example.weatherwarning.service.WeatherLocationService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 只读查询接口，用于验证入库结果。
 */
@RestController
@RequestMapping("/api/weather")
@RequiredArgsConstructor
public class WeatherController {

    private final WeatherCurrentMapper currentMapper;
    private final WeatherDailyMapper dailyMapper;
    private final WeatherLocationService locationService;

    /**
     * 当前启用的采集点位（来自 weather_location 表），例如 /api/weather/locations
     */
    @GetMapping("/locations")
    public List<WeatherLocation> locations() {
        return locationService.listEnabled();
    }

    /**
     * 最新实况，例如 /api/weather/current?locationCode=130125
     * <p>limit 控制返回条数（默认 50）：前端按档位切历史时需要一次拿到多档，
     * 22 个点位 × N 档，取 800 约覆盖 36 个档位（≈9 小时）。</p>
     */
    @GetMapping("/current")
    public List<WeatherCurrent> current(@RequestParam(required = false) String locationCode,
                                        @RequestParam(required = false)
                                        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                        LocalDateTime startTime,
                                        @RequestParam(required = false)
                                        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                        LocalDateTime endTime,
                                        @RequestParam(required = false, defaultValue = "50") Integer limit) {
        int size = Math.min(Math.max(limit, 1), 2000);
        LambdaQueryWrapper<WeatherCurrent> wrapper = Wrappers.<WeatherCurrent>lambdaQuery()
                .eq(StringUtils.hasText(locationCode), WeatherCurrent::getLocationCode, locationCode)
                .ge(startTime != null, WeatherCurrent::getDataTime, startTime)
                .le(endTime != null, WeatherCurrent::getDataTime, endTime)
                .orderByDesc(WeatherCurrent::getDataTime)
                .last("limit " + size);
        return currentMapper.selectList(wrapper);
    }

    /**
     * 未来逐日预报，例如 /api/weather/daily?locationCode=130125
     */
    @GetMapping("/daily")
    public List<WeatherDaily> daily(@RequestParam(required = false) String locationCode) {
        LambdaQueryWrapper<WeatherDaily> wrapper = Wrappers.<WeatherDaily>lambdaQuery()
                .eq(StringUtils.hasText(locationCode), WeatherDaily::getLocationCode, locationCode)
                .ge(WeatherDaily::getForecastDate, LocalDate.now())
                .orderByAsc(WeatherDaily::getLocationCode)
                .orderByAsc(WeatherDaily::getForecastDate);
        return dailyMapper.selectList(wrapper);
    }
}
