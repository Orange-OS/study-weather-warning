package com.example.weatherwarning.model;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 单个网格数据源一轮下载的结果。
 */
@Data
public class GridSyncResult {

    private final String sourceCode;

    /** 本轮选中的起报时间（北京时间），未找到可用起报时为空 */
    private LocalDateTime initTime;

    /** 是否产出了可读文件 */
    private boolean ready;

    /** 是否因为已存在最新文件而跳过 */
    private boolean skipped;

    private int stepCount;

    private int fieldCount;

    private long bytes;

    private long costMs;

    private String message;
}
