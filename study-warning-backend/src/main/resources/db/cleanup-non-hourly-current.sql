-- 本文件已合并进 db/init-all.sql（MySQL 全部 SQL 的唯一入口），此处保留按用途拆分的版本。
-- ============================================================
-- 清理非整点实况档
-- 实况抓取已改为「只取整点」（cron 0 0 * * * ?）。历史上按 15 分钟抓进
-- weather_current 的非整点行会让前端时间轴混档（同一时刻既有 :00 也有 :15/:30/:45），
-- 需要执行一次把非整点档清掉，只保留整点。
--
-- 幂等：可重复执行；清理后唯一键 uk_loc_time(location_code, data_time) 不受影响。
-- 只清实况，不动 weather_daily（预报按日期一档，没有分钟概念）。
-- ============================================================

USE `weather_warning`;

-- 先看要删多少行
SELECT COUNT(*) AS non_hourly_rows
FROM `weather_current`
WHERE MINUTE(`data_time`) <> 0 OR SECOND(`data_time`) <> 0;

-- 确认后再执行删除
DELETE FROM `weather_current`
WHERE MINUTE(`data_time`) <> 0 OR SECOND(`data_time`) <> 0;
