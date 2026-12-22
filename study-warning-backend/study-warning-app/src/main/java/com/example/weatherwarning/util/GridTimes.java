package com.example.weatherwarning.util;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * 网格任务的时间口径工具。
 *
 * <p>项目里同时存在两种时区，必须分清：</p>
 * <ul>
 *   <li><b>UTC</b>：ECMWF 的起报时次、URL 里的时间戳、探活与合并的计算口径，
 *       例如 {@code 20261216000000-84h-…} 里的 00z；</li>
 *   <li><b>北京时间</b>：台账 {@code init_time} / {@code start_time} / {@code finish_time}
 *       以及日志要给人看的时间。</li>
 * </ul>
 *
 * <p>中国无夏令时，北京固定为 UTC+8，所以这里用固定偏移而不是 ZoneId，语义更直白。</p>
 */
public final class GridTimes {

    /** 北京与 UTC 的小时差 */
    public static final int BJ_HOURS = 8;

    /** 北京时间偏移 */
    public static final ZoneOffset BJ_OFFSET = ZoneOffset.ofHours(BJ_HOURS);

    /** 日志/消息里用的时间格式 */
    private static final DateTimeFormatter LABEL_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private GridTimes() {
    }

    /** 当前 UTC 时间（秒级以下清零） */
    public static LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC).withNano(0);
    }

    /** 当前北京时间（秒级以下清零） */
    public static LocalDateTime nowBj() {
        return LocalDateTime.now(BJ_OFFSET).withNano(0);
    }

    /** UTC → 北京 */
    public static LocalDateTime toBj(LocalDateTime utc) {
        return utc == null ? null : utc.plusHours(BJ_HOURS);
    }

    /** 北京 → UTC */
    public static LocalDateTime toUtc(LocalDateTime bj) {
        return bj == null ? null : bj.minusHours(BJ_HOURS);
    }

    /**
     * 候选起报时间（UTC，按时间倒序）：从 {@code nowUtc} 往前回溯 {@code lookbackHours} 小时，
     * 只保留命中 {@code initHours}（UTC 时次，如 0/6/12/18）的整点。
     *
     * @param nowUtc        当前 UTC 时间
     * @param initHours     起报时次集合（UTC）
     * @param lookbackHours 回溯小时数
     */
    public static List<LocalDateTime> candidatesUtc(LocalDateTime nowUtc, Set<Integer> initHours, int lookbackHours) {
        if (nowUtc == null || initHours == null || initHours.isEmpty()) {
            return Collections.emptyList();
        }
        int hours = Math.max(1, lookbackHours);
        LocalDateTime now = nowUtc.withMinute(0).withSecond(0).withNano(0);
        LocalDateTime from = now.minusHours(hours);
        List<LocalDateTime> list = new ArrayList<>();
        for (LocalDateTime t = now; !t.isBefore(from); t = t.minusHours(1)) {
            if (initHours.contains(t.getHour())) {
                list.add(t);
            }
        }
        return list;
    }

    /**
     * 起报时间的可读描述，例如 {@code 2026-12-16 08:00 北京（00z）}。
     */
    public static String describe(LocalDateTime initUtc) {
        if (initUtc == null) {
            return "null";
        }
        return String.format("%s 北京（%02dz）", toBj(initUtc).format(LABEL_FMT), initUtc.getHour());
    }
}
