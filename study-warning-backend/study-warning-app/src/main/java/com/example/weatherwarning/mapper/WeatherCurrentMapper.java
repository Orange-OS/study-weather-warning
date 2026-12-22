package com.example.weatherwarning.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.weatherwarning.entity.WeatherCurrent;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/**
 * 实况表 Mapper。
 */
public interface WeatherCurrentMapper extends BaseMapper<WeatherCurrent> {

    /**
     * 按唯一键 (location_code, data_time) 幂等写入：存在则更新，不存在则插入。
     */
    @Insert("<script>"
            + "INSERT INTO weather_current "
            + "(location_code, location_name, latitude, longitude, data_time, temperature, apparent_temp, "
            + " humidity, precipitation, weather_code, weather_text, wind_speed, wind_dir, pressure) VALUES "
            + "(#{c.locationCode}, #{c.locationName}, #{c.latitude}, #{c.longitude}, #{c.dataTime}, "
            + " #{c.temperature}, #{c.apparentTemp}, #{c.humidity}, #{c.precipitation}, #{c.weatherCode}, "
            + " #{c.weatherText}, #{c.windSpeed}, #{c.windDir}, #{c.pressure}) "
            + "ON DUPLICATE KEY UPDATE "
            + " location_name = VALUES(location_name), latitude = VALUES(latitude), longitude = VALUES(longitude), "
            + " temperature = VALUES(temperature), apparent_temp = VALUES(apparent_temp), humidity = VALUES(humidity), "
            + " precipitation = VALUES(precipitation), weather_code = VALUES(weather_code), "
            + " weather_text = VALUES(weather_text), wind_speed = VALUES(wind_speed), wind_dir = VALUES(wind_dir), "
            + " pressure = VALUES(pressure)"
            + "</script>")
    int upsert(@Param("c") WeatherCurrent current);
}
