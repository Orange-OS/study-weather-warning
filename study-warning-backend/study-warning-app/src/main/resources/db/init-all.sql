-- ============================================================
-- MySQL 初始化总脚本 —— 本项目所有 MySQL SQL 的唯一入口
-- 目标库：MySQL 5.7 / 8.4（均兼容）
--
-- 由四份脚本合并而来（内容完全一致，拆分版保留在 db/ 下）：
--   第 1 部分  schema.sql                     建库 + 建表（含多要素色卡、登录与 RBAC、任务调度表）+ 网格数据源与初始管理员预置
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
-- 基础权限（登录 / 角色 / 菜单 / 权限）
-- 说明：
--   1) sys_menu 只管导航可见与页面准入；sys_permission 管按钮和 API。
--      一个角色需要分别绑定菜单与权限，两者不能互相替代。
--   2) 编码、页面 route_name 创建后不可改，展示字段可改。
--   3) 初始管理员 admin / Admin@123456 首次登录必须改密；
--      INSERT IGNORE 不会在重复执行时覆盖已修改的密码。
-- ============================================================

-- ------------------------------------------------------------
-- 用户账号
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_user` (
    `id`                   BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `username`             VARCHAR(64)  NOT NULL COMMENT '登录账号（创建后不可改）',
    `password_hash`        VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码摘要',
    `nickname`             VARCHAR(64)  NOT NULL COMMENT '显示名称',
    `enabled`              TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用，0 停用',
    `must_change_password` TINYINT      NOT NULL DEFAULT 1 COMMENT '是否必须修改密码：1 是，0 否',
    `last_login_at`        DATETIME              DEFAULT NULL COMMENT '最后登录时间',
    `create_time`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '系统用户';

-- ------------------------------------------------------------
-- 角色
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_role` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`        VARCHAR(64) NOT NULL COMMENT '角色编码，如 super_admin（创建后不可改）',
    `name`        VARCHAR(64) NOT NULL COMMENT '角色名称',
    `enabled`     TINYINT     NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用，0 停用',
    `sort_no`     INT         NOT NULL DEFAULT 0 COMMENT '排序号，越小越靠前',
    `create_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_code` (`code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '系统角色';

-- ------------------------------------------------------------
-- 菜单（目录或页面；页面必须映射到前端已有的静态路由）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_menu` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`        VARCHAR(100) NOT NULL COMMENT '菜单编码（创建后不可改）',
    `parent_id`   BIGINT                DEFAULT NULL COMMENT '父菜单 id，空为根节点',
    `scope`       VARCHAR(16)  NOT NULL COMMENT '所属布局：ADMIN / SCREEN',
    `name`        VARCHAR(64)  NOT NULL COMMENT '显示名称',
    `route_name`  VARCHAR(100)          DEFAULT NULL COMMENT '前端静态路由名，空表示目录',
    `icon`        VARCHAR(64)           DEFAULT NULL COMMENT '图标名',
    `sort_no`     INT          NOT NULL DEFAULT 0 COMMENT '排序号，越小越靠前',
    `enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用，0 停用',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_menu_code` (`code`),
    UNIQUE KEY `uk_menu_route` (`scope`, `route_name`),
    KEY `idx_menu_parent_sort` (`parent_id`, `sort_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '系统菜单';

-- ------------------------------------------------------------
-- 权限（按钮与 API 的稳定权限标识）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_permission` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`        VARCHAR(100) NOT NULL COMMENT '权限标识，如 system:user:create（创建后不可改）',
    `name`        VARCHAR(64)  NOT NULL COMMENT '权限名称',
    `module`      VARCHAR(64)  NOT NULL COMMENT '所属模块，用于分组展示',
    `description` VARCHAR(255)          DEFAULT NULL COMMENT '说明',
    `sort_no`     INT          NOT NULL DEFAULT 0 COMMENT '排序号，越小越靠前',
    `enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用，0 停用',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_permission_code` (`code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '系统权限';

-- ------------------------------------------------------------
-- 用户 - 角色
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_user_role` (
    `user_id` BIGINT NOT NULL COMMENT '用户 id',
    `role_id` BIGINT NOT NULL COMMENT '角色 id',
    PRIMARY KEY (`user_id`, `role_id`),
    KEY `idx_user_role_role` (`role_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '用户角色关系';

-- ------------------------------------------------------------
-- 角色 - 菜单
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_role_menu` (
    `role_id` BIGINT NOT NULL COMMENT '角色 id',
    `menu_id` BIGINT NOT NULL COMMENT '菜单 id',
    PRIMARY KEY (`role_id`, `menu_id`),
    KEY `idx_role_menu_menu` (`menu_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '角色菜单关系';

-- ------------------------------------------------------------
-- 角色 - 权限
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_role_permission` (
    `role_id`       BIGINT NOT NULL COMMENT '角色 id',
    `permission_id` BIGINT NOT NULL COMMENT '权限 id',
    PRIMARY KEY (`role_id`, `permission_id`),
    KEY `idx_role_permission_permission` (`permission_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '角色权限关系';

-- ------------------------------------------------------------
-- 预置角色与初始管理员
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_role` (`code`, `name`, `enabled`, `sort_no`)
VALUES ('super_admin', '超级管理员', 1, 0);

INSERT IGNORE INTO `sys_user`
(`username`, `password_hash`, `nickname`, `enabled`, `must_change_password`)
VALUES ('admin', '$2a$10$VFFx4q9Gw9wpirWknYeNxecWDRAaSMgk.ezQQw1WvXtgNs5yyURSK', '系统管理员', 1, 1);

INSERT IGNORE INTO `sys_user_role` (`user_id`, `role_id`)
SELECT u.`id`, r.`id`
FROM `sys_user` u
JOIN `sys_role` r ON r.`code` = 'super_admin'
WHERE u.`username` = 'admin';

-- ------------------------------------------------------------
-- 预置菜单：后台现有入口 + 用户/角色/菜单/权限管理 + 色卡管理 + 门户大屏入口
--   子菜单的 parent_id 通过父菜单编码查询，避免依赖自增 id。
-- ------------------------------------------------------------
-- 兼容旧版：原“系统菜单”下的色卡管理就地迁移为后台菜单，保留菜单 id 与角色菜单绑定。
UPDATE `sys_menu` old_menu
LEFT JOIN `sys_menu` existing ON existing.`code` = 'admin.color-scales'
SET old_menu.`code` = 'admin.color-scales',
    old_menu.`scope` = 'ADMIN',
    old_menu.`route_name` = 'admin-color-scales',
    old_menu.`sort_no` = 35
WHERE old_menu.`code` = 'system.color-scales'
  AND existing.`id` IS NULL;

INSERT IGNORE INTO `sys_menu`
(`code`, `parent_id`, `scope`, `name`, `route_name`, `icon`, `sort_no`, `enabled`)
VALUES
('admin.workbench', NULL, 'ADMIN', '工作台', 'admin-workbench', 'workbench', 10, 1),
('admin.operations', NULL, 'ADMIN', '业务管理', NULL, 'grid', 20, 1),
('admin.access', NULL, 'ADMIN', '访问控制', NULL, 'users', 30, 1),
('admin.color-scales', NULL, 'ADMIN', '色卡管理', 'admin-color-scales', 'database', 35, 1),
('admin.settings', NULL, 'ADMIN', '系统设置', 'admin-settings', 'settings', 40, 1),
('screen.monitor', NULL, 'SCREEN', '气象监测大屏', 'dashboard', 'monitor', 10, 1),
('screen.warning', NULL, 'SCREEN', '预警指挥大屏', NULL, 'alert-triangle', 20, 1),
('screen.service', NULL, 'SCREEN', '气象服务大屏', NULL, 'cloud-rain', 30, 1);

INSERT IGNORE INTO `sys_menu`
(`code`, `parent_id`, `scope`, `name`, `route_name`, `icon`, `sort_no`, `enabled`)
SELECT 'admin.stations', m.`id`, 'ADMIN', '站点管理', 'admin-stations', 'pin', 10, 1
FROM `sys_menu` m WHERE m.`code` = 'admin.operations';
INSERT IGNORE INTO `sys_menu`
(`code`, `parent_id`, `scope`, `name`, `route_name`, `icon`, `sort_no`, `enabled`)
SELECT 'admin.data', m.`id`, 'ADMIN', '数据管理', 'admin-data', 'database', 20, 1
FROM `sys_menu` m WHERE m.`code` = 'admin.operations';
INSERT IGNORE INTO `sys_menu`
(`code`, `parent_id`, `scope`, `name`, `route_name`, `icon`, `sort_no`, `enabled`)
SELECT 'admin.warnings', m.`id`, 'ADMIN', '预警发布', 'admin-warnings', 'alert-triangle', 30, 1
FROM `sys_menu` m WHERE m.`code` = 'admin.operations';
INSERT IGNORE INTO `sys_menu`
(`code`, `parent_id`, `scope`, `name`, `route_name`, `icon`, `sort_no`, `enabled`)
SELECT 'admin.tasks', m.`id`, 'ADMIN', '任务调度', 'admin-tasks', 'clock', 40, 1
FROM `sys_menu` m WHERE m.`code` = 'admin.operations';

INSERT IGNORE INTO `sys_menu`
(`code`, `parent_id`, `scope`, `name`, `route_name`, `icon`, `sort_no`, `enabled`)
SELECT 'admin.users', m.`id`, 'ADMIN', '用户管理', 'admin-users', 'users', 10, 1
FROM `sys_menu` m WHERE m.`code` = 'admin.access';
INSERT IGNORE INTO `sys_menu`
(`code`, `parent_id`, `scope`, `name`, `route_name`, `icon`, `sort_no`, `enabled`)
SELECT 'admin.roles', m.`id`, 'ADMIN', '角色管理', 'admin-roles', 'diamond', 20, 1
FROM `sys_menu` m WHERE m.`code` = 'admin.access';
INSERT IGNORE INTO `sys_menu`
(`code`, `parent_id`, `scope`, `name`, `route_name`, `icon`, `sort_no`, `enabled`)
SELECT 'admin.permissions', m.`id`, 'ADMIN', '权限管理', 'admin-permissions', 'lock', 30, 1
FROM `sys_menu` m WHERE m.`code` = 'admin.access';
INSERT IGNORE INTO `sys_menu`
(`code`, `parent_id`, `scope`, `name`, `route_name`, `icon`, `sort_no`, `enabled`)
SELECT 'admin.menus', m.`id`, 'ADMIN', '菜单管理', 'admin-menus', 'grid', 40, 1
FROM `sys_menu` m WHERE m.`code` = 'admin.access';

-- ------------------------------------------------------------
-- 预置权限：只登记当前代码实际检查的权限标识
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_permission`
(`code`, `name`, `module`, `description`, `sort_no`, `enabled`)
VALUES
('system:user:query', '查询用户', '用户管理', '查看用户列表与详情', 10, 1),
('system:user:create', '新增用户', '用户管理', '创建用户账号', 20, 1),
('system:user:update', '编辑用户', '用户管理', '修改昵称与启用状态', 30, 1),
('system:user:delete', '删除用户', '用户管理', '删除未受保护的用户账号', 40, 1),
('system:user:assign-role', '分配用户角色', '用户管理', '给用户授予或撤销角色', 50, 1),
('system:user:reset-password', '重置用户密码', '用户管理', '由管理员重置其他用户密码', 60, 1),
('system:role:query', '查询角色', '角色管理', '查看角色列表与授权详情', 10, 1),
('system:role:create', '新增角色', '角色管理', '创建角色', 20, 1),
('system:role:update', '编辑角色', '角色管理', '修改角色名称、排序与状态', 30, 1),
('system:role:delete', '删除角色', '角色管理', '删除未被用户使用的角色', 40, 1),
('system:role:assign', '角色授权', '角色管理', '给角色分配菜单与权限', 50, 1),
('system:menu:query', '查询菜单', '菜单管理', '查看菜单树', 10, 1),
('system:menu:create', '新增菜单', '菜单管理', '新增目录或页面菜单', 20, 1),
('system:menu:update', '编辑菜单', '菜单管理', '修改菜单展示属性与父级', 30, 1),
('system:menu:delete', '删除菜单', '菜单管理', '删除未被角色使用的菜单', 40, 1),
('system:permission:query', '查询权限', '权限管理', '查看权限定义', 10, 1),
('system:permission:create', '新增权限', '权限管理', '新增权限标识', 20, 1),
('system:permission:update', '编辑权限', '权限管理', '修改权限名称与说明', 30, 1),
('system:permission:delete', '删除权限', '权限管理', '删除未被角色使用的权限', 40, 1),
('weather:color-scale:update', '修改色卡', '色卡管理', '保存地图要素色卡配置', 10, 1),
('weather:station:query', '查询站点', '站点管理', '查看采集站点列表与运行状态', 10, 1),
('weather:station:create', '新增站点', '站点管理', '新增采集站点', 20, 1),
('weather:station:update', '编辑站点', '站点管理', '修改站点信息与启停状态', 30, 1);

-- ------------------------------------------------------------
-- 任务调度：系统任务配置 + 执行日志（网格下载任务复用 weather_grid_source）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_schedule_task` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `task_key`        VARCHAR(100) NOT NULL COMMENT '任务唯一标识，如 weather-current',
    `task_name`       VARCHAR(100) NOT NULL COMMENT '任务显示名称',
    `task_type`       VARCHAR(64)  NOT NULL COMMENT '任务类型：WEATHER_CURRENT / WEATHER_FORECAST',
    `description`     VARCHAR(255)          DEFAULT NULL COMMENT '任务说明',
    `cron_expression` VARCHAR(100) NOT NULL COMMENT 'cron 表达式',
    `zone`            VARCHAR(64)  NOT NULL DEFAULT 'Asia/Shanghai' COMMENT 'cron 时区',
    `enabled`         TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用：1 启用，0 停用',
    `params_json`     TEXT                  DEFAULT NULL COMMENT '运行参数 JSON',
    `last_run_at`     DATETIME              DEFAULT NULL COMMENT '最近执行时间',
    `last_status`     VARCHAR(16)           DEFAULT NULL COMMENT '最近执行状态',
    `last_message`    VARCHAR(1000)         DEFAULT NULL COMMENT '最近执行结果',
    `last_cost_ms`    BIGINT                DEFAULT NULL COMMENT '最近执行耗时（毫秒）',
    `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_schedule_task_key` (`task_key`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '定时任务配置';

CREATE TABLE IF NOT EXISTS `sys_schedule_task_log` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `task_key`     VARCHAR(100) NOT NULL COMMENT '任务唯一标识',
    `task_name`    VARCHAR(100) NOT NULL COMMENT '任务名称快照',
    `trigger_type` VARCHAR(16)  NOT NULL COMMENT '触发方式：SCHEDULE / MANUAL',
    `status`       VARCHAR(16)  NOT NULL COMMENT '执行状态：RUNNING / SUCCESS / FAILED / SKIPPED',
    `started_at`   DATETIME     NOT NULL COMMENT '开始时间',
    `finished_at`  DATETIME              DEFAULT NULL COMMENT '结束时间',
    `cost_ms`      BIGINT                DEFAULT NULL COMMENT '耗时（毫秒）',
    `message`      VARCHAR(1000)         DEFAULT NULL COMMENT '执行结果/异常信息',
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_schedule_log_task_started` (`task_key`, `started_at`),
    KEY `idx_schedule_log_started` (`started_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '定时任务执行日志';

CREATE TABLE IF NOT EXISTS `sys_schedule_task_log_line` (
    `id`        BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `log_id`    BIGINT      NOT NULL COMMENT '所属执行日志 id（sys_schedule_task_log.id）',
    `line_no`   INT         NOT NULL COMMENT '本次执行内序号',
    `logged_at` DATETIME    NOT NULL COMMENT '日志时间',
    `level`     VARCHAR(16)          DEFAULT NULL COMMENT '日志级别',
    `logger`    VARCHAR(255)         DEFAULT NULL COMMENT 'logger 名称',
    `message`   LONGTEXT             COMMENT '日志内容（异常时含堆栈）',
    PRIMARY KEY (`id`),
    KEY `idx_schedule_log_line_log` (`log_id`, `line_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '定时任务执行日志明细';

INSERT IGNORE INTO `sys_schedule_task`
(`task_key`, `task_name`, `task_type`, `description`, `cron_expression`, `zone`, `enabled`, `params_json`)
VALUES
('weather-current', '实况同步', 'WEATHER_CURRENT', '按整点抓取全部启用点位的实况数据', '0 0 * * * ?', 'Asia/Shanghai', 1, '{}'),
('weather-forecast', '预报同步', 'WEATHER_FORECAST', '抓取未来逐日预报数据', '0 40 4,10,16,22 * * ?', 'Asia/Shanghai', 1, '{}');

INSERT IGNORE INTO `sys_permission`
(`code`, `name`, `module`, `description`, `sort_no`, `enabled`)
VALUES
('system:task:query', '查看任务调度', '任务调度', '查看定时任务列表与执行日志', 10, 1),
('system:task:update', '管理任务调度', '任务调度', '启用/停用任务，修改 cron 与运行参数', 20, 1),
('system:task:run', '立即执行任务', '任务调度', '手动触发一次定时任务', 30, 1);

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
