-- ============================================================
-- 天气数据定时抓取 - 数据库初始化脚本
-- 库：weather_warning   字符集：utf8mb4
-- 目标库版本：MySQL 5.7.41 / 8.4（均兼容）
-- ============================================================

CREATE DATABASE IF NOT EXISTS `weather_warning`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `weather_warning`;

-- ------------------------------------------------------------
-- 采集地点配置（点位来源：本表；改点位只改数据，不改代码）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `weather_location` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`        VARCHAR(32) NOT NULL COMMENT '地点编码（国标行政区划代码，如 130102）',
    `name`        VARCHAR(64) NOT NULL COMMENT '地点名称，如 长安区',
    `province`    VARCHAR(32)          DEFAULT NULL COMMENT '省，如 河北省',
    `city`        VARCHAR(32)          DEFAULT NULL COMMENT '市，如 石家庄市',
    `latitude`    DECIMAL(9,6) NOT NULL COMMENT '纬度',
    `longitude`   DECIMAL(9,6) NOT NULL COMMENT '经度',
    `timezone`    VARCHAR(64) NOT NULL DEFAULT 'Asia/Shanghai' COMMENT '时区',
    `enabled`     TINYINT     NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用，0 停用',
    `sort_no`     INT         NOT NULL DEFAULT 0 COMMENT '排序号，越小越靠前',
    `create_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_code` (`code`),
    KEY `idx_enabled_sort` (`enabled`, `sort_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '采集地点配置表';

-- ------------------------------------------------------------
-- 天气实况快照
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `weather_current` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `location_code` VARCHAR(32)  NOT NULL COMMENT '地点编码（对应 weather_location.code）',
    `location_name` VARCHAR(64)  NOT NULL COMMENT '地点名称',
    `latitude`      DECIMAL(9,6) NOT NULL COMMENT '纬度',
    `longitude`     DECIMAL(9,6) NOT NULL COMMENT '经度',
    `data_time`     DATETIME     NOT NULL COMMENT '观测时间（接口 current.time）',
    `temperature`   DECIMAL(5,1)          DEFAULT NULL COMMENT '气温 ℃',
    `apparent_temp` DECIMAL(5,1)          DEFAULT NULL COMMENT '体感温度 ℃',
    `humidity`      INT                   DEFAULT NULL COMMENT '相对湿度 %',
    `precipitation` DECIMAL(6,2)          DEFAULT NULL COMMENT '降水量 mm',
    `weather_code`  INT                   DEFAULT NULL COMMENT 'WMO 天气码',
    `weather_text`  VARCHAR(32)           DEFAULT NULL COMMENT '天气现象中文',
    `wind_speed`    DECIMAL(5,1)          DEFAULT NULL COMMENT '风速 km/h',
    `wind_dir`      INT                   DEFAULT NULL COMMENT '风向角度',
    `pressure`      DECIMAL(7,1)          DEFAULT NULL COMMENT '海平面气压 hPa',
    `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_loc_time` (`location_code`, `data_time`),
    KEY `idx_data_time` (`data_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '天气实况快照';

-- ------------------------------------------------------------
-- 逐日预报
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `weather_daily` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `location_code`  VARCHAR(32)  NOT NULL COMMENT '地点编码',
    `location_name`  VARCHAR(64)  NOT NULL COMMENT '地点名称',
    `forecast_date`  DATE         NOT NULL COMMENT '预报日期',
    `weather_code`   INT                   DEFAULT NULL COMMENT 'WMO 天气码',
    `weather_text`   VARCHAR(32)           DEFAULT NULL COMMENT '天气现象中文',
    `temp_max`       DECIMAL(5,1)          DEFAULT NULL COMMENT '最高气温 ℃',
    `temp_min`       DECIMAL(5,1)          DEFAULT NULL COMMENT '最低气温 ℃',
    `precip_sum`     DECIMAL(6,2)          DEFAULT NULL COMMENT '降水量合计 mm',
    `precip_prob`    INT                   DEFAULT NULL COMMENT '降水概率 %',
    `wind_speed_max` DECIMAL(5,1)          DEFAULT NULL COMMENT '最大风速 km/h',
    `wind_dir_dom`   INT                   DEFAULT NULL COMMENT '主导风向角度',
    `sunrise`        VARCHAR(8)            DEFAULT NULL COMMENT '日出 HH:mm',
    `sunset`         VARCHAR(8)            DEFAULT NULL COMMENT '日落 HH:mm',
    `create_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_loc_date` (`location_code`, `forecast_date`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '逐日预报';

-- ------------------------------------------------------------
-- 格点场（网格数据）
-- 一个时次、一个要素 = 一行；要素值以「行优先 JSON 数组」存放在 grid_data，
-- 数组下标 = row * nx + col，row 0 为最南（min_lat）、col 0 为最西（min_lon）。
-- 这样一次抓取只写 6 行（6 个要素），前端一次请求就能拿到整片场。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `weather_grid` (
    `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `variable`    VARCHAR(32)   NOT NULL COMMENT '要素（Open-Meteo 字段名，如 temperature_2m）',
    `label`       VARCHAR(32)            DEFAULT NULL COMMENT '要素中文名，如 气温',
    `unit`        VARCHAR(16)            DEFAULT NULL COMMENT '单位，如 ℃',
    `data_time`   DATETIME      NOT NULL COMMENT '场次时间（接口 current.time）',
    `min_lon`     DECIMAL(9,4)  NOT NULL COMMENT '西边界经度',
    `min_lat`     DECIMAL(9,4)  NOT NULL COMMENT '南边界纬度',
    `max_lon`     DECIMAL(9,4)  NOT NULL COMMENT '东边界经度',
    `max_lat`     DECIMAL(9,4)  NOT NULL COMMENT '北边界纬度',
    `nx`          INT           NOT NULL COMMENT '经向格点数',
    `ny`          INT           NOT NULL COMMENT '纬向格点数',
    `dx`          DECIMAL(9,6)  NOT NULL COMMENT '实际经向格距（度）',
    `dy`          DECIMAL(9,6)  NOT NULL COMMENT '实际纬向格距（度）',
    `grid_data`   LONGTEXT               DEFAULT NULL COMMENT '要素值 JSON 数组（行优先，缺测 null）',
    `min_value`   DECIMAL(10,3)          DEFAULT NULL COMMENT '场次最小值',
    `max_value`   DECIMAL(10,3)          DEFAULT NULL COMMENT '场次最大值',
    `avg_value`   DECIMAL(10,3)          DEFAULT NULL COMMENT '场次平均值',
    `valid_count` INT                    DEFAULT NULL COMMENT '有效格点数',
    `create_time` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_var_time` (`variable`, `data_time`),
    KEY `idx_time` (`data_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '格点场（网格数据）';

-- 已有库升级（schema.sql 整体重跑即可，本表 IF NOT EXISTS 不会动老数据）：
--   CREATE TABLE ... weather_grid ...  见上；或直接执行本文件。

-- ------------------------------------------------------------
-- 格点预报（网格预报数据）
-- 与 weather_grid 完全独立：那边一笔是「实况场」，这边一笔是「某个起报时次的预报场」。
-- 一行 = 一个要素 × 一个起报时次 × 一个预报有效时次，值仍是行优先一维 JSON 数组。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `weather_grid_forecast` (
    `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `variable`    VARCHAR(32)   NOT NULL COMMENT '要素（Open-Meteo 字段名）',
    `label`       VARCHAR(32)            DEFAULT NULL COMMENT '要素中文名',
    `unit`        VARCHAR(16)            DEFAULT NULL COMMENT '单位',
    `issue_time`  DATETIME      NOT NULL COMMENT '起报时刻（上游不返回，取抓取时刻对齐到档）',
    `valid_time`  DATETIME      NOT NULL COMMENT '预报有效时刻（hourly.time[t]）',
    `lead_hours`  INT           NOT NULL COMMENT '预报时效 = valid_time - issue_time（小时）',
    `min_lon`     DECIMAL(9,4)  NOT NULL COMMENT '西边界经度',
    `min_lat`     DECIMAL(9,4)  NOT NULL COMMENT '南边界纬度',
    `max_lon`     DECIMAL(9,4)  NOT NULL COMMENT '东边界经度',
    `max_lat`     DECIMAL(9,4)  NOT NULL COMMENT '北边界纬度',
    `nx`          INT           NOT NULL COMMENT '经向格点数',
    `ny`          INT           NOT NULL COMMENT '纬向格点数',
    `dx`          DECIMAL(9,6)  NOT NULL COMMENT '实际经向格距（度）',
    `dy`          DECIMAL(9,6)  NOT NULL COMMENT '实际纬向格距（度）',
    `grid_data`   LONGTEXT               DEFAULT NULL COMMENT '要素值 JSON 数组（行优先，缺测 null）',
    `min_value`   DECIMAL(10,3)          DEFAULT NULL COMMENT '场次最小值',
    `max_value`   DECIMAL(10,3)          DEFAULT NULL COMMENT '场次最大值',
    `avg_value`   DECIMAL(10,3)          DEFAULT NULL COMMENT '场次平均值',
    `valid_count` INT                    DEFAULT NULL COMMENT '有效格点数',
    `create_time` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_var_issue_valid` (`variable`, `issue_time`, `valid_time`),
    KEY `idx_issue` (`issue_time`),
    KEY `idx_valid` (`valid_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '格点预报（网格预报数据）';
