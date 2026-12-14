package com.example.weatherwarning.service;

import com.example.weatherwarning.client.OpenMeteoGridClient;
import com.example.weatherwarning.config.WeatherProperties;
import com.example.weatherwarning.entity.WeatherGrid;
import com.example.weatherwarning.mapper.WeatherGridMapper;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 格点同步编排的单元测试：用 mock 顶掉 HTTP 与数据库，只验证「抓回来的点 → 场 → 统计 → 写库」这段逻辑。
 */
@ExtendWith(MockitoExtension.class)
class GridSyncServiceTest {

    private static final String TIME = "2026-12-14T21:00";

    @Mock
    private OpenMeteoGridClient gridClient;

    @Mock
    private WeatherGridMapper gridMapper;

    private WeatherProperties properties;
    private GridSyncService service;

    @BeforeEach
    void setUp() {
        properties = new WeatherProperties();
        // 3×2 = 6 个点，方便断言
        properties.getGrid().setVariables(Arrays.asList(
                "temperature_2m", "relative_humidity_2m", "wind_direction_10m"));
        properties.getGrid().setStep(0.1);
        properties.getGrid().getBounds().setMinLon(114.0);
        properties.getGrid().getBounds().setMaxLon(114.2);
        properties.getGrid().getBounds().setMinLat(38.0);
        properties.getGrid().getBounds().setMaxLat(38.1);
        properties.getGrid().setRetentionDays(0); // 不触发清理，断言更干净
        service = new GridSyncService(properties, gridClient, gridMapper, new ObjectMapper());
    }

    @Test
    void 一轮应按要素各写一行并算出统计() throws Exception {
        List<GridSample> samples = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Map<String, Double> values = new HashMap<>();
            values.put("temperature_2m", 10.0 + i);
            values.put("relative_humidity_2m", 40.0 + i);
            samples.add(new GridSample(38.0, 114.0, TIME, values));
        }
        when(gridClient.fetchAll(any(GridSpec.class), anyList())).thenReturn(samples);

        GridSyncResult result = service.sync();

        assertEquals(6, result.getTotalPoints());
        assertEquals(6, result.getValidPoints());
        // 风向字段全缺测 → 只写气温与湿度两行
        assertEquals(2, result.getRows());
        assertEquals(TIME, result.getDataTime());
        assertTrue(result.getErrors().stream().anyMatch(e -> e.contains("wind_direction_10m")),
                "全缺测要素应留下告警明细");

        ArgumentCaptor<WeatherGrid> captor = ArgumentCaptor.forClass(WeatherGrid.class);
        verify(gridMapper, times(2)).upsert(captor.capture());

        WeatherGrid temperature = captor.getAllValues().stream()
                .filter(g -> "temperature_2m".equals(g.getVariable()))
                .findFirst().orElse(null);
        assertNotNull(temperature);
        assertEquals("气温", temperature.getLabel());
        assertEquals("℃", temperature.getUnit());
        assertEquals(3, temperature.getNx());
        assertEquals(2, temperature.getNy());
        assertEquals(10.0, temperature.getMinValue(), 1e-9);
        assertEquals(15.0, temperature.getMaxValue(), 1e-9);
        assertEquals(12.5, temperature.getAvgValue(), 1e-9);
        assertEquals(6, temperature.getValidCount().intValue());

        // grid_data 必须是长度 nx*ny 的 JSON 数组，行优先
        List<Double> stored = new ObjectMapper().readValue(
                temperature.getGridData(), new com.fasterxml.jackson.core.type.TypeReference<List<Double>>() {
                });
        assertEquals(6, stored.size());
        assertEquals(10.0, stored.get(0), 1e-9);
        assertEquals(15.0, stored.get(5), 1e-9);
    }

    @Test
    void 全部缺测时不写库() {
        when(gridClient.fetchAll(any(GridSpec.class), anyList()))
                .thenReturn(new ArrayList<>(Collections.nCopies(6, null)));

        GridSyncResult result = service.sync();

        assertEquals(0, result.getValidPoints());
        assertEquals(0, result.getRows());
        assertFalse(result.getErrors().isEmpty());
        verify(gridMapper, never()).upsert(any());
    }

    @Test
    void 关闭开关时直接返回不请求上游() {
        properties.getGrid().setEnabled(false);

        GridSyncResult result = service.sync();

        assertFalse(result.isEnabled());
        assertEquals(0, result.getRows());
        verify(gridClient, never()).fetchAll(any(), anyList());
    }

    @Test
    void 未知要素只告警不打断() throws Exception {
        properties.getGrid().setVariables(Arrays.asList("temperature_2m", "not_a_field"));
        Map<String, Double> values = new HashMap<>();
        values.put("temperature_2m", 1.0);
        List<GridSample> samples = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            samples.add(new GridSample(38.0, 114.0, TIME, values));
        }
        when(gridClient.fetchAll(any(GridSpec.class), anyList())).thenReturn(samples);

        GridSyncResult result = service.sync();

        assertEquals(1, result.getVariables());
        assertEquals(1, result.getRows());
        assertTrue(result.getErrors().stream().anyMatch(e -> e.contains("not_a_field")));
        verify(gridMapper, times(1)).upsert(any());
    }
}
