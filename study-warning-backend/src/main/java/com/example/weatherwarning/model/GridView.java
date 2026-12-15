package com.example.weatherwarning.model;

import lombok.Data;

import java.util.List;

/**
 * 返回给前端的单场格点数据。
 * <p>{@code values} 是行优先的一维数组，长度 = nx * ny，缺测为 null；
 * 前端按 bbox 与 nx/ny 自己还原成二维场即可。</p>
 */
@Data
public class GridView {

    /** 要素（Open-Meteo 字段名） */
    private String variable;

    /** 要素中文名 */
    private String label;

    /** 单位 */
    private String unit;

    /** 场次时间，如 2026-12-14T21:00 */
    private String dataTime;

    /** 起报时刻，仅格点预报有值，如 2026-12-14T23:20 */
    private String issueTime;

    /** 预报有效时刻，仅格点预报有值，如 2026-12-15T06:00 */
    private String validTime;

    /** 预报时效（小时），仅格点预报有值 */
    private Integer leadHours;

    private double minLon;
    private double minLat;
    private double maxLon;
    private double maxLat;

    /** 经向 / 纬向格点数 */
    private int nx;
    private int ny;

    /** 实际格距（度） */
    private double dx;
    private double dy;

    /** 场次统计 */
    private Double minValue;
    private Double maxValue;
    private Double avgValue;
    private Integer validCount;

    /** 要素值，行优先，row 0 最南、col 0 最西 */
    private List<Double> values;
}
