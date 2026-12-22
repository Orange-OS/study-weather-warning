package com.example.weatherwarning.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 地图网格叠加接口的返回体，单位已经换算成展示单位。
 */
@Data
public class GridFieldView {

    private Long fileId;
    private String sourceCode;
    private String sourceName;
    private String param;
    private String label;
    private String unit;
    private LocalDateTime initTime;
    private Integer step;
    private LocalDateTime validTime;

    private int nx;
    private int ny;
    private double west;
    private double south;
    private double east;
    private double north;
    private double dlon;
    private double dlat;
    /** 行优先，第 0 行最南、第 0 列最西；缺测为 null。 */
    private List<Double> values;
    private Double min;
    private Double max;
    private Integer validCount;
}
