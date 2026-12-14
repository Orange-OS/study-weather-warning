package com.example.weatherwarning.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 网格定义与统计的单元测试（纯计算，不联网、不连库）。
 */
class GridSpecTest {

    @Test
    void 市域默认范围按零点零五度应生成四十乘二十八() {
        GridSpec spec = GridSpec.of(113.525, 37.435, 115.483, 38.763, 0.05);

        assertEquals(40, spec.getNx());
        assertEquals(28, spec.getNy());
        assertEquals(1120, spec.size());
        // 两端格点必须落在边界上，前端按 bbox 贴图才不会错半格
        assertEquals(113.525, spec.lonOf(0), 1e-9);
        assertEquals(115.483, spec.lonOf(spec.getNx() - 1), 1e-9);
        assertEquals(37.435, spec.latOf(0), 1e-9);
        assertEquals(38.763, spec.latOf(spec.getNy() - 1), 1e-9);
        // 点数反算的格距应接近配置值
        assertTrue(Math.abs(spec.getDx() - 0.05) < 0.005, "dx 应接近 0.05");
        assertTrue(Math.abs(spec.getDy() - 0.05) < 0.005, "dy 应接近 0.05");
    }

    @Test
    void 下标与行列应可逆且行零在最南() {
        GridSpec spec = GridSpec.of(113.0, 37.0, 114.0, 38.0, 0.1);

        assertEquals(0, spec.indexOf(0, 0));
        assertEquals(spec.getNx(), spec.indexOf(1, 0));
        // 第 0 行是最南一行，纬度最小
        assertEquals(37.0, spec.latOf(0), 1e-9);
        assertTrue(spec.latOf(1) > spec.latOf(0));
        assertEquals(2, spec.rowOf(2 * spec.getNx() + 3));
        assertEquals(3, spec.colOf(2 * spec.getNx() + 3));
    }

    @Test
    void 非法参数应抛出明确异常() {
        assertThrows(IllegalArgumentException.class,
                () -> GridSpec.of(114.0, 37.0, 113.0, 38.0, 0.05));
        assertThrows(IllegalArgumentException.class,
                () -> GridSpec.of(113.0, 38.0, 114.0, 37.0, 0.05));
        assertThrows(IllegalArgumentException.class,
                () -> GridSpec.of(113.0, 37.0, 114.0, 38.0, 0));
        // step 写得太小（0.001°）会超过点数上限，应在生成前挡掉
        assertThrows(IllegalArgumentException.class,
                () -> GridSpec.of(113.0, 37.0, 115.5, 38.8, 0.001));
    }

    @Test
    void 统计应忽略缺测() {
        List<Double> values = new ArrayList<>(Arrays.asList(1.0, null, 3.0, 5.0, null));
        GridStats stats = GridStats.of(values);

        assertEquals(3, stats.getCount());
        assertEquals(1.0, stats.getMin(), 1e-9);
        assertEquals(5.0, stats.getMax(), 1e-9);
        assertEquals(3.0, stats.getAvg(), 1e-9);
        assertFalse(stats.isEmpty());

        assertTrue(GridStats.of(Arrays.asList(null, null)).isEmpty());
        assertTrue(GridStats.of(null).isEmpty());
    }
}
