package com.example.weatherwarning.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.weatherwarning.entity.WeatherGridForecast;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 格点预报表 Mapper。按唯一键 (variable, issue_time, valid_time) 幂等。
 */
public interface WeatherGridForecastMapper extends BaseMapper<WeatherGridForecast> {

    /**
     * 按唯一键 (variable, issue_time, valid_time) 幂等写入一场。
     */
    @Insert("<script>"
            + "INSERT INTO weather_grid_forecast "
            + "(variable, label, unit, issue_time, valid_time, lead_hours, "
            + " min_lon, min_lat, max_lon, max_lat, nx, ny, dx, dy, "
            + " grid_data, min_value, max_value, avg_value, valid_count) VALUES "
            + "(#{g.variable}, #{g.label}, #{g.unit}, #{g.issueTime}, #{g.validTime}, #{g.leadHours}, "
            + " #{g.minLon}, #{g.minLat}, #{g.maxLon}, #{g.maxLat}, #{g.nx}, #{g.ny}, #{g.dx}, #{g.dy}, "
            + " #{g.gridData}, #{g.minValue}, #{g.maxValue}, #{g.avgValue}, #{g.validCount}) "
            + "ON DUPLICATE KEY UPDATE "
            + " label = VALUES(label), unit = VALUES(unit), lead_hours = VALUES(lead_hours), "
            + " min_lon = VALUES(min_lon), min_lat = VALUES(min_lat), "
            + " max_lon = VALUES(max_lon), max_lat = VALUES(max_lat), "
            + " nx = VALUES(nx), ny = VALUES(ny), dx = VALUES(dx), dy = VALUES(dy), "
            + " grid_data = VALUES(grid_data), min_value = VALUES(min_value), "
            + " max_value = VALUES(max_value), avg_value = VALUES(avg_value), "
            + " valid_count = VALUES(valid_count)"
            + "</script>")
    int upsert(@Param("g") WeatherGridForecast grid);

    /**
     * 某要素「最新一个起报时次」里，最早的一个还没过期的有效时次。
     */
    @Select("SELECT * FROM weather_grid_forecast "
            + "WHERE variable = #{variable} AND valid_time > #{now} "
            + "  AND issue_time = (SELECT MAX(issue_time) FROM weather_grid_forecast "
            + "                    WHERE variable = #{variable} AND valid_time > #{now}) "
            + "ORDER BY valid_time ASC LIMIT 1")
    WeatherGridForecast selectEarliestValid(@Param("variable") String variable,
                                            @Param("now") LocalDateTime now);

    /**
     * 某要素「最新一个起报时次」下、指定有效时次的场（并列时取最新起报）。
     */
    @Select("SELECT * FROM weather_grid_forecast "
            + "WHERE variable = #{variable} AND valid_time = #{validTime} "
            + "ORDER BY issue_time DESC LIMIT 1")
    WeatherGridForecast selectByValidTime(@Param("variable") String variable,
                                          @Param("validTime") LocalDateTime validTime);

    /**
     * 某要素「最新一个起报时次」下所有未来有效时次（升序，给前端时间轴用）。
     */
    @Select("SELECT DISTINCT valid_time FROM weather_grid_forecast "
            + "WHERE variable = #{variable} AND valid_time > #{now} "
            + "  AND issue_time = (SELECT MAX(issue_time) FROM weather_grid_forecast "
            + "                    WHERE variable = #{variable}) "
            + "ORDER BY valid_time ASC LIMIT #{limit}")
    List<LocalDateTime> selectForecastTimes(@Param("variable") String variable,
                                            @Param("now") LocalDateTime now,
                                            @Param("limit") int limit);

    /**
     * 某要素最近一次起报时刻（前端显示「几点起报」）。
     */
    @Select("SELECT MAX(issue_time) FROM weather_grid_forecast WHERE variable = #{variable}")
    LocalDateTime selectLatestIssueTime(@Param("variable") String variable);

    /**
     * 清理早于指定时刻的起报场次。
     */
    @Delete("DELETE FROM weather_grid_forecast WHERE issue_time < #{before}")
    int deleteBefore(@Param("before") LocalDateTime before);
}
