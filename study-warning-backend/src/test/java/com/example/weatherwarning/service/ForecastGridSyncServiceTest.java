package com.example.weatherwarning.service;

import com.example.weatherwarning.client.OpenMeteoGridClient;
import com.example.weatherwarning.config.WeatherProperties;
import com.example.weatherwarning.entity.WeatherGridForecast;
import com.example.weatherwarning.mapper.WeatherGridForecastMapper;
import com.example.weatherwarning.model.GridSample;
import com.example.weatherwarning.model.GridSpec;
import com.example.weatherwarning.model.GridSyncResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 格点预报同步的单元测试：mock 掉上游与数据库，验证「时次筛选 → 展开成场 → 起报/时效 → 写库」。
 */
@ExtendWith(MockitoExtension.class)
class ForecastGridSyncServiceTest {

    @Mock
    private OpenMeteoGridClient gridClient;

    @Mock
    private WeatherGridForecastMapper forecastMapper;

    private WeatherProperties properties;
    private ForecastGridSyncService service;

    @BeforeEach
    void setUp() {
        properties = new WeatherProperties();
        properties.getGrid().setStep(0.1);
        properties.getGrid().getBounds().setMinLon(114.0);
        properties.getGrid().getBounds().setMaxLon(114.2);
        properties.getGrid().getBounds().setMinLat(38.0);
        properties.getGrid().getBounds().setMaxLat(38.1);
        properties.getGrid().getForecast().setVariables(Arrays.asList("temperature_2m", "precipitation"));
        properties.getGrid().getForecast().setStepHours(1);   // 不抽稀，便于断言时次数量
        properties.getGrid().getForecast().setRetentionDays(0);
        service = new ForecastGridSyncService(properties, gridClient, forecastMapper, new ObjectMapper());
    }

    @Test
    void 只写未来时次且每要素一行() throws Exception {
        LocalDateTime future = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(3);
        LocalDateTime past = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).minusHours(3);

        LinkedHashMap<String, List<GridSample>> byTime = new LinkedHashMap<>();
        byTime.put(past.toString(), sixSlotsAt(past.toString()));
        byTime.put(future.toString(), sixSlotsAt(future.toString()));

        when(gridClient.fetchHourly(any(GridSpec.class), anyList(), anyInt())).thenReturn(byTime);

        GridSyncResult result = service.sync();

        // 过去的时次被跳过，只剩 1 个未来时次 × 2 要素
        assertEquals(2, result.getRows());
        verify(forecastMapper, times(2)).upsert(any());

        ArgumentCaptor<WeatherGridForecast> captor = ArgumentCaptor.forClass(WeatherGridForecast.class);
        verify(forecastMapper, times(2)).upsert(captor.capture());

        WeatherGridForecast temperature = captor.getAllValues().stream()
                .filter(g -> "temperature_2m".equals(g.getVariable()))
                .findFirst().orElse(null);
        assertNotNull(temperature);
        assertEquals(future, temperature.getValidTime());
        assertTrue(temperature.getLeadHours() >= 2 && temperature.getLeadHours() <= 3,
                "时效应是 3 小时左右（起报截断到分钟会有几分钟误差）");
        assertEquals(3, temperature.getNx());
        assertEquals(2, temperature.getNy());
        assertEquals(6, temperature.getValidCount().intValue());
        assertEquals(5.0, temperature.getMinValue(), 1e-9);
        assertEquals(5.0, temperature.getMaxValue(), 1e-9);

        List<Double> stored = new ObjectMapper().readValue(
                temperature.getGridData(), new com.fasterxml.jackson.core.type.TypeReference<List<Double>>() {
                });
        assertEquals(6, stored.size());
        assertEquals(5.0, stored.get(0), 1e-9);
    }

    @Test
    void 时次筛选按未来与间隔抽稀() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 0, 0);

        assertTrue(ForecastGridSyncService.acceptTime(LocalDateTime.of(2026, 12, 15, 6, 0), now, 3));
        assertFalse(ForecastGridSyncService.acceptTime(LocalDateTime.of(2026, 12, 15, 7, 0), now, 3),
                "7 点不是 3 小时档");
        assertFalse(ForecastGridSyncService.acceptTime(LocalDateTime.of(2026, 12, 14, 21, 0), now, 3),
                "过去的时次不要");
        assertTrue(ForecastGridSyncService.acceptTime(LocalDateTime.of(2026, 12, 15, 7, 0), now, 1),
                "stepHours=1 表示不抽稀");
        // 00 点档本身也保留（未来且能被 3 整除）
        assertTrue(ForecastGridSyncService.acceptTime(LocalDateTime.of(2026, 12, 15, 0, 0), now, 3));
    }

    @Test
    void 全部缺测时不写库() {
        LinkedHashMap<String, List<GridSample>> byTime = new LinkedHashMap<>();
        LocalDateTime future = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(3);
        byTime.put(future.toString(), new ArrayList<>(Collections.nCopies(6, (GridSample) null)));
        when(gridClient.fetchHourly(any(GridSpec.class), anyList(), anyInt())).thenReturn(byTime);

        GridSyncResult result = service.sync();

        assertEquals(0, result.getRows());
        verify(forecastMapper, never()).upsert(any());
    }

    @Test
    void 关闭开关时不请求上游() {
        properties.getGrid().getForecast().setEnabled(false);

        GridSyncResult result = service.sync();

        assertFalse(result.isEnabled());
        verify(gridClient, never()).fetchHourly(any(), anyList(), anyInt());
    }

    private List<GridSample> sixSlotsAt(String time) {
        List<GridSample> slots = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Map<String, Double> values = new HashMap<>();
            values.put("temperature_2m", 5.0);
            values.put("precipitation", 0.0);
            slots.add(new GridSample(38.0, 114.0, time, values));
        }
        return slots;
    }
}
