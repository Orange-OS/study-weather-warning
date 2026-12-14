package com.example.weatherwarning.service;

import com.example.weatherwarning.entity.WeatherCurrent;
import com.example.weatherwarning.entity.WeatherDaily;
import com.example.weatherwarning.mapper.WeatherCurrentMapper;
import com.example.weatherwarning.mapper.WeatherDailyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 单地点写库组件。每个地点、每类数据各自一个独立事务（REQUIRES_NEW），
 * 避免一个地点失败污染整轮事务，也避免实况与预报互相牵连。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeatherDataWriter {

    private final WeatherCurrentMapper currentMapper;
    private final WeatherDailyMapper dailyMapper;

    /**
     * 写实况快照，按唯一键 (location_code, data_time) 幂等。
     *
     * @return 写入（含更新）行数
     */
    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRES_NEW)
    public int writeCurrent(WeatherCurrent current) {
        int rows = currentMapper.upsert(current);
        log.debug("[{}] 实况写库完成：{} 行", current.getLocationCode(), rows);
        return rows;
    }

    /**
     * 写逐日预报，按唯一键 (location_code, forecast_date) 批量幂等。
     *
     * @return 写入（含更新）行数
     */
    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRES_NEW)
    public int writeDaily(List<WeatherDaily> dailyList) {
        if (dailyList == null || dailyList.isEmpty()) {
            return 0;
        }
        int rows = dailyMapper.upsertBatch(dailyList);
        log.debug("[{}] 预报写库完成：{} 行", dailyList.get(0).getLocationCode(), rows);
        return rows;
    }
}
