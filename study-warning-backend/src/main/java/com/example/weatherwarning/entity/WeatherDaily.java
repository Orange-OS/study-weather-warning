package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 逐日预报，对应表 weather_daily。
 */
@Data
@TableName("weather_daily")
public class WeatherDaily {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 地点编码 */
    private String locationCode;

    /** 地点名称 */
    private String locationName;

    /** 预报日期 */
    private LocalDate forecastDate;

    /** WMO 天气码 */
    private Integer weatherCode;

    /** 天气现象中文 */
    private String weatherText;

    /** 最高气温 ℃ */
    private BigDecimal tempMax;

    /** 最低气温 ℃ */
    private BigDecimal tempMin;

    /** 降水量合计 mm */
    private BigDecimal precipSum;

    /** 降水概率 % */
    private Integer precipProb;

    /** 最大风速 km/h */
    private BigDecimal windSpeedMax;

    /** 主导风向角度 */
    private Integer windDirDom;

    /** 日出 HH:mm */
    private String sunrise;

    /** 日落 HH:mm */
    private String sunset;

    /** 入库时间，由数据库默认值填充 */
    private LocalDateTime createTime;
}
