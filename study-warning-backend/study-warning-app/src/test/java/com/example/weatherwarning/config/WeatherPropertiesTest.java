package com.example.weatherwarning.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.support.CronExpression;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 调度配置的口径测试：把「实况只取整点」和「每天调用不超过 1000 次」钉在测试里，
 * 避免以后有人把 cron 改回 15 分钟、把接口配额再烧一遍。
 */
class WeatherPropertiesTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 每天允许的接口调用上限（需求口径） */
    private static final int DAILY_CALL_BUDGET = 1000;

    /** 当前启用的采集点位数：石家庄 8 区 + 11 县 + 2 县级市 */
    private static final int ENABLED_LOCATIONS = 21;

    @Test
    @DisplayName("实况 cron 每天只触发 24 次（整点档）")
    void currentCronFiresOncePerHour() {
        assertEquals(24, firesPerDay(new WeatherProperties().getTask().getCurrentCron()),
                "实况 cron 应每天 24 轮；15 分钟档是 96 轮，会让调用量超预算");
    }

    @Test
    @DisplayName("预报 cron 每天只触发 4 次")
    void forecastCronFiresFourTimesPerDay() {
        assertEquals(4, firesPerDay(new WeatherProperties().getTask().getForecastCron()));
    }

    @Test
    @DisplayName("实况 + 预报每天调用量在 1000 次预算内")
    void dailyCallsStayWithinBudget() {
        WeatherProperties.Task task = new WeatherProperties().getTask();
        int rounds = firesPerDay(task.getCurrentCron()) + firesPerDay(task.getForecastCron());
        int calls = rounds * ENABLED_LOCATIONS;
        assertTrue(calls <= DAILY_CALL_BUDGET,
                "每天调用 " + calls + " 次，超出预算 " + DAILY_CALL_BUDGET + " 次");
    }

    @Test
    @DisplayName("实况 cron 只落在整点，取到的就是整点档")
    void currentCronFiresOnlyOnTheHour() {
        CronExpression cron = CronExpression.parse(new WeatherProperties().getTask().getCurrentCron());
        ZonedDateTime t = ZonedDateTime.of(2025, 12, 31, 23, 59, 59, 0, ZONE);
        LocalDate day = LocalDate.of(2026, 1, 1);
        int checked = 0;
        while (true) {
            t = cron.next(t);
            if (t == null || !t.toLocalDate().equals(day)) {
                break;
            }
            assertEquals(0, t.getMinute(), "触发时间应为整点：" + t);
            assertTrue(t.getSecond() == 0, "触发时间应为整点的第 0 秒：" + t);
            checked++;
        }
        assertEquals(24, checked);
    }

    /** 统计某个 cron 在 2026-01-01 这一天（Asia/Shanghai）触发几次 */
    private int firesPerDay(String cronExpr) {
        CronExpression cron = CronExpression.parse(cronExpr);
        ZonedDateTime t = ZonedDateTime.of(2025, 12, 31, 23, 59, 59, 0, ZONE);
        LocalDate day = LocalDate.of(2026, 1, 1);
        int count = 0;
        while (true) {
            t = cron.next(t);
            if (t == null || !t.toLocalDate().equals(day)) {
                return count;
            }
            count++;
        }
    }
}
