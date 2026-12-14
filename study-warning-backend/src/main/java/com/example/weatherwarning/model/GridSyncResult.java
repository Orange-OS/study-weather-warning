package com.example.weatherwarning.model;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 一轮格点采集的执行结果。
 */
@Data
public class GridSyncResult {

    /** 配置是否开启 */
    private boolean enabled = true;

    /** 上一轮还没结束，本轮被跳过（防重入） */
    private boolean skipped;

    /** 本轮网格总点数 */
    private int totalPoints;

    /** 成功取到值的点数 */
    private int validPoints;

    /** 实际处理的要素个数 */
    private int variables;

    /** 写入（含更新）行数 */
    private int rows;

    /** 清理掉的过期场次行数 */
    private int purged;

    /** 耗时（毫秒） */
    private long costMs;

    /** 场次时间 */
    private String dataTime;

    /** 失败明细 */
    private List<String> errors = new ArrayList<>();

    public void addError(String message) {
        this.errors.add(message);
    }
}
