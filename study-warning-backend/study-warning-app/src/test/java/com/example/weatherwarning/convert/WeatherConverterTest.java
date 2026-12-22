package com.example.weatherwarning.convert;

import com.example.weatherwarning.dto.OpenMeteoResponse;
import com.example.weatherwarning.entity.WeatherCurrent;
import com.example.weatherwarning.entity.WeatherDaily;
import com.example.weatherwarning.entity.WeatherLocation;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 响应 → 实体转换单元测试，使用真实接口响应 fixture（/open-meteo-sample.json）。
 */
class WeatherConverterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static OpenMeteoResponse sample;

    private final WeatherConverter converter = new WeatherConverter();

    @BeforeAll
    static void loadFixture() throws IOException {
        try (InputStream in = WeatherConverterTest.class.getResourceAsStream("/open-meteo-sample.json")) {
            if (in == null) {
                throw new IllegalStateException("测试 fixture 缺失：/open-meteo-sample.json");
            }
            sample = MAPPER.readValue(in, OpenMeteoResponse.class);
        }
    }

    @Test
    @DisplayName("实况转换：字段与时间解析正确")
    void shouldConvertCurrent() {
        WeatherCurrent current = converter.toCurrent(location("130102", "长安区"), sample);

        assertEquals("130102", current.getLocationCode());
        assertEquals("石家庄市长安区", current.getLocationName());
        assertEquals(0, new BigDecimal("38.047501").compareTo(current.getLatitude()));
        assertEquals(0, new BigDecimal("114.548151").compareTo(current.getLongitude()));
        assertEquals(LocalDateTime.of(2026, 12, 13, 13, 30), current.getDataTime());
        assertEquals(0, new BigDecimal("-0.3").compareTo(current.getTemperature()));
        assertEquals(0, new BigDecimal("-4.6").compareTo(current.getApparentTemp()));
        assertEquals(Integer.valueOf(49), current.getHumidity());
        assertEquals(Integer.valueOf(1), current.getWeatherCode());
        assertEquals("晴间多云", current.getWeatherText());
        assertEquals(Integer.valueOf(51), current.getWindDir());
    }

    @Test
    @DisplayName("逐日转换：3 天预报，日出日落截取 HH:mm")
    void shouldConvertDaily() {
        List<WeatherDaily> list = converter.toDailyList(location("130102", "长安区"), sample);

        assertEquals(3, list.size());
        WeatherDaily first = list.get(0);
        assertEquals(LocalDate.of(2026, 12, 13), first.getForecastDate());
        assertEquals(Integer.valueOf(3), first.getWeatherCode());
        assertEquals("阴", first.getWeatherText());
        assertEquals(0, new BigDecimal("0.1").compareTo(first.getTempMax()));
        assertEquals(0, new BigDecimal("-6.7").compareTo(first.getTempMin()));
        assertEquals(Integer.valueOf(0), first.getPrecipProb());
        assertEquals("07:27", first.getSunrise());
        assertEquals("16:49", first.getSunset());
    }

    @Test
    @DisplayName("daily 各数组长度不一致时按最短长度截断，不抛越界")
    void shouldTruncateWhenArrayLengthMismatch() {
        OpenMeteoResponse broken = new OpenMeteoResponse();
        OpenMeteoResponse.Daily daily = new OpenMeteoResponse.Daily();
        daily.setTime(Arrays.asList("2026-12-13", "2026-12-14", "2026-12-15"));
        daily.setWeatherCode(Arrays.asList(0, 1));
        daily.setTemperature2mMax(Arrays.asList(1.0, 2.0, 3.0));
        daily.setTemperature2mMin(Arrays.asList(-1.0, -2.0, -3.0));
        daily.setPrecipitationSum(null);
        daily.setPrecipitationProbabilityMax(Arrays.asList(0, 0, 0));
        daily.setWindSpeed10mMax(Arrays.asList(5.0, 5.0, 5.0));
        daily.setWindDirection10mDominant(Arrays.asList(90, 90, 90));
        daily.setSunrise(Arrays.asList("2026-12-13T07:27", "2026-12-14T07:27", "2026-12-15T07:28"));
        daily.setSunset(Arrays.asList("2026-12-13T16:49", "2026-12-14T16:50", "2026-12-15T16:50"));
        broken.setDaily(daily);

        List<WeatherDaily> list = converter.toDailyList(location("130102", "长安区"), broken);

        // precipitation_sum 为 null → 可用长度为 0 → 返回空列表，且不抛异常
        assertTrue(list.isEmpty());
    }

    @Test
    @DisplayName("daily 缺失时返回空列表")
    void shouldReturnEmptyWhenDailyMissing() {
        OpenMeteoResponse response = new OpenMeteoResponse();
        assertTrue(converter.toDailyList(location("130102", "长安区"), response).isEmpty());
    }

    @Test
    @DisplayName("current 时间缺失时抛明确异常")
    void shouldFailFastWhenTimeMissing() {
        OpenMeteoResponse response = new OpenMeteoResponse();
        response.setCurrent(new OpenMeteoResponse.Current());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> converter.toCurrent(location("130102", "长安区"), response));
        assertTrue(ex.getMessage().contains("current.time"));
    }

    @Test
    @DisplayName("展示名：市+区县，避免同名区县混淆")
    void shouldBuildDisplayName() {
        assertEquals("石家庄市长安区", location("130102", "长安区").displayName());
        // 名称已包含市名时不重复拼接
        assertEquals("石家庄市", location("130100", "石家庄市").displayName());
        // 没有 city 时退化为 name
        WeatherLocation noCity = location("999999", "测试点");
        noCity.setCity(null);
        assertEquals("测试点", noCity.displayName());
    }

    private WeatherLocation location(String code, String name) {
        WeatherLocation location = new WeatherLocation();
        location.setCode(code);
        location.setName(name);
        location.setProvince("河北省");
        location.setCity("石家庄市");
        location.setLatitude(new BigDecimal("38.047501"));
        location.setLongitude(new BigDecimal("114.548151"));
        location.setTimezone("Asia/Shanghai");
        location.setEnabled(1);
        return location;
    }
}
