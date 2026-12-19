package com.example.weatherwarning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 网格文件下载配置，对应 application.yml 的 weather.grid.*。
 * <p>具体抓什么（地址、要素、步长、调度 cron、保留期）不在这里维护，
 * 全部落在表 weather_grid_source：接一个新网格源只插一行，不改配置、不重启。</p>
 */
@Data
@ConfigurationProperties(prefix = "weather.grid")
public class GridProperties {

    /** 是否启用网格下载调度 */
    private boolean enabled = true;

    /** 合并后网格文件的落盘根目录（相对启动目录或绝对路径） */
    private String rootDir = "data/grid";

    /** 连接超时（毫秒） */
    private int connectTimeout = 15000;

    /** 读取超时（毫秒）：单次请求可能几十 MB，给足 */
    private int readTimeout = 180000;

    /** 最大尝试次数（含首次） */
    private int maxRetry = 3;

    /** 重试间隔基数（毫秒），第 n 次失败后等待 n * backoff */
    private long retryBackoffMs = 3000;

    /** 数据源未单独配置 poll-cron 时的兜底 cron */
    private String defaultCron = "0 30 5,11,17,23 * * ?";

    /** 兜底 cron 时区 */
    private String zone = "Asia/Shanghai";

    /** 启动后是否立即跑一轮 */
    private boolean runOnStartup = false;

    /** 调度注册表与数据库的对账间隔（毫秒） */
    private long reconcileIntervalMs = 60000L;

    /** 同时执行的数据源任务数上限 */
    private int maxConcurrentSource = 2;

    /**
     * 每轮最多处理的起报数（含最新一个）。
     * <p>设为 1 时退化为「只补最新一个完整起报」；默认 2 可在不漏采的前提下
     * 让 00z 与 06z 在同一轮补上。调大后一轮耗时和流量会成倍增加。</p>
     */
    private int maxInitsPerRound = 2;

    /** Python 网格服务地址：/api/v1/grib/field 由它解码 GRIB2 */
    private String decoderUrl = "http://192.168.1.8:8082";

    /** 网格解码服务连接超时（毫秒） */
    private int decoderConnectTimeoutMs = 5000;

    /** 网格解码服务读取超时（毫秒）：首次读取大文件索引可能较慢 */
    private int decoderReadTimeoutMs = 30000;
}
