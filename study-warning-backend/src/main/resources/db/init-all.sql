-- ============================================================
-- MySQL 初始化总脚本 —— 本项目所有 MySQL SQL 的唯一入口
-- 目标库：MySQL 5.7 / 8.4（均兼容）
--
-- 由四份脚本合并而来（内容完全一致，拆分版保留在 db/ 下）：
--   第 1 部分  schema.sql                     建库 + 建表（含多要素色卡配置）+ 网格数据源预置
--   第 2 部分  init-shijiazhuang.sql          22 个采集点位（8 区 + 11 县 + 3 县级市，含省直管辛集市）
--   第 3 部分  cleanup-non-hourly-current.sql 清掉历史非整点实况档（新库上是空操作）
--   第 4 部分  migrate-grid-time-to-beijing.sql 网格台账时间 UTC → 北京时间（一次性，带标记）
--
-- 执行：
--   mysql -uroot -p123456 --default-character-set=utf8mb4 < db/init-all.sql
--   容器内：
--   docker exec -i study-mysql mysql -uroot -p123456 --default-character-set=utf8mb4 < db/init-all.sql
--
-- 幂等：建表 IF NOT EXISTS、预置 INSERT IGNORE、点位 ON DUPLICATE KEY UPDATE、
--       清理按条件 DELETE、迁移靠 schema_migration 打标记，整套可以反复执行。
-- ============================================================

-- ============================================================
-- 第 1 部分：建库 + 建表 + 网格数据源预置（原 db/schema.sql）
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
-- 多要素色卡配置（地图着色分级，一个要素一行）
-- config_json 为 version 2 结构，stops.value 直接使用实际要素值（℃ / % / km/h ...）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `weather_color_scale` (
    `element`     VARCHAR(32)  NOT NULL COMMENT '要素标识：temperature/apparentTemp/humidity/windSpeed/pressure/precipitation/precipProb',
    `config_json` LONGTEXT     NOT NULL COMMENT 'version 2 色卡配置 JSON，stops.value 为实际要素值',
    `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`element`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '地图着色色卡配置';

-- 初始要素默认色卡（与后端 ColorScaleService / 前端 config/elements.js 的默认值保持一致）
INSERT IGNORE INTO `weather_color_scale` (`element`, `config_json`) VALUES
('temperature', '{"version":2,"mode":"fixed","stops":[{"value":-20,"color":"#1e3a8a"},{"value":-10,"color":"#2563eb"},{"value":0,"color":"#0e9aa7"},{"value":10,"color":"#2fa05f"},{"value":20,"color":"#fbbf24"},{"value":30,"color":"#fb923c"},{"value":40,"color":"#dc2626"}],"interpolation":"linear","noDataColor":"#5b7a92"}'),
('apparentTemp', '{"version":2,"mode":"fixed","stops":[{"value":-25,"color":"#1e3a8a"},{"value":-15,"color":"#2563eb"},{"value":-5,"color":"#0e9aa7"},{"value":5,"color":"#2fa05f"},{"value":15,"color":"#fbbf24"},{"value":25,"color":"#fb923c"},{"value":35,"color":"#dc2626"}],"interpolation":"linear","noDataColor":"#5b7a92"}'),
('humidity', '{"version":2,"mode":"fixed","stops":[{"value":0,"color":"#8c6d46"},{"value":20,"color":"#b59a6b"},{"value":40,"color":"#c9c77a"},{"value":60,"color":"#7cc576"},{"value":80,"color":"#2fa05f"},{"value":100,"color":"#0e7a5f"}],"interpolation":"linear","noDataColor":"#5b7a92"}'),
('windSpeed', '{"version":2,"mode":"fixed","stops":[{"value":0,"color":"#2fa05f"},{"value":5,"color":"#9bd03c"},{"value":10,"color":"#fbbf24"},{"value":20,"color":"#fb923c"},{"value":30,"color":"#dc2626"},{"value":50,"color":"#7f1d1d"}],"interpolation":"linear","noDataColor":"#5b7a92"}'),
('pressure', '{"version":2,"mode":"fixed","stops":[{"value":950,"color":"#1e3a8a"},{"value":980,"color":"#2563eb"},{"value":1000,"color":"#0e9aa7"},{"value":1010,"color":"#e2e8f0"},{"value":1020,"color":"#fbbf24"},{"value":1030,"color":"#fb923c"},{"value":1050,"color":"#dc2626"}],"interpolation":"linear","noDataColor":"#5b7a92"}'),
('precipitation', '{"version":2,"mode":"fixed","stops":[{"value":0,"color":"#1e5aa8"},{"value":5,"color":"#0e9aa7"},{"value":10,"color":"#2fa05f"},{"value":25,"color":"#fbbf24"},{"value":50,"color":"#fb923c"},{"value":100,"color":"#dc2626"}],"interpolation":"linear","noDataColor":"#5b7a92"}'),
('precipProb', '{"version":2,"mode":"fixed","stops":[{"value":0,"color":"#1e5aa8"},{"value":20,"color":"#0e9aa7"},{"value":40,"color":"#7ee0c8"},{"value":60,"color":"#fbbf24"},{"value":80,"color":"#fb923c"},{"value":100,"color":"#dc2626"}],"interpolation":"linear","noDataColor":"#5b7a92"}');


-- ------------------------------------------------------------
-- 格点场（网格数据）已下线
-- ------------------------------------------------------------
-- 原先两张表 weather_grid / weather_grid_forecast 承载 Open-Meteo 多点采集的 40×28 格点场，
-- 对应任务 GridSyncTask / ForecastGridSyncTask 与接口 /api/weather/grid*，现已整体移除。
-- 网格数据后续改为下载 ECMWF 网格文件（GRIB）后本地解析，届时按新结构建表。
--
-- 线上若已建过这两张表、需要一并清理，可手工执行：
--   DROP TABLE IF EXISTS `weather_grid_forecast`;
--   DROP TABLE IF EXISTS `weather_grid`;


-- ============================================================
-- 网格文件（GRIB2）下载
-- 两张表分立：
--   1) weather_grid_source  数据源 + 抓取配置（地址/要素/步长/调度），接新源只加一行
--   2) weather_grid_file    合并后的网格文件台账（同一源同一起报 = 一条记录 = 一个文件）
-- 时间口径：init_time / start_time / finish_time 均存**北京时间**（UTC+8），
--           create_time / update_time 同样由库按 +08 生成；
--           ECMWF 的原始时次（00/06/12/18z）与 URL 时间戳仍是 UTC，
--           换算集中在代码 util/GridTimes，库里的 +8h 由迁移段（第 4 部分）一次性修正。
-- ============================================================

-- ------------------------------------------------------------
-- 网格数据源配置
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `weather_grid_source` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `source_code`    VARCHAR(64)  NOT NULL COMMENT '源编码，唯一，如 ECMWF_IFS_OPER_0P25',
    `source_name`    VARCHAR(128) NOT NULL COMMENT '源名称，如 ECMWF IFS 确定性 0.25°',
    `source_type`    VARCHAR(32)  NOT NULL DEFAULT 'ECMWF_OPEN_DATA' COMMENT '源类型：ECMWF_OPEN_DATA / 后续其他厂商',
    `enabled`        TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用，0 停用',
    `base_url`       VARCHAR(255) NOT NULL COMMENT '根地址，如 https://data.ecmwf.int/forecasts',
    `model`          VARCHAR(32)  NOT NULL DEFAULT 'ifs' COMMENT '模式：ifs / aifs-single / aifs-ens',
    `resolution`     VARCHAR(16)  NOT NULL DEFAULT '0p25' COMMENT '分辨率：0p25 / 0p1',
    `stream`         VARCHAR(16)  NOT NULL DEFAULT 'oper' COMMENT '预报流：oper / wave / enfo / waef',
    `data_type`      VARCHAR(16)  NOT NULL DEFAULT 'fc' COMMENT '产品类型：fc / ef / ep / pf',
    `level_files`    VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '仅分层分辨率：空=单文件；sfc / pl / sfc,pl（0p1 用）',
    `init_hours`     VARCHAR(32)  NOT NULL DEFAULT '0,6,12,18' COMMENT '起报时次（UTC），逗号分隔',
    `steps_spec`     VARCHAR(255) NOT NULL DEFAULT '*:0-144/3,150-360/6;6:0-90/3;18:0-90/3'
                     COMMENT '步长公式：时次:区间/间隔，* 为默认；如 *:0-144/3,150-360/6;6:0-90/3',
    `param_codes`    VARCHAR(512)          DEFAULT NULL COMMENT '要合并的要素，逗号分隔；空或 * = 该文件全部要素',
    `merge_mode`     VARCHAR(16)  NOT NULL DEFAULT 'GRIB_CONCAT' COMMENT '合并方式：GRIB_CONCAT（GRIB2 消息顺序拼接）',
    `storage_dir`    VARCHAR(128)          DEFAULT NULL COMMENT '落盘子目录；空则用 source_code',
    `poll_cron`      VARCHAR(64)  NOT NULL DEFAULT '0 30 5,11,17,23 * * ?'
                     COMMENT '调度 cron（按下面 zone 解释）：起报后探活并下载',
    `zone`           VARCHAR(64)  NOT NULL DEFAULT 'Asia/Shanghai' COMMENT 'cron 时区',
    `retention_days` INT          NOT NULL DEFAULT 3 COMMENT '保留天数：超期删除文件与记录；0 = 不清理',
    `lookback_hours` INT          NOT NULL DEFAULT 48 COMMENT '向前回溯多少小时找最近一次完整起报',
    `priority`       INT          NOT NULL DEFAULT 0 COMMENT '优先级，大者先跑',
    `remark`         VARCHAR(255)          DEFAULT NULL COMMENT '备注',
    `create_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_source_code` (`source_code`),
    KEY `idx_enabled_priority` (`enabled`, `priority`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '网格数据源配置表';

-- ------------------------------------------------------------
-- 网格文件台账（同一源 + 同一起报时间 = 一条记录 = 一个合并文件）
-- 同一起报的不同预报时效、不同要素在落盘前就拼成一个 GRIB2，
-- 所以这里一行对应一个文件，而不是一行对应一个时效。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `weather_grid_file` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `source_id`   BIGINT       NOT NULL COMMENT '数据源 id（weather_grid_source.id）',
    `source_code` VARCHAR(64)  NOT NULL COMMENT '数据源编码快照',
    `source_name` VARCHAR(128)          DEFAULT NULL COMMENT '数据源名称快照',
    `model`       VARCHAR(32)           DEFAULT NULL COMMENT '模式快照',
    `resolution`  VARCHAR(16)           DEFAULT NULL COMMENT '分辨率快照',
    `stream`      VARCHAR(16)           DEFAULT NULL COMMENT '预报流快照',
    `data_type`   VARCHAR(16)           DEFAULT NULL COMMENT '产品类型快照',
    `init_time`   DATETIME     NOT NULL COMMENT '起报时间（北京时间，= ECMWF 时次 + 8h）',
    `first_step`  INT                   DEFAULT NULL COMMENT '最小预报时效（小时）',
    `last_step`   INT                   DEFAULT NULL COMMENT '最大预报时效（小时）',
    `step_count`  INT                   DEFAULT NULL COMMENT '合并进来的预报时效个数',
    `step_spec`   VARCHAR(255)          DEFAULT NULL COMMENT '本次合并使用的步长公式快照',
    `param_codes` VARCHAR(512)          DEFAULT NULL COMMENT '本次合并的要素集合；ALL 表示全量',
    `field_count` INT                   DEFAULT NULL COMMENT '合并后的 GRIB 场数',
    `file_name`   VARCHAR(255)          DEFAULT NULL COMMENT '文件名',
    `file_path`   VARCHAR(512)          DEFAULT NULL COMMENT '落盘路径',
    `file_size`   BIGINT                DEFAULT NULL COMMENT '文件字节数',
    `checksum`    VARCHAR(64)           DEFAULT NULL COMMENT 'SHA-256',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / DOWNLOADING / READY / FAILED',
    `error_msg`   VARCHAR(1000)         DEFAULT NULL COMMENT '失败原因',
    `start_time`  DATETIME              DEFAULT NULL COMMENT '本轮开始时间（北京时间）',
    `finish_time` DATETIME              DEFAULT NULL COMMENT '本轮结束时间（北京时间）',
    `cost_ms`     BIGINT                DEFAULT NULL COMMENT '本轮耗时毫秒',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_source_init` (`source_id`, `init_time`),
    KEY `idx_init_time` (`init_time`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '网格文件台账（同起报多时效多要素合并为一个文件）';

-- ------------------------------------------------------------
-- 预置数据源：ECMWF IFS 确定性 0.25°（预警常用要素子集）
--   要全量要素：update weather_grid_source set param_codes = null where source_code = 'ECMWF_IFS_OPER_0P25';
--   要 0.1°   ：update ... set resolution = '0p1', level_files = 'sfc,pl', param_codes = null;
--   要集合概率：再插一行，stream='enfo', data_type='ep',
--              steps_spec='*:240'（ECMWF 概率产品文件名里时效固定为 240/360）
-- ------------------------------------------------------------
INSERT IGNORE INTO `weather_grid_source`
(`source_code`, `source_name`, `source_type`, `enabled`, `base_url`, `model`, `resolution`, `stream`, `data_type`,
 `level_files`, `init_hours`, `steps_spec`, `param_codes`, `merge_mode`, `storage_dir`, `poll_cron`, `zone`,
 `retention_days`, `lookback_hours`, `priority`, `remark`)
VALUES
('ECMWF_IFS_OPER_0P25', 'ECMWF IFS 确定性 0.25°', 'ECMWF_OPEN_DATA', 1,
 'https://data.ecmwf.int/forecasts', 'ifs', '0p25', 'oper', 'fc',
 '', '0,6,12,18', '*:0-144/3,150-360/6;6:0-90/3;18:0-90/3',
 '2t,2d,mn2t6,mx2t6,tp,tprate,10u,10v,10fg6,msl,mucape,ptype,tcc,sf',
 'GRIB_CONCAT', NULL, '0 30 5,11,17,23 * * ?', 'Asia/Shanghai',
 3, 48, 100, '预警常用要素子集；param_codes 置空即全量 193 场/步');

-- ============================================================
-- 第 2 部分：采集点位 22 个（原 db/init-shijiazhuang.sql）
-- 辛集市 130181 为河北省直管县级市，行政区划代码仍列在 130100 下，
-- 与前端 DataV 的 22 个区县边界一一对应。
-- ============================================================
-- 初始化采集点位：石家庄市下辖区县（最小到县级）
-- 覆盖 8 个市辖区 + 11 个县 + 3 个县级市，共 22 个点位
-- 说明：辛集市(130181) 自 2013 年起为河北省直管县级市，行政上不由石家庄市直接管辖；
--       但统计用区划代码仍列在 130100 下，DataV 130100_full 的边界也把它算进石家庄，
--       为与前端 22 个区县边界保持一致，这里一并作为采集点位（排在最后，sort_no 220）。
-- 坐标来源：阿里 DataV 行政区划 GeoJSON（https://geo.datav.aliyun.com/areas_v3/bound/130100_full.json）
--          center 字段即区县政府驻地中心点，坐标系 WGS84
-- 幂等：可重复执行，已存在的 code 会更新名称/坐标
-- ============================================================

-- 清掉旧的 4 个城市 + 北协神点位数据（点位已改为石家庄区县）
DELETE FROM `weather_current` WHERE `location_code` IN ('BJ', 'SH', 'GZ', 'CD', 'BXS');
DELETE FROM `weather_daily`   WHERE `location_code` IN ('BJ', 'SH', 'GZ', 'CD', 'BXS');

INSERT INTO `weather_location`
    (`code`, `name`, `province`, `city`, `latitude`, `longitude`, `timezone`, `enabled`, `sort_no`)
VALUES
    -- 市辖区（8）
    ('130102', '长安区',   '河北省', '石家庄市', 38.047501, 114.548151, 'Asia/Shanghai', 1, 10),
    ('130104', '桥西区',   '河北省', '石家庄市', 38.028383, 114.462931, 'Asia/Shanghai', 1, 20),
    ('130105', '新华区',   '河北省', '石家庄市', 38.067142, 114.465974, 'Asia/Shanghai', 1, 30),
    ('130107', '井陉矿区', '河北省', '石家庄市', 38.069748, 114.058178, 'Asia/Shanghai', 1, 40),
    ('130108', '裕华区',   '河北省', '石家庄市', 38.027696, 114.533257, 'Asia/Shanghai', 1, 50),
    ('130109', '藁城区',   '河北省', '石家庄市', 38.033767, 114.849647, 'Asia/Shanghai', 1, 60),
    ('130110', '鹿泉区',   '河北省', '石家庄市', 38.093994, 114.321023, 'Asia/Shanghai', 1, 70),
    ('130111', '栾城区',   '河北省', '石家庄市', 37.886911, 114.654281, 'Asia/Shanghai', 1, 80),
    -- 县（11）
    ('130121', '井陉县',   '河北省', '石家庄市', 38.033614, 114.144488, 'Asia/Shanghai', 1, 90),
    ('130123', '正定县',   '河北省', '石家庄市', 38.147835, 114.569887, 'Asia/Shanghai', 1, 100),
    ('130125', '行唐县',   '河北省', '石家庄市', 38.437422, 114.552734, 'Asia/Shanghai', 1, 110),
    ('130126', '灵寿县',   '河北省', '石家庄市', 38.306546, 114.379460, 'Asia/Shanghai', 1, 120),
    ('130127', '高邑县',   '河北省', '石家庄市', 37.605714, 114.610699, 'Asia/Shanghai', 1, 130),
    ('130128', '深泽县',   '河北省', '石家庄市', 38.184540, 115.200207, 'Asia/Shanghai', 1, 140),
    ('130129', '赞皇县',   '河北省', '石家庄市', 37.660199, 114.387756, 'Asia/Shanghai', 1, 150),
    ('130130', '无极县',   '河北省', '石家庄市', 38.176376, 114.977845, 'Asia/Shanghai', 1, 160),
    ('130131', '平山县',   '河北省', '石家庄市', 38.259311, 114.184144, 'Asia/Shanghai', 1, 170),
    ('130132', '元氏县',   '河北省', '石家庄市', 37.762514, 114.526180, 'Asia/Shanghai', 1, 180),
    ('130133', '赵县',     '河北省', '石家庄市', 37.754341, 114.775362, 'Asia/Shanghai', 1, 190),
    -- 县级市（3，最后一个是省直管辛集市）
    ('130183', '晋州市',   '河北省', '石家庄市', 38.027478, 115.044886, 'Asia/Shanghai', 1, 200),
    ('130184', '新乐市',   '河北省', '石家庄市', 38.344768, 114.685780, 'Asia/Shanghai', 1, 210),
    ('130181', '辛集市',   '河北省', '石家庄市', 37.929040, 115.217450, 'Asia/Shanghai', 1, 220)
ON DUPLICATE KEY UPDATE
    `name`      = VALUES(`name`),
    `province`  = VALUES(`province`),
    `city`      = VALUES(`city`),
    `latitude`  = VALUES(`latitude`),
    `longitude` = VALUES(`longitude`),
    `timezone`  = VALUES(`timezone`),
    `enabled`   = VALUES(`enabled`),
    `sort_no`   = VALUES(`sort_no`);

-- ============================================================
-- 第 3 部分：清理历史非整点实况档（原 db/cleanup-non-hourly-current.sql）
-- 实况已改为整点抓取，这段只对改造前按 15 分钟抓过的库有实际删除量。
-- ============================================================
-- 清理非整点实况档
-- 实况抓取已改为「只取整点」（cron 0 0 * * * ?）。历史上按 15 分钟抓进
-- weather_current 的非整点行会让前端时间轴混档（同一时刻既有 :00 也有 :15/:30/:45），
-- 需要执行一次把非整点档清掉，只保留整点。
--
-- 幂等：可重复执行；清理后唯一键 uk_loc_time(location_code, data_time) 不受影响。
-- 只清实况，不动 weather_daily（预报按日期一档，没有分钟概念）。
-- ============================================================

-- 先看要删多少行
SELECT COUNT(*) AS non_hourly_rows
FROM `weather_current`
WHERE MINUTE(`data_time`) <> 0 OR SECOND(`data_time`) <> 0;

-- 确认后再执行删除
DELETE FROM `weather_current`
WHERE MINUTE(`data_time`) <> 0 OR SECOND(`data_time`) <> 0;

-- ============================================================
-- 第 4 部分：迁移 —— 网格台账时间口径由 UTC 改为北京时间（原 db/migrate-grid-time-to-beijing.sql）
--
-- 背景：weather_grid_file 最初把 init_time / start_time / finish_time 存成 UTC，
--       台账看起来比日志和 create_time 早 8 小时，容易误读。
--       现统一改为北京时间（= ECMWF 时次 + 8h）；URL 拼装与探活仍按 UTC 计算，
--       换算集中在代码的 GridTimes 里。
--
-- 幂等：靠 schema_migration 标记，整套脚本反复执行只会在第一次真正 UPDATE。
--       新库上本段是空操作（表里没有历史行）。
-- ============================================================

CREATE TABLE IF NOT EXISTS `schema_migration` (
    `version`      VARCHAR(64) NOT NULL COMMENT '迁移标识',
    `applied_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '执行时间',
    PRIMARY KEY (`version`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '一次性数据迁移记录';

SET @migrated := (SELECT COUNT(*) FROM `schema_migration`
                   WHERE `version` = '20261217-grid-time-to-bj');

SET @sql := IF(@migrated = 0,
    'UPDATE `weather_grid_file`
        SET `init_time`   = DATE_ADD(`init_time`,   INTERVAL 8 HOUR),
            `start_time`  = DATE_ADD(`start_time`,  INTERVAL 8 HOUR),
            `finish_time` = DATE_ADD(`finish_time`, INTERVAL 8 HOUR)',
    'DO 0');

PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

INSERT IGNORE INTO `schema_migration` (`version`) VALUES ('20261217-grid-time-to-bj');
