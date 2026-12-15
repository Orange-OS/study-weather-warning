package com.example.weatherwarning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 天气抓取配置。对应 application.yml 中的 weather.* 节点。
 * <p>采集地点不在此维护，改由数据库表 weather_location 管理。</p>
 * <p>格点场（实况 + 预报）已下线：原先的 Open-Meteo 多点采集链路连同
 * /api/weather/grid 接口一并移除，网格数据后续改为读取 ECMWF 网格文件。</p>
 */
@Data
@ConfigurationProperties(prefix = "weather")
public class WeatherProperties {

    /** 接口相关 */
    private Api api = new Api();

    /** 定时任务相关 */
    private Task task = new Task();

    @Data
    public static class Api {
        /** 接口根地址，例如 https://api.open-meteo.com/v1 */
        private String baseUrl = "https://api.open-meteo.com/v1";
        /** 连接超时（毫秒） */
        private int connectTimeout = 5000;
        /** 读取超时（毫秒） */
        private int readTimeout = 10000;
        /** 最大尝试次数（含首次） */
        private int maxRetry = 3;
        /** 逐日预报天数 */
        private int forecastDays = 7;
    }

    @Data
    public static class Task {
        /** 是否启用定时任务 */
        private boolean enabled = true;
        /**
         * 实况抓取 cron。只取整点档。
         * <p>上游 current 虽按 15 分钟出档，但接口每天有 1000 次调用上限：22 个点位按 15 分钟抓
         * 是 96 轮 = 2112 次/天，必超；整点抓 24 轮 = 528 次/天，与预报 88 次合计约 616 次/天。</p>
         */
        private String currentCron = "0 0 * * * ?";
        /**
         * 预报抓取 cron。模式预报每天只更新约 4 次（约 03/09/15/21 UTC 跑批，
         * 出数滞后 1~3 小时），北京时间取跑批后 40 分，每天 4 次足够。
         */
        private String forecastCron = "0 40 4,10,16,22 * * ?";
        /** 时区 */
        private String zone = "Asia/Shanghai";
        /** 启动后是否立即执行一次 */
        private boolean runOnStartup = false;
    }
}
