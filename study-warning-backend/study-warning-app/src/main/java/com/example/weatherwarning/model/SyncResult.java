package com.example.weatherwarning.model;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 一轮抓取的执行结果汇总。
 */
@Data
public class SyncResult {

    /** 地点总数 */
    private int total;

    /** 成功地点数 */
    private int success;

    /** 失败地点数 */
    private int failed;

    /** 实况写入行数（含更新） */
    private int currentRows;

    /** 逐日预报写入行数（含更新） */
    private int dailyRows;

    /** 失败明细 */
    private List<String> errors = new ArrayList<>();

    public void markSuccess(int currentRows, int dailyRows) {
        this.success++;
        this.currentRows += currentRows;
        this.dailyRows += dailyRows;
    }

    public void markFailed(String message) {
        this.failed++;
        this.errors.add(message);
    }
}
