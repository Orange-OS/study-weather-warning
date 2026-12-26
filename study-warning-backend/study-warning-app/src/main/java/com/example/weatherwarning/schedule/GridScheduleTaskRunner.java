package com.example.weatherwarning.schedule;

import com.example.weatherwarning.model.GridSyncResult;
import com.example.weatherwarning.service.GridDownloadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 网格下载任务执行器：定时触发和手动触发都走这里，统一写执行日志。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GridScheduleTaskRunner {

    private final GridDownloadService gridDownloadService;
    private final ScheduleTaskLogService logService;

    public void run(Long sourceId, String sourceCode, String sourceName, String triggerType) {
        String taskKey = "grid-source-" + sourceId;
        String taskName = buildTaskName(sourceName, sourceCode);
        LocalDateTime startedAt = LocalDateTime.now();
        Long logId = logService.start(taskKey, taskName, triggerType);
        try {
            GridSyncResult result = gridDownloadService.syncSourceById(sourceId);
            String status = result.isSkipped()
                    ? ScheduleTaskLogService.STATUS_SKIPPED
                    : ScheduleTaskLogService.STATUS_SUCCESS;
            logService.finish(logId, taskKey, status, buildMessage(result), startedAt);
        } catch (Throwable t) {
            log.error("[{}] 网格下载任务异常", sourceCode, t);
            logService.finish(logId, taskKey, ScheduleTaskLogService.STATUS_FAILED,
                    "异常：" + t.getMessage(), startedAt);
        }
    }

    public static String taskKey(Long sourceId) {
        return "grid-source-" + sourceId;
    }

    public static String buildTaskName(String sourceName, String sourceCode) {
        String label = StringUtils.hasText(sourceName) ? sourceName.trim() : sourceCode;
        return "网格下载 · " + label;
    }

    private String buildMessage(GridSyncResult result) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(result.getMessage())) {
            sb.append(result.getMessage());
        }
        if (result.isReady() && result.getBytes() > 0) {
            if (sb.length() > 0) {
                sb.append("，");
            }
            sb.append("文件 ").append(formatMb(result.getBytes()));
        }
        if (result.getStepCount() > 0) {
            if (sb.length() > 0) {
                sb.append("，");
            }
            sb.append("时效 ").append(result.getStepCount())
                    .append(" 个，场 ").append(result.getFieldCount()).append(" 个");
        }
        if (sb.length() == 0) {
            sb.append(result.isSkipped() ? "本轮跳过" : "执行完成");
        }
        return sb.toString();
    }

    private String formatMb(long bytes) {
        return String.format("%.1fMB", bytes / 1024.0 / 1024.0);
    }
}
