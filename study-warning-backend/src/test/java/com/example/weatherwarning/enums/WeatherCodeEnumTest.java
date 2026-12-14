package com.example.weatherwarning.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * WMO 天气码中文映射单元测试。
 */
class WeatherCodeEnumTest {

    @Test
    @DisplayName("常见天气码映射为正确中文")
    void shouldMapKnownCodes() {
        assertEquals("晴", WeatherCodeEnum.textOf(0));
        assertEquals("晴间多云", WeatherCodeEnum.textOf(1));
        assertEquals("阴", WeatherCodeEnum.textOf(3));
        assertEquals("小雨", WeatherCodeEnum.textOf(61));
        assertEquals("雷阵雨", WeatherCodeEnum.textOf(95));
        assertEquals("雷阵雨伴大冰雹", WeatherCodeEnum.textOf(99));
    }

    @Test
    @DisplayName("未知码与 null 兜底为「未知」，不抛异常")
    void shouldFallbackForUnknownCodes() {
        assertEquals(WeatherCodeEnum.UNKNOWN_TEXT, WeatherCodeEnum.textOf(null));
        assertEquals(WeatherCodeEnum.UNKNOWN_TEXT, WeatherCodeEnum.textOf(123));
        assertNull(WeatherCodeEnum.of(null));
        assertNull(WeatherCodeEnum.of(123));
    }

    @Test
    @DisplayName("枚举自身 code/text 不为空")
    void enumFieldsShouldBeFilled() {
        for (WeatherCodeEnum item : WeatherCodeEnum.values()) {
            assertNotNull(item.getCode());
            assertNotNull(item.getText());
            assertEquals(item, WeatherCodeEnum.of(item.getCode()));
        }
    }
}
