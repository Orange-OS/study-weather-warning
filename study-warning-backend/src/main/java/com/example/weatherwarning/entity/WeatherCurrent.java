package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 天气实况快照，对应表 weather_current。
 */
@Data
@TableName("weather_current")
public class WeatherCurrent {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 地点编码（配置项，唯一标识） */
    private String locationCode;

    /** 地点名称 */
    private String locationName;

    /** 纬度 */
    private BigDecimal latitude;

    /** 经度 */
    private BigDecimal longitude;

    /** 观测时间（接口 current.time，已是当地时间） */
    private LocalDateTime dataTime;

    /** 气温 ℃ */
    private BigDecimal temperature;

    /** 体感温度 ℃ */
    private BigDecimal apparentTemp;

    /** 相对湿度 % */
    private Integer humidity;

    /** 降水量 mm */
    private BigDecimal precipitation;

    /** WMO 天气码 */
    private Integer weatherCode;

    /** 天气现象中文 */
    private String weatherText;

    /** 风速 km/h */
    private BigDecimal windSpeed;

    /** 风向角度 */
    private Integer windDir;

    /** 海平面气压 hPa */
    private BigDecimal pressure;

    /** 入库时间，由数据库默认值填充 */
    private LocalDateTime createTime;
}
