package com.example.weatherwarning.model;

import lombok.Data;

import java.util.List;

/**
 * 一场格点数据的基础统计（最小值 / 最大值 / 均值 / 有效点数）。
 * <p>前端画色阶要用 min/max 做归一化，缺测点不参与统计。</p>
 */
@Data
public class GridStats {

    private double min = Double.NaN;
    private double max = Double.NaN;
    private double avg = Double.NaN;
    private int count;

    public static GridStats of(List<Double> values) {
        GridStats stats = new GridStats();
        if (values == null) {
            return stats;
        }
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        double sum = 0;
        int count = 0;
        for (Double v : values) {
            if (v == null || v.isNaN() || v.isInfinite()) {
                continue;
            }
            min = Math.min(min, v);
            max = Math.max(max, v);
            sum += v;
            count++;
        }
        if (count > 0) {
            stats.min = min;
            stats.max = max;
            stats.avg = sum / count;
            stats.count = count;
        }
        return stats;
    }

    public boolean isEmpty() {
        return count == 0;
    }
}
