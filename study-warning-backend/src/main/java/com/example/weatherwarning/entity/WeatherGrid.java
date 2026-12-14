package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 格点场（网格数据），对应表 weather_grid。
 * <p>一个时次 × 一个要素 = 一行；{@code gridData} 是行优先的 JSON 数组，
 * 下标 {@code row * nx + col}，row 0 为最南（minLat），col 0 为最西（minLon）。</p>
 */
@Data
@TableName("weather_grid")
public class WeatherGrid {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 要素（Open-Meteo 字段名，如 temperature_2m） */
    private String variable;

    /** 要素中文名 */
    private String label;

    /** 单位 */
    private String unit;

    /** 场次时间 */
    private LocalDateTime dataTime;

    /** 西边界经度 */
    private Double minLon;

    /** 南边界纬度 */
    private Double minLat;

    /** 东边界经度 */
    private Double maxLon;

    /** 北边界纬度 */
    private Double maxLat;

    /** 经向格点数 */
    private Integer nx;

    /** 纬向格点数 */
    private Integer ny;

    /** 实际经向格距（度） */
    private Double dx;

    /** 实际纬向格距（度） */
    private Double dy;

    /** 要素值 JSON 数组，行优先，缺测为 null */
    private String gridData;

    /** 场次最小值 */
    private Double minValue;

    /** 场次最大值 */
    private Double maxValue;

    /** 场次平均值 */
    private Double avgValue;

    /** 有效格点数 */
    private Integer validCount;

    /** 入库时间，由数据库默认值填充 */
    private LocalDateTime createTime;
}
