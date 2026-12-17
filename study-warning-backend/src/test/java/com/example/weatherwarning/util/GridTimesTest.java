package com.example.weatherwarning.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 网格任务时间口径测试：UTC 与北京（+8）互换、候选起报、可读描述。
 */
class GridTimesTest {

    private static final Set<Integer> INIT_HOURS = new HashSet<>(Arrays.asList(0, 6, 12, 18));

    @Test
    void utcToBeijingIsExactlyEightHours() {
        LocalDateTime utc = LocalDateTime.of(2026, 12, 16, 0, 0);
        assertEquals(LocalDateTime.of(2026, 12, 16, 8, 0), GridTimes.toBj(utc));
        // 18z 跨天：UTC 18:00 → 北京次日 02:00
        assertEquals(LocalDateTime.of(2026, 12, 17, 2, 0), GridTimes.toBj(LocalDateTime.of(2026, 12, 16, 18, 0)));
    }

    @Test
    void beijingToUtcIsExactlyEightHoursBack() {
        assertEquals(LocalDateTime.of(2026, 12, 15, 16, 0), GridTimes.toUtc(LocalDateTime.of(2026, 12, 16, 0, 0)));
        assertEquals(LocalDateTime.of(2026, 12, 16, 18, 0), GridTimes.toUtc(LocalDateTime.of(2026, 12, 17, 2, 0)));
    }

    @Test
    void roundTripKeepsUtcInstant() {
        // 台账里存北京时间、URL 要 UTC，来回换算必须完全回到原值，否则会反复重下
        for (int hour : new int[]{0, 6, 12, 18}) {
            LocalDateTime utc = LocalDateTime.of(2026, 12, 16, hour, 0);
            assertEquals(utc, GridTimes.toUtc(GridTimes.toBj(utc)));
        }
    }

    @Test
    void candidatesAreUtcAndDescending() {
        LocalDateTime nowUtc = LocalDateTime.of(2026, 12, 16, 14, 20);
        List<LocalDateTime> list = GridTimes.candidatesUtc(nowUtc, INIT_HOURS, 36);
        assertEquals(Arrays.asList(
                LocalDateTime.of(2026, 12, 16, 12, 0),
                LocalDateTime.of(2026, 12, 16, 6, 0),
                LocalDateTime.of(2026, 12, 16, 0, 0),
                LocalDateTime.of(2026, 12, 15, 18, 0),
                LocalDateTime.of(2026, 12, 15, 12, 0),
                LocalDateTime.of(2026, 12, 15, 6, 0)), list);
    }

    @Test
    void candidatesRespectLookbackWindow() {
        LocalDateTime nowUtc = LocalDateTime.of(2026, 12, 16, 14, 20);
        List<LocalDateTime> list = GridTimes.candidatesUtc(nowUtc, INIT_HOURS, 12);
        assertEquals(Arrays.asList(
                LocalDateTime.of(2026, 12, 16, 12, 0),
                LocalDateTime.of(2026, 12, 16, 6, 0)), list);
    }

    @Test
    void candidatesNeverExceedNow() {
        LocalDateTime nowUtc = LocalDateTime.of(2026, 12, 16, 0, 5);
        List<LocalDateTime> list = GridTimes.candidatesUtc(nowUtc, INIT_HOURS, 6);
        assertEquals(LocalDateTime.of(2026, 12, 16, 0, 0), list.get(0));
        assertTrue(list.stream().noneMatch(t -> t.isAfter(nowUtc)));
    }

    @Test
    void describeShowsBeijingAndUtcHour() {
        assertEquals("2026-12-16 08:00 北京（00z）", GridTimes.describe(LocalDateTime.of(2026, 12, 16, 0, 0)));
        assertEquals("2026-12-17 02:00 北京（18z）", GridTimes.describe(LocalDateTime.of(2026, 12, 16, 18, 0)));
    }
}
