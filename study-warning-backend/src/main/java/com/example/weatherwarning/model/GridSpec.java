package com.example.weatherwarning.model;

/**
 * 规则经纬网格的定义（只算一次，之后所有批次共用）。
 * <p>格点按下标 {@code row * nx + col} 编号：row 0 为最南（minLat），
 * col 0 为最西（minLon），与 {@code weather_grid.grid_data} 的数组顺序一致。</p>
 */
public final class GridSpec {

    /** 单场格点数上限，防止把 step 写小一个数量级后把内存和上游打爆 */
    private static final int MAX_POINTS = 200_000;

    private final double minLon;
    private final double minLat;
    private final double maxLon;
    private final double maxLat;
    private final int nx;
    private final int ny;
    private final double dx;
    private final double dy;

    private GridSpec(double minLon, double minLat, double maxLon, double maxLat,
                     int nx, int ny, double dx, double dy) {
        this.minLon = minLon;
        this.minLat = minLat;
        this.maxLon = maxLon;
        this.maxLat = maxLat;
        this.nx = nx;
        this.ny = ny;
        this.dx = dx;
        this.dy = dy;
    }

    /**
     * 按「范围 + 格距」生成网格。
     * <p>点数取 round(跨度 / 格距) + 1，再由点数反算精确格距，
     * 这样两端格点正好落在边界上，前端按 bbox 贴图不会错半格。</p>
     */
    public static GridSpec of(double minLon, double minLat, double maxLon, double maxLat, double step) {
        if (!(maxLon > minLon) || !(maxLat > minLat)) {
            throw new IllegalArgumentException("网格范围不合法：maxLon/maxLat 必须大于 minLon/minLat");
        }
        if (!(step > 0)) {
            throw new IllegalArgumentException("格距必须大于 0，当前：" + step);
        }
        int nx = Math.max(2, (int) Math.round((maxLon - minLon) / step) + 1);
        int ny = Math.max(2, (int) Math.round((maxLat - minLat) / step) + 1);
        if ((long) nx * ny > MAX_POINTS) {
            throw new IllegalArgumentException(
                    "格点数 " + ((long) nx * ny) + " 超过上限 " + MAX_POINTS + "，请调大 step");
        }
        return new GridSpec(minLon, minLat, maxLon, maxLat, nx, ny,
                (maxLon - minLon) / (nx - 1), (maxLat - minLat) / (ny - 1));
    }

    public int size() {
        return nx * ny;
    }

    public int indexOf(int row, int col) {
        return row * nx + col;
    }

    public int rowOf(int index) {
        return index / nx;
    }

    public int colOf(int index) {
        return index % nx;
    }

    /** 行号 → 纬度（row 0 最南） */
    public double latOf(int row) {
        if (row <= 0) {
            return round6(minLat);
        }
        if (row >= ny - 1) {
            return round6(maxLat);
        }
        return round6(minLat + row * dy);
    }

    /** 列号 → 经度（col 0 最西） */
    public double lonOf(int col) {
        if (col <= 0) {
            return round6(minLon);
        }
        if (col >= nx - 1) {
            return round6(maxLon);
        }
        return round6(minLon + col * dx);
    }

    public String describe() {
        return String.format("bbox=[%.3f,%.3f,%.3f,%.3f] %dx%d dx=%.4f dy=%.4f 共 %d 点",
                minLon, minLat, maxLon, maxLat, nx, ny, dx, dy, size());
    }

    private static double round6(double v) {
        return Math.round(v * 1_000_000d) / 1_000_000d;
    }

    public double getMinLon() {
        return minLon;
    }

    public double getMinLat() {
        return minLat;
    }

    public double getMaxLon() {
        return maxLon;
    }

    public double getMaxLat() {
        return maxLat;
    }

    public int getNx() {
        return nx;
    }

    public int getNy() {
        return ny;
    }

    public double getDx() {
        return dx;
    }

    public double getDy() {
        return dy;
    }
}
