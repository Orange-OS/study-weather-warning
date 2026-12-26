package com.example.weatherwarning.schedule;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.entity.GridSource;
import com.example.weatherwarning.mapper.GridSourceMapper;
import com.example.weatherwarning.service.GridDownloadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * 网格下载调度注册表。
 *
 * <p>@Scheduled 的 cron 是启动期固定的，而这里的调度口径要跟着表走（不同数据源不同时次），
 * 所以自己拿一个 ThreadPoolTaskScheduler，把表里的 poll_cron 注册成 CronTrigger，
 * 并每 weather.grid.reconcile-interval-ms 和数据库对一次账：</p>
 * <ul>
 *   <li>新增数据源 → 自动注册；</li>
 *   <li>poll_cron 改了 → 注销旧任务、按新 cron 重注册；</li>
 *   <li>enabled=0 或行被删 → 取消调度。</li>
 * </ul>
 * <p>整个过程不需要重启服务。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GridScheduleRegistry {

    private final GridProperties properties;
    private final GridSourceMapper sourceMapper;
    private final GridDownloadService downloadService;
    private final GridScheduleTaskRunner taskRunner;

    private final Map<Long, Registration> registrations = new ConcurrentHashMap<>();

    private ThreadPoolTaskScheduler scheduler;

    @PostConstruct
    public void init() {
        int poolSize = Math.max(1, properties.getMaxConcurrentSource());
        scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(poolSize);
        scheduler.setThreadNamePrefix("grid-dl-");
        scheduler.setDaemon(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
        log.info("网格下载调度器已就绪：线程数 {}，落盘根目录 {}", poolSize, downloadService.rootDir());
    }

    /**
     * 与数据库对账（默认每分钟一次，见 weather.grid.reconcile-interval-ms）。
     */
    @Scheduled(fixedDelayString = "${weather.grid.reconcile-interval-ms:60000}")
    public void reconcile() {
        reconcileNow();
    }

    /**
     * 立即与数据库对账一次。后台修改任务后调用，保证启停/改 cron 立刻生效。
     */
    public synchronized void reconcileNow() {
        try {
            doReconcile();
        } catch (Throwable t) {
            // 定时任务里异常必须吞掉，否则调度线程被取消、后续不再触发
            log.error("网格调度对账异常，本轮跳过", t);
        }
    }

    private void doReconcile() {
        if (!properties.isEnabled()) {
            cancelAll();
            return;
        }
        List<GridSource> sources;
        try {
            sources = sourceMapper.selectList(new QueryWrapper<GridSource>().eq("enabled", 1));
        } catch (Exception e) {
            log.error("读取 weather_grid_source 失败，本轮跳过对账：{}", e.getMessage());
            return;
        }

        Set<Long> alive = new HashSet<>();
        for (GridSource source : sources) {
            if (source.getId() == null) {
                continue;
            }
            String cron = StringUtils.hasText(source.getPollCron())
                    ? source.getPollCron().trim() : properties.getDefaultCron();
            if (!CronExpression.isValidExpression(cron)) {
                log.error("[{}] poll_cron 非法，已跳过：{}", source.getSourceCode(), cron);
                continue;
            }
            String zoneId = StringUtils.hasText(source.getZone()) ? source.getZone().trim() : properties.getZone();
            alive.add(source.getId());

            Registration registered = registrations.get(source.getId());
            if (registered != null && cron.equals(registered.cron) && zoneId.equals(registered.zone)) {
                continue;
            }
            if (registered != null) {
                registered.future.cancel(false);
            }
            TimeZone zone = TimeZone.getTimeZone(zoneId);
            String sourceName = source.getSourceName();
            ScheduledFuture<?> future = scheduler.schedule(
                    () -> taskRunner.run(source.getId(), source.getSourceCode(), sourceName, "SCHEDULE"),
                    new CronTrigger(cron, zone));
            registrations.put(source.getId(), new Registration(cron, zoneId, future));
            log.info("[{}] 已注册网格下载调度：cron={} ({})", source.getSourceCode(), cron, zone.getID());
        }

        Iterator<Map.Entry<Long, Registration>> it = registrations.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Registration> entry = it.next();
            if (!alive.contains(entry.getKey())) {
                entry.getValue().future.cancel(false);
                it.remove();
                log.info("数据源 id={} 已停用或已删除，取消其调度", entry.getKey());
            }
        }
    }

    private void cancelAll() {
        if (registrations.isEmpty()) {
            return;
        }
        for (Registration registration : registrations.values()) {
            registration.future.cancel(false);
        }
        registrations.clear();
        log.info("weather.grid.enabled=false，已取消全部网格下载调度");
    }

    @PreDestroy
    public void destroy() {
        cancelAll();
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }

    private static class Registration {
        private final String cron;
        private final String zone;
        private final ScheduledFuture<?> future;

        private Registration(String cron, String zone, ScheduledFuture<?> future) {
            this.cron = cron;
            this.zone = zone;
            this.future = future;
        }
    }
}
