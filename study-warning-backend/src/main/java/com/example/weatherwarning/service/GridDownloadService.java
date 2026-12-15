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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 网格文件下载编排。
 *
 * <p>一轮做的事：</p>
 * <ol>
 *   <li>按 lookback_hours 回溯出候选起报时间（UTC，按 init_hours 过滤），从新到旧探活；</li>
 *   <li>第一个「末时效索引已存在」的起报即视为跑完，作为本轮目标；</li>
 *   <li>台账里已有 READY 且文件还在 → 跳过（定时任务可随便重跑，天然幂等）；</li>
 *   <li>否则落一行 DOWNLOADING，下载并把该起报所有时效、所有要素拼成一个 GRIB2；</li>
 *   <li>成功置 READY（路径/大小/场数/校验和），失败置 FAILED 留错误原因，下一轮自动重试；</li>
 *   <li>按 retention_days 清理过期文件与台账行。</li>
 * </ol>
 *
 * <p>同一数据源有并发保护：上一轮没跑完时本轮直接跳过，避免两个线程写同一个文件。</p>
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
        LocalDateTime target = pickLatestComplete(source);
        if (target == null) {
            result.setMessage("近 " + lookback(source) + " 小时内暂无可用的完整起报（上游未发布或未跑完）");
            log.info("[{}] {}", source.getSourceCode(), result.getMessage());
            return;
        }
        result.setInitTime(target);

        WeatherGridFile existing = gridFileMapper.selectBySourceAndInit(source.getId(), target);
        if (existing != null
                && WeatherGridFile.STATUS_READY.equals(existing.getStatus())
                && fileExists(existing.getFilePath())) {
            result.setSkipped(true);
            result.setMessage("起报 " + target + " 已存在合并文件，跳过");
            log.info("[{}] {}", source.getSourceCode(), result.getMessage());
            return;
        }

        List<Integer> steps;
        try {
            steps = GridStepSpec.stepsFor(source.getStepsSpec(), target.getHour());
        } catch (IllegalArgumentException e) {
            log.error("[{}] 步长公式非法：{} -> {}", source.getSourceCode(), source.getStepsSpec(), e.getMessage());
            result.setMessage("步长公式非法：" + e.getMessage());
            return;
        }
        if (steps.isEmpty()) {
            result.setMessage("步长公式解析结果为空");
            log.error("[{}] 步长公式解析结果为空：{}", source.getSourceCode(), source.getStepsSpec());
            return;
        }

        WeatherGridFile row = existing != null ? existing : new WeatherGridFile();
        fillIdentity(row, source);
        row.setInitTime(target);
        row.setFirstStep(steps.get(0));
        row.setLastStep(steps.get(steps.size() - 1));
        row.setStepCount(steps.size());
        row.setStepSpec(source.getStepsSpec());
        row.setParamCodes(StringUtils.hasText(source.getParamCodes()) ? source.getParamCodes().trim() : "ALL");
        row.setStatus(WeatherGridFile.STATUS_DOWNLOADING);
        row.setErrorMsg(null);
        row.setStartTime(nowUtc());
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
                source.getSourceCode(), target, steps.size(), steps.get(0), steps.get(steps.size() - 1),
                row.getParamCodes());

        try {
            MergeOutcome outcome = merger.merge(source, target, steps);
            row.setFileName(outcome.getFileName());
            row.setFilePath(outcome.getFilePath());
            row.setFileSize(outcome.getFileSize());
            row.setFieldCount(outcome.getFieldCount());
            row.setChecksum(outcome.getChecksum());
            row.setStatus(WeatherGridFile.STATUS_READY);
            row.setFinishTime(nowUtc());
            row.setCostMs(elapsed(row.getStartTime()));
            gridFileMapper.upsert(row);

            result.setReady(true);
            result.setStepCount(steps.size());
            result.setFieldCount(outcome.getFieldCount());
            result.setBytes(outcome.getFileSize());
            result.setMessage("合并完成：" + outcome.getFileName());
            log.info("[{}] 起报 {} 入库完成：{} 场 / {} MB / {} ms",
                    source.getSourceCode(), target, outcome.getFieldCount(),
                    outcome.getFileSize() / (1024 * 1024), row.getCostMs());
        } catch (Exception e) {
            row.setStatus(WeatherGridFile.STATUS_FAILED);
            row.setErrorMsg(truncate(e.getClass().getSimpleName() + ": " + e.getMessage(), 900));
            row.setFinishTime(nowUtc());
            row.setCostMs(elapsed(row.getStartTime()));
            gridFileMapper.upsert(row);
            result.setMessage("失败：" + e.getMessage());
            log.error("[{}] 起报 {} 下载合并失败", source.getSourceCode(), target, e);
        }
    }

    /**
     * 从新到旧找第一个「末时效索引已存在」的起报，即认为该起报已发布完整。
     */
    private LocalDateTime pickLatestComplete(GridSource source) {
        for (LocalDateTime candidate : candidates(source)) {
            if (probeComplete(source, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * 候选起报时间：近 lookback_hours 内、命中 init_hours 的整点，按时间倒序。
     */
    private List<LocalDateTime> candidates(GridSource source) {
        Set<Integer> hours = source.initHourSet();
        LocalDateTime now = nowUtc().withMinute(0).withSecond(0).withNano(0);
        LocalDateTime from = now.minusHours(lookback(source));
        List<LocalDateTime> list = new ArrayList<>();
        for (LocalDateTime t = now; !t.isBefore(from); t = t.minusHours(1)) {
            if (hours.contains(t.getHour())) {
                list.add(t);
            }
        }
        return list;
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
                log.debug("[{}] 起报 {} 未就绪：缺 {}h 文件", source.getSourceCode(), init, last);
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
        LocalDateTime before = nowUtc().minusDays(days);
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

    private boolean fileExists(String path) {
        return StringUtils.hasText(path) && Files.exists(Paths.get(path));
    }

    private int lookback(GridSource source) {
        Integer hours = source.getLookbackHours();
        return hours == null ? 48 : Math.max(6, hours);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC).withNano(0);
    }

    private long elapsed(LocalDateTime start) {
        if (start == null) {
            return 0L;
        }
        return java.time.Duration.between(start, nowUtc()).toMillis();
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
}
