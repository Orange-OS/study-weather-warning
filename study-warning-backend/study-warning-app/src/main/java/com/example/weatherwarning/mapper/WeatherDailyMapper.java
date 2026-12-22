package com.example.weatherwarning.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.weatherwarning.entity.WeatherDaily;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 逐日预报表 Mapper。
 */
public interface WeatherDailyMapper extends BaseMapper<WeatherDaily> {

    /**
     * 按唯一键 (location_code, forecast_date) 批量幂等写入。
     */
    @Insert("<script>"
            + "INSERT INTO weather_daily "
            + "(location_code, location_name, forecast_date, weather_code, weather_text, temp_max, temp_min, "
            + " precip_sum, precip_prob, wind_speed_max, wind_dir_dom, sunrise, sunset) VALUES "
            + "<foreach collection='list' item='d' separator=','>"
            + "(#{d.locationCode}, #{d.locationName}, #{d.forecastDate}, #{d.weatherCode}, #{d.weatherText}, "
            + " #{d.tempMax}, #{d.tempMin}, #{d.precipSum}, #{d.precipProb}, #{d.windSpeedMax}, "
            + " #{d.windDirDom}, #{d.sunrise}, #{d.sunset})"
            + "</foreach>"
            + " ON DUPLICATE KEY UPDATE "
            + " location_name = VALUES(location_name), weather_code = VALUES(weather_code), "
            + " weather_text = VALUES(weather_text), temp_max = VALUES(temp_max), temp_min = VALUES(temp_min), "
            + " precip_sum = VALUES(precip_sum), precip_prob = VALUES(precip_prob), "
            + " wind_speed_max = VALUES(wind_speed_max), wind_dir_dom = VALUES(wind_dir_dom), "
            + " sunrise = VALUES(sunrise), sunset = VALUES(sunset)"
            + "</script>")
    int upsertBatch(@Param("list") List<WeatherDaily> list);
}
