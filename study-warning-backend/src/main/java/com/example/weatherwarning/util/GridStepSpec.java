package com.example.weatherwarning.util;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 预报时效公式解析。
 *
 * <p>ECMWF 每个起报时次的时效序列是不一样的：00/12z 到 360h，06/18z 只到 90h，
 * 前 144h 每 3 小时、之后每 6 小时。写成公式放在表里，改口径不用改代码。</p>
 *
 * <p>语法：{@code 时次:区间[,区间...];时次:区间...}，{@code *} 表示未列出的时次走这条默认规则。
 * 区间写法 {@code 起-止/间隔}，省略间隔按 1 处理。例如：</p>
 * <pre>
 * *:0-144/3,150-360/6;6:0-90/3;18:0-90/3
 * </pre>
 */
public final class GridStepSpec {

    /** 配置为空时的兜底口径 */
    private static final String DEFAULT_SPEC = "0-144/3,150-360/6";

    private GridStepSpec() {
    }

    /**
     * 解析出某个起报时次的完整时效列表（升序、去重）。
     *
     * @param spec     表里的 steps_spec
     * @param initHour 起报时次 0/6/12/18
     * @throws IllegalArgumentException 公式非法
     */
    public static List<Integer> stepsFor(String spec, int initHour) {
        String text = StringUtils.hasText(spec) ? spec.trim() : DEFAULT_SPEC;
        String hit = null;
        String fallback = null;

        for (String part : text.split(";")) {
            String segment = part.trim();
            if (segment.isEmpty()) {
                continue;
            }
            int idx = segment.indexOf(':');
            if (idx < 0) {
                if (fallback == null) {
                    fallback = segment;
                }
                continue;
            }
            String key = segment.substring(0, idx).trim();
            String ranges = segment.substring(idx + 1).trim();
            if ("*".equals(key)) {
                if (fallback == null) {
                    fallback = ranges;
                }
            } else if (key.equals(String.valueOf(initHour))) {
                hit = ranges;
            }
        }

        String ranges = hit != null ? hit : fallback;
        if (!StringUtils.hasText(ranges)) {
            throw new IllegalArgumentException("步长公式缺少时次 " + initHour + " 的规则：" + spec);
        }
        return parseRanges(ranges);
    }

    private static List<Integer> parseRanges(String ranges) {
        Set<Integer> steps = new LinkedHashSet<>();
        for (String item : ranges.split(",")) {
            String token = item.trim();
            if (token.isEmpty()) {
                continue;
            }
            int step = 1;
            String body = token;
            int slash = token.indexOf('/');
            if (slash >= 0) {
                body = token.substring(0, slash).trim();
                step = parseInt(token.substring(slash + 1).trim(), token);
            }
            int from;
            int to;
            int dash = body.indexOf('-');
            if (dash >= 0) {
                from = parseInt(body.substring(0, dash).trim(), token);
                to = parseInt(body.substring(dash + 1).trim(), token);
            } else {
                from = parseInt(body, token);
                to = from;
            }
            if (step <= 0) {
                throw new IllegalArgumentException("步长间隔必须为正数：" + token);
            }
            if (to < from) {
                throw new IllegalArgumentException("时效区间起止颠倒：" + token);
            }
            for (int s = from; s <= to; s += step) {
                steps.add(s);
            }
        }
        if (steps.isEmpty()) {
            return Collections.emptyList();
        }
        List<Integer> list = new ArrayList<>(steps);
        Collections.sort(list);
        return list;
    }

    private static int parseInt(String value, String token) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("时效写法非法：" + token);
        }
    }
}
