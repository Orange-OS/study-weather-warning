package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 网格文件台账，对应表 weather_grid_file。
 * <p>一行 = 同一数据源 + 同一起报时间的一个合并文件：把该起报下所有预报时效、
 * 所有要素的 GRIB2 消息按顺序拼进同一个文件，所以这里不再是「一条消息一行」。</p>
 */
@Data
@TableName("weather_grid_file")
public class WeatherGridFile {

    /** 正在下载 */
    public static final String STATUS_DOWNLOADING = "DOWNLOADING";
    /** 合并完成、可读 */
    public static final String STATUS_READY = "READY";
    /** 本轮失败，下一轮重试 */
    public static final String STATUS_FAILED = "FAILED";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 数据源 id */
    private Long sourceId;

    /** 数据源编码快照 */
    private String sourceCode;

    /** 数据源名称快照 */
    private String sourceName;

    /** 模式快照 */
    private String model;

    /** 分辨率快照 */
    private String resolution;

    /** 预报流快照 */
    private String stream;

    /** 产品类型快照 */
    private String dataType;

    /** 起报时间（北京时间，= ECMWF 时次 + 8h） */
    private LocalDateTime initTime;

    /** 最小预报时效（小时） */
    private Integer firstStep;

    /** 最大预报时效（小时） */
    private Integer lastStep;

    /** 合并的时效个数 */
    private Integer stepCount;

    /** 步长公式快照 */
    private String stepSpec;

    /** 要素集合快照 */
    private String paramCodes;

    /** 合并后的 GRIB 场数 */
    private Integer fieldCount;

    /** 文件名 */
    private String fileName;

    /** 落盘路径 */
    private String filePath;

    /** 字节数 */
    private Long fileSize;

    /** SHA-256 */
    private String checksum;

    /** 状态 */
    private String status;

    /** 失败原因 */
    private String errorMsg;

    /** 本轮开始时间（北京时间） */
    private LocalDateTime startTime;

    /** 本轮结束时间（北京时间） */
    private LocalDateTime finishTime;

    /** 本轮耗时毫秒 */
    private Long costMs;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
