package com.example.weatherwarning.model;

import lombok.Getter;

import java.util.Collections;
import java.util.Map;

/**
 * 一个格点的抓取结果。
 * <p>缺测点不会进这个类（List 里对应位置就是 null），有值但某要素缺的，
 * {@code values} 里就没有那个 key。</p>
 */
@Getter
public class GridSample {

    /** 请求用的纬度（不是响应里回显的网格点） */
    private final double latitude;

    /** 请求用的经度 */
    private final double longitude;

    /** 场次时间（接口 current.time，形如 2026-12-14T21:00） */
    private final String time;

    /** 要素字段名 → 值 */
    private final Map<String, Double> values;

    public GridSample(double latitude, double longitude, String time, Map<String, Double> values) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.time = time;
        this.values = values == null ? Collections.<String, Double>emptyMap() : values;
    }

    public Double value(String code) {
        return values.get(code);
    }
}
