package com.example.weatherwarning.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.weatherwarning.client.EcmwfGridClient;
import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.entity.GridSource;
import com.example.weatherwarning.entity.WeatherGridFile;
import com.example.weatherwarning.mapper.GridSourceMapper;
import com.example.weatherwarning.mapper.WeatherGridFileMapper;
import com.example.weatherwarning.model.GridSyncResult;
import com.example.weatherwarning.model.MergeOutcome;
import com.example.weatherwarning.util.GridStepSpec;
import com.example.weatherwarning.util.GridTimes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 网格文件下载编排。
 *
 * <p>一轮做的事：</p>
 * <ol>
 *   <li>按 lookback_hours 回溯出候选起报时间（UTC，按 init_hours 过滤），从新到旧探活；</li>
 *   <li>「末时效索引已存在」的起报视为跑完；台账里已有同口径 READY 且文件还在的跳过，
 *       但继续往前找更早漏采的完整起报（补漏，最多 {@code max-inits-per-round} 个）；</li>
 *   <li>对每个待采起报落一行 DOWNLOADING，下载并把该起报所有时效、所有要素拼成一个 GRIB2；</li>
 *   <li>成功置 READY（路径/大小/场数/校验和），失败置 FAILED 留错误原因，下一轮自动重试；</li>
 *   <li>按 retention_days 清理过期文件与台账行。</li>
 * </ol>
 *
 * <p>同一数据源有并发保护：上一轮没跑完时本轮直接跳过，避免两个线程写同一个文件。</p>
 *
 * <p><b>时区口径</b>：候选起报、探活、URL 拼装、合并全部按 UTC 计算（ECMWF 原始时次）；
 * 台账的 {@code init_time} / {@code start_time} / {@code finish_time} 与日志统一写北京时间，
 * 换算集中放在 {@link GridTimes}，避免两套时区在代码里各写一遍。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GridDownloadService {

    private final GridProperties properties;
    private final GridSourceMapper sourceMapper;
    private final WeatherGridFileMapper gridFileMapper;
    private final EcmwfGridClient client;
    private final GribMerger merger;

    /** 每个数据源一把开关，防止自身重入 */
    private final Map<Long, AtomicBoolean> running = new ConcurrentHashMap<>();

    /**
     * 跑一轮全部启用的数据源（按优先级降序）。用于启动自检与手工触发。
     */
    public List<GridSyncResult> syncAll() {
        List<GridSource> sources;
        try {
            sources = sourceMapper.selectList(new QueryWrapper<GridSource>()
                    .eq("enabled", 1)
                    .orderByDesc("priority")
                    .orderByAsc("id"));
        } catch (Exception e) {
            log.error("读取 weather_grid_source 失败：{}", e.getMessage(), e);
            return Collections.emptyList();
        }
        if (sources.isEmpty()) {
            log.warn("无启用的网格数据源，本轮跳过");
            return Collections.emptyList();
        }
        List<GridSyncResult> results = new ArrayList<>();
        for (GridSource source : sources) {
            results.add(syncSource(source));
        }
        return results;
    }

    /**
     * 按 id 跑一个数据源（调度器入口）。
     */
    public GridSyncResult syncSourceById(Long sourceId) {
        GridSource source = sourceMapper.selectById(sourceId);
        if (source == null) {
            log.warn("网格数据源不存在：id={}", sourceId);
            GridSyncResult result = new GridSyncResult("UNKNOWN");
            result.setMessage("数据源不存在");
            return result;
        }
        if (!source.isActive()) {
            GridSyncResult result = new GridSyncResult(source.getSourceCode());
            result.setMessage("数据源已停用");
            return result;
        }
        return syncSource(source);
    }

    /**
     * 跑一个数据源一轮。
     */
    public GridSyncResult syncSource(GridSource source) {
        GridSyncResult result = new GridSyncResult(source.getSourceCode());
        AtomicBoolean lock = running.computeIfAbsent(source.getId(), key -> new AtomicBoolean(false));
        if (!lock.compareAndSet(false, true)) {
            result.setMessage("上一轮仍在执行，本轮跳过");
            log.warn("[{}] 上一轮仍在执行，本轮跳过", source.getSourceCode());
            return result;
        }
        long start = System.currentTimeMillis();
        try {
            doSync(source, result);
            cleanup(source);
        } catch (Exception e) {
            result.setMessage("异常：" + e.getMessage());
            log.error("[{}] 网格下载异常", source.getSourceCode(), e);
        } finally {
            result.setCostMs(System.currentTimeMillis() - start);
            lock.set(false);
        }
        return result;
    }

    private void doSync(GridSource source, GridSyncResult result) {
        String paramText = paramText(source);
        InitPlan plan = planInits(source, nowUtc(), paramText);
        if (plan.pending.isEmpty()) {
            result.setSkipped(true);
            if (plan.readySkipped > 0) {
                result.setMessage("近 " + lookback(source) + " 小时内可用的完整起报均已就绪（跳过 "
                        + plan.readySkipped + " 个）");
            } else {
                result.setMessage("近 " + lookback(source) + " 小时内暂无可用的完整起报（上游未发布或未跑完）");
            }
            log.info("[{}] {}", source.getSourceCode(), result.getMessage());
            return;
        }

        int success = 0;
        int failed = 0;
        long bytes = 0;
        int fields = 0;
        String firstError = null;
        // 结果里的起报时间取本轮最新尝试的一个，即使全部失败也能从日志定位到档位
        result.setInitTime(GridTimes.toBj(plan.pending.get(0)));
        for (LocalDateTime target : plan.pending) {
            FetchOutcome outcome = fetchOne(source, target, paramText);
            if (outcome.ready) {
                if (success == 0) {
                    result.setStepCount(outcome.stepCount);
                }
                success++;
                bytes += outcome.bytes;
                fields += outcome.fieldCount;
            } else {
                failed++;
                if (firstError == null) {
                    firstError = outcome.error;
                }
            }
        }
        result.setReady(success > 0);
        result.setBytes(bytes);
        result.setFieldCount(fields);
        StringBuilder message = new StringBuilder("本轮补采 ").append(plan.pending.size())
                .append(" 个起报：成功 ").append(success).append("，失败 ").append(failed);
        if (plan.readySkipped > 0) {
            message.append("；另跳过 ").append(plan.readySkipped).append(" 个已就绪起报");
        }
        if (firstError != null) {
            message.append("；首个失败：").append(firstError);
        }
        result.setMessage(message.toString());
        log.info("[{}] {}", source.getSourceCode(), result.getMessage());
    }

    /**
     * 规划本轮要采的起报。
     *
     * <p>从新到旧遍历 {@code lookback_hours} 内的候选时次：台账已有同口径 READY 文件的直接跳过，
     * 但<b>继续往前看</b>，把更早漏采的完整起报补上；末时效索引还没出现的时次视为上游未跑完，
     * 同样继续往前找已完整的。最多取 {@code max-inits-per-round} 个，避免一轮补采太多文件。</p>
     *
     * <p>典型的漏采场景：ECMWF 00z 的 360h 索引要到北京 17:30 之后才发布，如果轮询点正好在
     * 17:30，上一版「只取最新一个完整起报」的逻辑会在下一轮被更新的 06z 挡住，00z 永远轮不到；
     * 现在会在 23:30 那轮把 00z 和 06z 一起补上。</p>
     */
    InitPlan planInits(GridSource source, LocalDateTime nowUtc, String paramText) {
        InitPlan plan = new InitPlan();
        int limit = Math.max(1, properties.getMaxInitsPerRound());
        for (LocalDateTime candidate : GridTimes.candidatesUtc(nowUtc, source.initHourSet(), lookback(source))) {
            WeatherGridFile existing = gridFileMapper.selectBySourceAndInit(
                    source.getId(), GridTimes.toBj(candidate));
            if (isUpToDate(existing, source, paramText)) {
                plan.readySkipped++;
                continue;
            }
            if (plan.pending.size() >= limit) {
                break;
            }
            if (probeComplete(source, candidate)) {
                plan.pending.add(candidate);
            }
        }
        return plan;
    }

    /**
     * 当前 UTC 时间，抽成方法便于测试固定时间。
     */
    LocalDateTime nowUtc() {
        return GridTimes.nowUtc();
    }

    /**
     * 台账行是否已经是「同口径、文件还在」的 READY：是则可以跳过下载。
     */
    private boolean isUpToDate(WeatherGridFile existing, GridSource source, String paramText) {
        return existing != null
                && WeatherGridFile.STATUS_READY.equals(existing.getStatus())
                && fileExists(existing.getFilePath())
                && sameConfig(existing, source, paramText);
    }

    /**
     * 下载并合并一个起报。成功/失败都写台账，返回值供本轮聚合。
     */
    private FetchOutcome fetchOne(GridSource source, LocalDateTime target, String paramText) {
        // 台账统一存北京时间；URL 拼装与探活仍按 UTC 计算
        LocalDateTime initBj = GridTimes.toBj(target);
        List<Integer> steps;
        try {
            steps = GridStepSpec.stepsFor(source.getStepsSpec(), target.getHour());
        } catch (IllegalArgumentException e) {
            log.error("[{}] 步长公式非法：{} -> {}", source.getSourceCode(), source.getStepsSpec(), e.getMessage());
            return FetchOutcome.failed("步长公式非法：" + e.getMessage());
        }
        if (steps.isEmpty()) {
            log.error("[{}] 步长公式解析结果为空：{}", source.getSourceCode(), source.getStepsSpec());
            return FetchOutcome.failed("步长公式解析结果为空");
        }

        WeatherGridFile existing = gridFileMapper.selectBySourceAndInit(source.getId(), initBj);
        if (existing != null && WeatherGridFile.STATUS_READY.equals(existing.getStatus())) {
            log.info("[{}] 起报 {} 已有 READY 台账但文件缺失或口径变化（步长/要素/分辨率），重新采",
                    source.getSourceCode(), GridTimes.describe(target));
        }

        WeatherGridFile row = existing != null ? existing : new WeatherGridFile();
        fillIdentity(row, source);
        row.setInitTime(initBj);
        row.setFirstStep(steps.get(0));
        row.setLastStep(steps.get(steps.size() - 1));
        row.setStepCount(steps.size());
        row.setStepSpec(source.getStepsSpec());
        row.setParamCodes(paramText);
        row.setStatus(WeatherGridFile.STATUS_DOWNLOADING);
        row.setErrorMsg(null);
        row.setStartTime(GridTimes.nowBj());
        // 重试时把上一轮的文件信息清空，避免失败行里残留旧的路径/大小造成误读
        row.setFileName(null);
        row.setFilePath(null);
        row.setFileSize(null);
        row.setFieldCount(null);
        row.setChecksum(null);
        row.setFinishTime(null);
        row.setCostMs(null);
        gridFileMapper.upsert(row);
        log.info("[{}] 起报 {} 开始下载合并：{} 个时效（{}h ~ {}h），要素 {}",
                source.getSourceCode(), GridTimes.describe(target), steps.size(),
                steps.get(0), steps.get(steps.size() - 1),
                row.getParamCodes());

        try {
            MergeOutcome outcome = merger.merge(source, target, steps);
            row.setFileName(outcome.getFileName());
            row.setFilePath(outcome.getFilePath());
            row.setFileSize(outcome.getFileSize());
            row.setFieldCount(outcome.getFieldCount());
            row.setChecksum(outcome.getChecksum());
            row.setStatus(WeatherGridFile.STATUS_READY);
            row.setFinishTime(GridTimes.nowBj());
            row.setCostMs(elapsed(row.getStartTime()));
            gridFileMapper.upsert(row);

            log.info("[{}] 起报 {} 入库完成：{} 场 / {} 字节 / {} ms",
                    source.getSourceCode(), GridTimes.describe(target), outcome.getFieldCount(),
                    outcome.getFileSize(), row.getCostMs());
            return FetchOutcome.ready(steps.size(), outcome.getFieldCount(), outcome.getFileSize());
        } catch (Exception e) {
            row.setStatus(WeatherGridFile.STATUS_FAILED);
            row.setErrorMsg(truncate(e.getClass().getSimpleName() + ": " + e.getMessage(), 900));
            row.setFinishTime(GridTimes.nowBj());
            row.setCostMs(elapsed(row.getStartTime()));
            gridFileMapper.upsert(row);
            log.error("[{}] 起报 {} 下载合并失败", source.getSourceCode(), GridTimes.describe(target), e);
            return FetchOutcome.failed(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /**
     * 探活：该起报的最后几个时效文件（含各分层）都在，才算发布完整。
     */
    private boolean probeComplete(GridSource source, LocalDateTime init) {
        List<Integer> steps;
        try {
            steps = GridStepSpec.stepsFor(source.getStepsSpec(), init.getHour());
        } catch (IllegalArgumentException e) {
            log.error("[{}] 步长公式非法，跳过探活：{}", source.getSourceCode(), e.getMessage());
            return false;
        }
        if (steps.isEmpty()) {
            return false;
        }
        int last = steps.get(steps.size() - 1);
        for (String levelFile : source.levelFileList()) {
            String url = client.stepFileUrl(source, init, last, levelFile, true);
            if (!client.exists(url)) {
                log.debug("[{}] 起报 {} 未就绪：缺 {}h 文件",
                        source.getSourceCode(), GridTimes.describe(init), last);
                return false;
            }
        }
        return true;
    }

    /**
     * 按保留期清理文件与台账行。
     */
    private void cleanup(GridSource source) {
        int days = source.getRetentionDays() == null ? 0 : source.getRetentionDays();
        if (days <= 0) {
            return;
        }
        LocalDateTime before = GridTimes.nowBj().minusDays(days);
        List<WeatherGridFile> expired;
        try {
            expired = gridFileMapper.selectExpired(source.getId(), before);
        } catch (Exception e) {
            log.warn("[{}] 查询过期网格文件失败：{}", source.getSourceCode(), e.getMessage());
            return;
        }
        if (expired == null || expired.isEmpty()) {
            return;
        }
        int removed = 0;
        for (WeatherGridFile file : expired) {
            try {
                Path path = StringUtils.hasText(file.getFilePath()) ? Paths.get(file.getFilePath()) : null;
                if (path != null) {
                    Files.deleteIfExists(path);
                }
                gridFileMapper.deleteById(file.getId());
                removed++;
            } catch (Exception e) {
                log.warn("[{}] 清理起报 {} 失败：{}", source.getSourceCode(), file.getInitTime(), e.getMessage());
            }
        }
        if (removed > 0) {
            log.info("[{}] 清理过期网格文件 {} 个（起报早于 {}）", source.getSourceCode(), removed, before);
        }
    }

    private void fillIdentity(WeatherGridFile row, GridSource source) {
        row.setSourceId(source.getId());
        row.setSourceCode(source.getSourceCode());
        row.setSourceName(source.getSourceName());
        row.setModel(source.getModel());
        row.setResolution(source.getResolution());
        row.setStream(source.getStream());
        row.setDataType(source.getDataType());
    }

    /**
     * 台账里记录的要素口径：空配置统一记成 ALL，便于和改配置后的行区分。
     */
    private String paramText(GridSource source) {
        return StringUtils.hasText(source.getParamCodes()) ? source.getParamCodes().trim() : "ALL";
    }

    /**
     * 台账口径与当前配置是否一致。
     * <p>只按 (源, 起报) 判重是不够的：改过 param_codes / steps_spec 之后，
     * 老文件会被当成「已存在」而永远跳过，这里把口径一起比。</p>
     */
    private boolean sameConfig(WeatherGridFile row, GridSource source, String paramText) {
        return equalsSafe(row.getParamCodes(), paramText)
                && equalsSafe(row.getStepSpec(), source.getStepsSpec())
                && equalsSafe(row.getResolution(), source.getResolution())
                && equalsSafe(row.getStream(), source.getStream())
                && equalsSafe(row.getDataType(), source.getDataType());
    }

    private boolean equalsSafe(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private boolean fileExists(String path) {
        return StringUtils.hasText(path) && Files.exists(Paths.get(path));
    }

    private int lookback(GridSource source) {
        Integer hours = source.getLookbackHours();
        return hours == null ? 48 : Math.max(6, hours);
    }

    private long elapsed(LocalDateTime startBj) {
        if (startBj == null) {
            return 0L;
        }
        return java.time.Duration.between(startBj, GridTimes.nowBj()).toMillis();
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    /**
     * 手工触发某个数据源（供调试/接口调用）。
     */
    public GridSyncResult syncOne(String sourceCode) {
        GridSource source = sourceMapper.selectOne(new QueryWrapper<GridSource>().eq("source_code", sourceCode));
        if (source == null) {
            GridSyncResult result = new GridSyncResult(sourceCode);
            result.setMessage("数据源不存在");
            return result;
        }
        return syncSource(source);
    }

    /**
     * 当前配置的落盘根目录，便于日志与排查。
     */
    public String rootDir() {
        return Paths.get(properties.getRootDir()).toAbsolutePath().normalize().toString();
    }

    /**
     * 一轮的采集中间结果：待采起报（新→旧）与已就绪数。
     */
    static final class InitPlan {
        final List<LocalDateTime> pending = new ArrayList<>();
        int readySkipped;
    }

    /**
     * 单个起报的下载结果，用于把多个起报聚合成一条日志/结果。
     */
    private static final class FetchOutcome {

        private final boolean ready;
        private final int stepCount;
        private final int fieldCount;
        private final long bytes;
        private final String error;

        private FetchOutcome(boolean ready, int stepCount, int fieldCount, long bytes, String error) {
            this.ready = ready;
            this.stepCount = stepCount;
            this.fieldCount = fieldCount;
            this.bytes = bytes;
            this.error = error;
        }

        static FetchOutcome ready(int stepCount, int fieldCount, long bytes) {
            return new FetchOutcome(true, stepCount, fieldCount, bytes, null);
        }

        static FetchOutcome failed(String error) {
            return new FetchOutcome(false, 0, 0, 0L, error);
        }
    }
}
