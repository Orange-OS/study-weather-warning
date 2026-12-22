package com.example.weatherwarning.enums;

import java.util.HashMap;
import java.util.Map;

/**
 * WMO Weather interpretation codes 与中文天气现象映射。
 *
 * @see <a href="https://open-meteo.com/en/docs">Open-Meteo 文档</a>
 */
public enum WeatherCodeEnum {

    CLEAR(0, "晴"),
    MAINLY_CLEAR(1, "晴间多云"),
    PARTLY_CLOUDY(2, "多云"),
    OVERCAST(3, "阴"),
    FOG(45, "雾"),
    DEPOSITING_RIME_FOG(48, "雾凇"),
    DRIZZLE_LIGHT(51, "毛毛雨(小)"),
    DRIZZLE_MODERATE(53, "毛毛雨(中)"),
    DRIZZLE_DENSE(55, "毛毛雨(大)"),
    FREEZING_DRIZZLE_LIGHT(56, "冻毛毛雨(小)"),
    FREEZING_DRIZZLE_DENSE(57, "冻毛毛雨(大)"),
    RAIN_SLIGHT(61, "小雨"),
    RAIN_MODERATE(63, "中雨"),
    RAIN_HEAVY(65, "大雨"),
    FREEZING_RAIN_LIGHT(66, "冻雨(小)"),
    FREEZING_RAIN_HEAVY(67, "冻雨(大)"),
    SNOW_FALL_SLIGHT(71, "小雪"),
    SNOW_FALL_MODERATE(73, "中雪"),
    SNOW_FALL_HEAVY(75, "大雪"),
    SNOW_GRAINS(77, "米雪"),
    RAIN_SHOWERS_SLIGHT(80, "小阵雨"),
    RAIN_SHOWERS_MODERATE(81, "中阵雨"),
    RAIN_SHOWERS_VIOLENT(82, "强阵雨"),
    SNOW_SHOWERS_SLIGHT(85, "小阵雪"),
    SNOW_SHOWERS_HEAVY(86, "大阵雪"),
    THUNDERSTORM(95, "雷阵雨"),
    THUNDERSTORM_SLIGHT_HAIL(96, "雷阵雨伴小冰雹"),
    THUNDERSTORM_HEAVY_HAIL(99, "雷阵雨伴大冰雹");

    /** 未知天气码的兜底描述 */
    public static final String UNKNOWN_TEXT = "未知";

    private static final Map<Integer, WeatherCodeEnum> CODE_MAP = new HashMap<>(32);

    static {
        for (WeatherCodeEnum item : values()) {
            CODE_MAP.put(item.code, item);
        }
    }

    private final Integer code;
    private final String text;

    WeatherCodeEnum(Integer code, String text) {
        this.code = code;
        this.text = text;
    }

    public Integer getCode() {
        return code;
    }

    public String getText() {
        return text;
    }

    /**
     * 按天气码取中文描述，未知码返回「未知」，不会返回 null。
     */
    public static String textOf(Integer code) {
        WeatherCodeEnum item = of(code);
        return item == null ? UNKNOWN_TEXT : item.text;
    }

    /**
     * 按天气码取枚举，未知码返回 null。
     */
    public static WeatherCodeEnum of(Integer code) {
        return code == null ? null : CODE_MAP.get(code);
    }
}
