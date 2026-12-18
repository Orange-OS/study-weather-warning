package com.example.weatherwarning.model;

import java.util.Locale;

/**
 * 查询网格场时的经纬度范围，顺序为 west,south,east,north（WGS84）。
 */
public final class GridBounds {

    private final double west;
    private final double south;
    private final double east;
    private final double north;

    public GridBounds(double west, double south, double east, double north) {
        this.west = west;
        this.south = south;
        this.east = east;
        this.north = north;
    }

    public static GridBounds parse(String text) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("bbox 不能为空");
        }
        String[] parts = text.split(",");
        if (parts.length != 4) {
            throw new IllegalArgumentException("bbox 需要 4 个数值：west,south,east,north");
        }
        double[] values = new double[4];
        for (int i = 0; i < parts.length; i++) {
            try {
                values[i] = Double.parseDouble(parts[i].trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("bbox 含有非数字内容");
            }
            if (Double.isNaN(values[i]) || Double.isInfinite(values[i])) {
                throw new IllegalArgumentException("bbox 含有非法数值");
            }
        }
        double west = values[0];
        double south = values[1];
        double east = values[2];
        double north = values[3];
        if (west < -180 || east > 180 || west >= east) {
            throw new IllegalArgumentException("bbox 经度需满足 -180 <= west < east <= 180");
        }
        if (south < -90 || north > 90 || south >= north) {
            throw new IllegalArgumentException("bbox 纬度需满足 -90 <= south < north <= 90");
        }
        return new GridBounds(west, south, east, north);
    }

    public double getWest() {
        return west;
    }

    public double getSouth() {
        return south;
    }

    public double getEast() {
        return east;
    }

    public double getNorth() {
        return north;
    }

    public String describe() {
        return String.format(Locale.ROOT, "%.4f,%.4f,%.4f,%.4f", west, south, east, north);
    }
}
