package com.example.weatherwarning.model;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 可采集的格点要素（给前端拉下拉/图例用）。
 */
@Data
@AllArgsConstructor
public class GridField {

    /** Open-Meteo 字段名，如 temperature_2m */
    private String code;

    /** 中文名，如 气温 */
    private String label;

    /** 单位，如 ℃ */
    private String unit;
}
