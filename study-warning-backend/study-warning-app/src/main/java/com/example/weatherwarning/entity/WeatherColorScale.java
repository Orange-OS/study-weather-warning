package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 地图着色色卡配置，对应表 weather_color_scale。
 * <p>一个要素一行：element 为要素标识（temperature / humidity / windSpeed ...），
 * config_json 存 version 2 色卡 JSON，stops 的 value 直接使用实际要素值。</p>
 */
@Data
@TableName("weather_color_scale")
public class WeatherColorScale {

    /** 要素标识，主键 */
    @TableId(value = "element", type = IdType.INPUT)
    private String element;

    /** 色卡配置 JSON */
    private String configJson;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
