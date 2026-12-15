package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 格点预报（网格预报数据），对应表 weather_grid_forecast。
 *
 * <p>与 {@link WeatherGrid}（实况场）是两张独立的表：</p>
 * <ul>
 *     <li>{@code weather_grid}：一个场次时刻一个值，表达「此刻整片区域长什么样」；</li>
 *     <li>{@code weather_grid_forecast}：起报时次 + 有效时次，表达「哪一轮预报说的未来某一刻」。</li>
 * </ul>
 *
 * <p>一行 = 一个要素 × 一个起报时次 × 一个有效时次；{@code gridData} 仍是行优先一维 JSON 数组，
 * 下标 {@code row * nx + col}，row 0 最南、col 0 最西。</p>
 */
@Data
@TableName("weather_grid_forecast")
public class WeatherGridForecast {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 要素（Open-Meteo 字段名，如 temperature_2m） */
    private String variable;

    /** 要素中文名 */
    private String label;

    /** 单位 */
    private String unit;

    /**
     * 起报时刻。Open-Meteo 免费接口不返回真实模式跑批时间，
     * 这里用「抓取时刻截断到分钟」作为发布时次，同一轮抓取的所有时次共用它。
     */
    private LocalDateTime issueTime;

    /** 预报有效时刻（hourly.time 里的那一档） */
    private LocalDateTime validTime;

    /** 预报时效 = validTime - issueTime，单位小时（可能为负，负值不入库） */
    private Integer leadHours;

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
