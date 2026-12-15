package com.example.weatherwarning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 天气抓取配置。对应 application.yml 中的 weather.* 节点。
 * <p>采集地点不在此维护，改由数据库表 weather_location 管理。</p>
 */
@Data
@ConfigurationProperties(prefix = "weather")
public class WeatherProperties {

    /** 接口相关 */
    private Api api = new Api();

    /** 定时任务相关 */
    private Task task = new Task();

    /** 格点场（网格数据）相关 */
    private Grid grid = new Grid();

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
         * 实况抓取 cron。上游 current 为 15 分钟一档，按 15 分钟对齐，
         * 比这更快只会重复 upsert 同一档数据。
         */
        private String currentCron = "0 0/15 * * * ?";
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

    /**
     * 格点场（网格数据）配置。
     * <p>点位数据是「一个地点一个值」，格点场是「一片区域每 N 公里一个值」，
     * 用来在地图上画色斑/等值面，而不是只给区县填一个色块。</p>
     */
    @Data
    public static class Grid {
        /** 是否启用格点场采集 */
        private boolean enabled = true;

        /** 采集要素（Open-Meteo 字段名）；不在内置要素表里的会被忽略并告警 */
        private List<String> variables = new ArrayList<>(Arrays.asList(
                "temperature_2m", "relative_humidity_2m", "precipitation",
                "wind_speed_10m", "wind_direction_10m", "pressure_msl"));

        /** 网格覆盖范围（默认石家庄市域外框） */
        private Bounds bounds = new Bounds();

        /**
         * 格距（度）。0.05° ≈ 5km：市域约 40×28 = 1120 个点。
         * 调小到 0.02° 点数涨到 6633，请求批次翻 5 倍，注意免费额度。
         */
        private double step = 0.05;

        /** 单次请求携带的坐标个数。多坐标请求点越多越慢，100 是实测较稳的档位 */
        private int chunkSize = 100;

        /** 连接超时（毫秒），格点请求比单点慢，单独配置 */
        private int connectTimeout = 5000;

        /** 读取超时（毫秒） */
        private int readTimeout = 20000;

        /** 单批最大尝试次数（含首次） */
        private int maxRetry = 3;

        /**
         * 批与批之间的间隔（毫秒）。12 批连着打会触发 Open-Meteo 的「每分钟请求上限」，
         * 实测会返回 429 Minutely API request limit exceeded，所以默认在批间留一点空。
         * 实测 1.2s 约每 75s 撞一次限流，7s 才稳定通过，代价是一轮约 2 分钟（每小时一次，可接受）。
         */
        private int batchIntervalMs = 7000;

        /** 触发 429 后等待多久再重试（毫秒）。上游提示「try again in one minute」，取 61s */
        private int rateLimitWaitMs = 61000;

        /** 一轮里最多因限流等待几次（每次 61s，避免无限等） */
        private int rateLimitRetry = 2;

        /** 指定模式（如 ecmwf_ifs025）；留空 = best_match */
        private String model = "";

        /** 请求时区，决定 current.time 的口径（本地时间） */
        private String zone = "Asia/Shanghai";

        /** 采集 cron。上游 current 为 1 小时一档，逐小时抓一次即可 */
        private String cron = "0 5 * * * ?";

        /** 历史保留天数，过期场次每小时清理一次 */
        private int retentionDays = 3;

        /** 启动后是否立即采一次（默认关，避免启动被 12 批请求拖慢） */
        private boolean runOnStartup = false;

        /** run-on-startup 打开时，启动后延迟多久再采（毫秒），给点位启动同步让出限流窗口 */
        private long startupDelayMs = 90000;

        /** 格点预报：独立一张表、独立一条 cron，不影响上面的实况格点 */
        private Forecast forecast = new Forecast();

        @Data
        public static class Bounds {
            /** 西边界经度 */
            private double minLon = 113.525;
            /** 南边界纬度 */
            private double minLat = 37.435;
            /** 东边界经度 */
            private double maxLon = 115.483;
            /** 北边界纬度 */
            private double maxLat = 38.763;
        }

        /**
         * 格点预报配置（weather.grid.forecast.*）。
         * <p>与实况格点共用网格范围与格距，但要素、时次、频率完全独立——
         * 预报要一次拿「多个未来时次」，请求量与存储量都比实况大一截。</p>
         */
        @Data
        public static class Forecast {
            /** 是否启用格点预报采集 */
            private boolean enabled = true;

            /** 预报要素，先只做气温与降水（6 个要素会让行数翻三倍） */
            private List<String> variables = new ArrayList<>(Arrays.asList(
                    "temperature_2m", "precipitation"));

            /** 预报天数：2 → 48 个逐时次 */
            private int forecastDays = 2;

            /** 时次抽稀：只保留小时能被它整除的时次，3 表示逐 3 小时一档 */
            private int stepHours = 3;

            /** 单批坐标数 */
            private int chunkSize = 100;

            /** 连接超时（毫秒） */
            private int connectTimeout = 5000;

            /** 读取超时（毫秒）。hourly 多时次响应比 current 大好几倍，单独放宽 */
            private int readTimeout = 40000;

            /** 单批最大尝试次数（含首次） */
            private int maxRetry = 3;

            /** 批间间隔（毫秒），同样为了避开上游每分钟限流 */
            private int batchIntervalMs = 7000;

            /** 触发 429 后等待多久再重试（毫秒） */
            private int rateLimitWaitMs = 61000;

            /** 一轮里最多因限流等待几次 */
            private int rateLimitRetry = 2;

            /** 指定模式；留空 = best_match */
            private String model = "";

            /** 请求时区，决定 hourly.time 的口径（本地时间） */
            private String zone = "Asia/Shanghai";

            /** 采集 cron：跟随模式跑批（约 03/09/15/21 UTC 出数），北京时间取跑批后 20 分 */
            private String cron = "0 20 3,9,15,21 * * ?";

            /** 历史起报保留天数 */
            private int retentionDays = 2;

            /** 启动是否采一轮（默认关） */
            private boolean runOnStartup = false;

            /** run-on-startup 打开时，启动后延迟多久再采（毫秒） */
            private long startupDelayMs = 180000;
        }
    }
}
