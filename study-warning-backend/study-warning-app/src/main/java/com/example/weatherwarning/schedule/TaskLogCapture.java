package com.example.weatherwarning.schedule;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import com.example.weatherwarning.entity.ScheduleTaskLogLine;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按任务执行日志 id 捕获 Logback 日志。
 *
 * <p>任务执行开始时把 logId 写入 MDC，通过挂在根 logger 上的 appender 按 MDC 值
 * 分流到对应执行日志的内存缓冲，结束后统一写入 sys_schedule_task_log_line。
 * 只捕获日志，不改变原有控制台/文件日志输出。</p>
 */
@Slf4j
@Component
public class TaskLogCapture {

    private static final String MDC_KEY = "scheduleTaskLogId";
    private static final String APPENDER_NAME = "schedule-task-log-capture";
    private static final int MAX_LINES_PER_RUN = 2000;

    private final Map<Long, List<ScheduleTaskLogLine>> buffers = new ConcurrentHashMap<>();

    @PostConstruct
    public void install() {
        try {
            Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
            if (root.getAppender(APPENDER_NAME) != null) {
                return;
            }
            AppenderBase<ILoggingEvent> appender = new AppenderBase<ILoggingEvent>() {
                @Override
                protected void append(ILoggingEvent event) {
                    capture(event);
                }
            };
            appender.setName(APPENDER_NAME);
            appender.start();
            root.addAppender(appender);
        } catch (Throwable t) {
            log.warn("安装任务日志捕获 appender 失败，任务执行日志仍会保存汇总信息：{}", t.getMessage());
        }
    }

    public void begin(Long logId) {
        if (logId == null) {
            return;
        }
        buffers.put(logId, Collections.synchronizedList(new ArrayList<ScheduleTaskLogLine>()));
        MDC.put(MDC_KEY, String.valueOf(logId));
    }

    public List<ScheduleTaskLogLine> end(Long logId) {
        MDC.remove(MDC_KEY);
        if (logId == null) {
            return Collections.emptyList();
        }
        List<ScheduleTaskLogLine> lines = buffers.remove(logId);
        if (lines == null) {
            return Collections.emptyList();
        }
        synchronized (lines) {
            return new ArrayList<>(lines);
        }
    }

    private void capture(ILoggingEvent event) {
        try {
            String text = event.getMDCPropertyMap().get(MDC_KEY);
            if (text == null) {
                return;
            }
            Long logId;
            try {
                logId = Long.valueOf(text);
            } catch (NumberFormatException e) {
                return;
            }
            List<ScheduleTaskLogLine> lines = buffers.get(logId);
            if (lines == null) {
                return;
            }
            synchronized (lines) {
                if (lines.size() >= MAX_LINES_PER_RUN) {
                    return;
                }
                ScheduleTaskLogLine line = new ScheduleTaskLogLine();
                line.setLogId(logId);
                line.setLineNo(lines.size() + 1);
                line.setLoggedAt(LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(event.getTimeStamp()), ZoneId.systemDefault()));
                line.setLevel(event.getLevel() == null ? null : event.getLevel().toString());
                line.setLogger(event.getLoggerName());
                String message = event.getFormattedMessage();
                if (event.getThrowableProxy() != null) {
                    message = message + "\n" + ThrowableProxyUtil.asString(event.getThrowableProxy());
                }
                line.setMessage(message);
                lines.add(line);
            }
        } catch (Throwable ignored) {
            // 日志捕获失败不能影响业务执行
        }
    }
}
