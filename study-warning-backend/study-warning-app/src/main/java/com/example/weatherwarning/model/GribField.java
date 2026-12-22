package com.example.weatherwarning.model;

import lombok.Data;

/**
 * ECMWF 开放数据索引文件（.index，JSON Lines）里的一条场记录。
 * <p>每个文件旁边都有同名 `.index`，一行描述一个 GRIB 消息及其字节区间，
 * 有了 `_offset` / `_length` 就能用 HTTP Range 只取需要的场。</p>
 */
@Data
public class GribField {

    /** 要素代码，如 2t / tp / 10u */
    private String param;

    /** 层次类型：sfc / pl / sol */
    private String levtype;

    /** 层次值，如 850（气压层）、2（土壤层） */
    private String levelist;

    /** 在 grib2 文件中的起始字节 */
    private long offset;

    /** 该场的字节数；224 字节表示空占位场（如 0 时刻的累积量） */
    private long length;
}
