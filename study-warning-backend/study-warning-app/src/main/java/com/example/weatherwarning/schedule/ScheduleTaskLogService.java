package com.example.weatherwarning.schedule;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.entity.ScheduleTask;
import com.example.weatherwarning.entity.ScheduleTaskLog;
import com.example.weatherwarning.entity.ScheduleTaskLogLine;
import com.example.weatherwarning.mapper.ScheduleTaskLogLineMapper;
import com.example.weatherwarning.mapper.ScheduleTaskLogMapper;
import com.example.weatherwarning.mapper.ScheduleTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * 定时任务执行日志记录。日志失败不能影响任务本身，所有写日志操作都做异常兜底。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleTaskLogService {

    public static final String TRIGGER_SCHEDULE = "SCHEDULE";
    public static final String TRIGGER_MANUAL = "MANUAL";

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_SKIPPED = "SKIPPED";

    private static final int MAX_MESSAGE_LENGTH = 1000;

    private final ScheduleTaskLogMapper logMapper;
    private final ScheduleTaskLogLineMapper logLineMapper;
    private final ScheduleTaskMapper taskMapper;
    private final TaskLogCapture capture;

    /**
     * 写入一条 RUNNING 日志，返回日志 id；写失败返回 null。
     */
    public Long start(String taskKey, String taskName, String triggerType) {
        try {
            ScheduleTaskLog row = new ScheduleTaskLog();
            row.setTaskKey(taskKey);
            row.setTaskName(taskName);
            row.setTriggerType(triggerType);
            row.setStatus(STATUS_RUNNING);
            row.setStartedAt(LocalDateTime.now());
            logMapper.insert(row);
            capture.begin(row.getId());
            return row.getId();
        } catch (Exception e) {
            log.warn("写入任务执行日志失败 taskKey={}: {}", taskKey, e.getMessage());
            return null;
        }
    }

    /**
     * 结束一条任务日志，并同步更新 sys_schedule_task 的最近执行信息。
     */
    public void finish(Long logId, String taskKey, String status, String message, LocalDateTime startedAt) {
        LocalDateTime finishedAt = LocalDateTime.now();
        long costMs = startedAt == null ? 0L : Math.max(0L, Duration.between(startedAt, finishedAt).toMillis());
        String safeMessage = truncate(message);
        List<ScheduleTaskLogLine> lines = capture.end(logId);

        if (logId != null) {
            try {
                ScheduleTaskLog row = new ScheduleTaskLog();
                row.setId(logId);
                row.setStatus(status);
                row.setFinishedAt(finishedAt);
                row.setCostMs(costMs);
                row.setMessage(safeMessage);
                logMapper.updateById(row);
            } catch (Exception e) {
                log.warn("更新任务执行日志失败 taskKey={}: {}", taskKey, e.getMessage());
            }
            saveLines(logId, lines);
        }

        try {
            ScheduleTask task = new ScheduleTask();
            task.setLastRunAt(finishedAt);
            task.setLastStatus(status);
            task.setLastMessage(safeMessage);
            task.setLastCostMs(costMs);
            taskMapper.update(task, Wrappers.<ScheduleTask>lambdaUpdate()
                    .eq(ScheduleTask::getTaskKey, taskKey));
        } catch (Exception e) {
            log.warn("更新任务最近执行状态失败 taskKey={}: {}", taskKey, e.getMessage());
        }
    }

    /**
     * 任务被跳过或无法启动时，直接记一条已结束的 SKIPPED 日志。
     */
    public void recordSkipped(String taskKey, String taskName, String triggerType, String message) {
        try {
            LocalDateTime now = LocalDateTime.now();
            ScheduleTaskLog row = new ScheduleTaskLog();
            row.setTaskKey(taskKey);
            row.setTaskName(taskName);
            row.setTriggerType(triggerType);
            row.setStatus(STATUS_SKIPPED);
            row.setStartedAt(now);
            row.setFinishedAt(now);
            row.setCostMs(0L);
            row.setMessage(truncate(message));
            logMapper.insert(row);
        } catch (Exception e) {
            log.warn("写入跳过任务日志失败 taskKey={}: {}", taskKey, e.getMessage());
        }
    }

    public List<ScheduleTaskLog> recent(String taskKey, int limit) {
        int size = Math.max(1, Math.min(limit, 200));
        try {
            return logMapper.selectList(Wrappers.<ScheduleTaskLog>lambdaQuery()
                    .eq(ScheduleTaskLog::getTaskKey, taskKey)
                    .orderByDesc(ScheduleTaskLog::getStartedAt)
                    .orderByDesc(ScheduleTaskLog::getId)
                    .last("limit " + size));
        } catch (Exception e) {
            log.warn("读取任务执行日志失败 taskKey={}: {}", taskKey, e.getMessage());
            return Collections.emptyList();
        }
    }

    public ScheduleTaskLog latest(String taskKey) {
        try {
            return logMapper.selectOne(Wrappers.<ScheduleTaskLog>lambdaQuery()
                    .eq(ScheduleTaskLog::getTaskKey, taskKey)
                    .orderByDesc(ScheduleTaskLog::getStartedAt)
                    .orderByDesc(ScheduleTaskLog::getId)
                    .last("limit 1"));
        } catch (Exception e) {
            log.warn("读取最近任务日志失败 taskKey={}: {}", taskKey, e.getMessage());
            return null;
        }
    }

    public List<ScheduleTaskLogLine> lines(Long logId) {
        if (logId == null) {
            return Collections.emptyList();
        }
        try {
            return logLineMapper.selectList(Wrappers.<ScheduleTaskLogLine>lambdaQuery()
                    .eq(ScheduleTaskLogLine::getLogId, logId)
                    .orderByAsc(ScheduleTaskLogLine::getLineNo)
                    .last("limit 2000"));
        } catch (Exception e) {
            log.warn("读取任务执行日志明细失败 logId={}: {}", logId, e.getMessage());
            return Collections.emptyList();
        }
    }

    private void saveLines(Long logId, List<ScheduleTaskLogLine> lines) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        try {
            for (ScheduleTaskLogLine line : lines) {
                line.setId(null);
                line.setLogId(logId);
                logLineMapper.insert(line);
            }
        } catch (Exception e) {
            log.warn("保存任务执行日志明细失败 logId={}: {}", logId, e.getMessage());
        }
    }

    private String truncate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= MAX_MESSAGE_LENGTH
                ? message : message.substring(0, MAX_MESSAGE_LENGTH);
    }
}
