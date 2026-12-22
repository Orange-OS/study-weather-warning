package com.example.weatherwarning.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;

/**
 * Python 网格解码服务返回的原生 GRIB 子网格。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class GribFieldResponse {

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
