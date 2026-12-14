package com.example.weatherwarning.enums;

/**
 * 支持的格点要素：Open-Meteo 字段名 → 中文名 + 单位。
 * <p>配置里写错要素名时不会打挂整轮采集，只告警并跳过。</p>
 */
public enum GridVariableEnum {

    TEMPERATURE("temperature_2m", "气温", "℃"),
    APPARENT_TEMPERATURE("apparent_temperature", "体感温度", "℃"),
    HUMIDITY("relative_humidity_2m", "相对湿度", "%"),
    PRECIPITATION("precipitation", "降水量", "mm"),
    WIND_SPEED("wind_speed_10m", "风速", "km/h"),
    WIND_DIRECTION("wind_direction_10m", "风向", "°"),
    PRESSURE("pressure_msl", "海平面气压", "hPa");

    private final String code;
    private final String label;
    private final String unit;

    GridVariableEnum(String code, String label, String unit) {
        this.code = code;
        this.label = label;
        this.unit = unit;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public String getUnit() {
        return unit;
    }

    /**
     * 按 Open-Meteo 字段名查枚举，未知返回 null（调用方告警跳过）。
     */
    public static GridVariableEnum of(String code) {
        if (code == null) {
            return null;
        }
        String trimmed = code.trim();
        for (GridVariableEnum value : values()) {
            if (value.code.equals(trimmed)) {
                return value;
            }
        }
        return null;
    }
}
