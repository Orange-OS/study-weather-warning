package com.example.weatherwarning.model;

import lombok.Value;

/**
 * 一个可叠加到地图上的网格要素：GRIB 短名、展示名称与单位换算。
 */
@Value
public class GridParamSpec {

    /** GRIB 短名，同时是接口的 param 编码。 */
    String code;
    String label;
    String unit;
    /** 展示值 = 原始 GRIB 值 * scale + offset。 */
    double scale;
    double offset;
    int decimals;
}
