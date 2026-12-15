package com.example.weatherwarning.model;

import lombok.Data;

/**
 * 一次合并落盘的结果。
 */
@Data
public class MergeOutcome {

    private String filePath;

    private String fileName;

    private long fileSize;

    private int fieldCount;

    private String checksum;
}
