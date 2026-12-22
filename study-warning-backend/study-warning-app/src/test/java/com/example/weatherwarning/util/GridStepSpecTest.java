package com.example.weatherwarning.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 步长公式解析测试。口径取自 ECMWF 开放数据：
 * 00/12z 到 360h（前 144h 每 3h，之后每 6h），06/18z 只到 90h（每 3h）。
 */
class GridStepSpecTest {

    private static final String OPER_SPEC = "*:0-144/3,150-360/6;6:0-90/3;18:0-90/3";

    @Test
    void singleRangeWithoutHourPrefixActsAsDefault() {
        List<Integer> steps = GridStepSpec.stepsFor("0-6/3", 0);
        assertEquals(Arrays.asList(0, 3, 6), steps);
    }

    @Test
    void mainRunsGoTo360With85Steps() {
        List<Integer> steps = GridStepSpec.stepsFor(OPER_SPEC, 0);
        assertEquals(85, steps.size());
        assertEquals(0, steps.get(0));
        assertEquals(144, steps.get(48));
        assertEquals(150, steps.get(49));
        assertEquals(360, steps.get(84));

        List<Integer> noon = GridStepSpec.stepsFor(OPER_SPEC, 12);
        assertEquals(85, noon.size());
    }

    @Test
    void shortRunsStopAt90With31Steps() {
        List<Integer> morning = GridStepSpec.stepsFor(OPER_SPEC, 6);
        assertEquals(31, morning.size());
        assertEquals(90, morning.get(30));

        List<Integer> evening = GridStepSpec.stepsFor(OPER_SPEC, 18);
        assertEquals(31, evening.size());
    }

    @Test
    void blankSpecFallsBackToDefault() {
        List<Integer> steps = GridStepSpec.stepsFor("", 0);
        assertEquals(85, steps.size());
        assertEquals(360, steps.get(84));
    }

    @Test
    void singleValueRangeIsAllowed() {
        assertEquals(Arrays.asList(240), GridStepSpec.stepsFor("*:240", 0));
    }

    @Test
    void illegalSpecThrows() {
        assertThrows(IllegalArgumentException.class, () -> GridStepSpec.stepsFor("0-6/x", 0));
        assertThrows(IllegalArgumentException.class, () -> GridStepSpec.stepsFor("0-6/0", 0));
        assertThrows(IllegalArgumentException.class, () -> GridStepSpec.stepsFor("6:0-90/3", 0));
        assertTrue(GridStepSpec.stepsFor("*:0-90/3", 18).contains(90));
    }
}
