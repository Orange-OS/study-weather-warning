package com.example.weatherwarning.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.entity.WeatherLocation;
import com.example.weatherwarning.mapper.WeatherLocationMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;

/**
 * 采集地点服务：点位来源为数据库表 weather_location，
 * 每轮抓取前实时读取，新增/停用地点即时生效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeatherLocationService {

    /** 启用状态 */
    private static final int ENABLED = 1;

    private final WeatherLocationMapper locationMapper;

    /**
     * 查询所有启用的地点，按 sort_no、code 排序。
     */
    public List<WeatherLocation> listEnabled() {
        List<WeatherLocation> locations = locationMapper.selectList(
                Wrappers.<WeatherLocation>lambdaQuery()
                        .eq(WeatherLocation::getEnabled, ENABLED)
                        .orderByAsc(WeatherLocation::getSortNo)
                        .orderByAsc(WeatherLocation::getCode));
        if (CollectionUtils.isEmpty(locations)) {
            log.warn("weather_location 表中没有启用的地点，请先插入采集点位");
        } else {
            log.debug("从 weather_location 读取到 {} 个启用地点", locations.size());
        }
        return locations;
    }

    /**
     * 地点总数统计（含停用），便于日志观察。
     */
    public long countAll() {
        return locationMapper.selectCount(Wrappers.<WeatherLocation>lambdaQuery());
    }
}
