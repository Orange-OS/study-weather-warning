-- ============================================================
-- 第 4 部分：迁移 —— 网格台账时间口径由 UTC 改为北京时间
--
-- 背景：weather_grid_file 最初把 init_time / start_time / finish_time 存成 UTC，
--       台账看起来比日志和 create_time 早 8 小时，容易误读。
--       现统一改为北京时间（= ECMWF 时次 + 8h）；URL 拼装与探活仍按 UTC 计算，
--       换算集中在代码的 GridTimes 里。
--
-- 幂等：靠 schema_migration 标记，整套脚本反复执行只会在第一次真正 UPDATE。
--       新库上本段是空操作（表里没有历史行）。
-- ============================================================

-- ------------------------------------------------------------
-- 一次性迁移记录表
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `schema_migration` (
    `version`      VARCHAR(64) NOT NULL COMMENT '迁移标识',
    `applied_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '执行时间',
    PRIMARY KEY (`version`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '一次性数据迁移记录';

-- ------------------------------------------------------------
-- 迁移 20261217-grid-time-to-bj：已有台账时间 +8 小时
-- ------------------------------------------------------------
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
