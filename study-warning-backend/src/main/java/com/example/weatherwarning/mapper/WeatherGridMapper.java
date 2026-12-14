package com.example.weatherwarning.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.weatherwarning.entity.WeatherGrid;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 格点场 Mapper。一个时次 × 一个要素 = 一行，按 (variable, data_time) 幂等。
 */
public interface WeatherGridMapper extends BaseMapper<WeatherGrid> {

    /**
     * 按唯一键 (variable, data_time) 幂等写入整场。
     */
    @Insert("<script>"
            + "INSERT INTO weather_grid "
            + "(variable, label, unit, data_time, min_lon, min_lat, max_lon, max_lat, "
            + " nx, ny, dx, dy, grid_data, min_value, max_value, avg_value, valid_count) VALUES "
            + "(#{g.variable}, #{g.label}, #{g.unit}, #{g.dataTime}, #{g.minLon}, #{g.minLat}, "
            + " #{g.maxLon}, #{g.maxLat}, #{g.nx}, #{g.ny}, #{g.dx}, #{g.dy}, #{g.gridData}, "
            + " #{g.minValue}, #{g.maxValue}, #{g.avgValue}, #{g.validCount}) "
            + "ON DUPLICATE KEY UPDATE "
            + " label = VALUES(label), unit = VALUES(unit), "
            + " min_lon = VALUES(min_lon), min_lat = VALUES(min_lat), "
            + " max_lon = VALUES(max_lon), max_lat = VALUES(max_lat), "
            + " nx = VALUES(nx), ny = VALUES(ny), dx = VALUES(dx), dy = VALUES(dy), "
            + " grid_data = VALUES(grid_data), min_value = VALUES(min_value), "
            + " max_value = VALUES(max_value), avg_value = VALUES(avg_value), "
            + " valid_count = VALUES(valid_count)"
            + "</script>")
    int upsert(@Param("g") WeatherGrid grid);

    /**
     * 某要素最新一场。
     */
    @Select("SELECT * FROM weather_grid WHERE variable = #{variable} "
            + "ORDER BY data_time DESC LIMIT 1")
    WeatherGrid selectLatest(@Param("variable") String variable);

    /**
     * 某要素最近的若干时次（倒序）。
     */
    @Select("SELECT DISTINCT data_time FROM weather_grid WHERE variable = #{variable} "
            + "ORDER BY data_time DESC LIMIT #{limit}")
    List<LocalDateTime> selectTimes(@Param("variable") String variable, @Param("limit") int limit);

    /**
     * 清理早于指定时间的场次。
     */
    @Delete("DELETE FROM weather_grid WHERE data_time < #{before}")
    int deleteBefore(@Param("before") LocalDateTime before);
}
