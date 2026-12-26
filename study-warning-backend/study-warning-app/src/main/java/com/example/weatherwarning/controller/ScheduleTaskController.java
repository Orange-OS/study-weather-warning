package com.example.weatherwarning.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.example.weatherwarning.dto.ScheduleTaskUpdateRequest;
import com.example.weatherwarning.dto.ScheduleTaskView;
import com.example.weatherwarning.entity.ScheduleTaskLog;
import com.example.weatherwarning.entity.ScheduleTaskLogLine;
import com.example.weatherwarning.schedule.ScheduleTaskManager;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 后台任务调度管理接口。
 *
 * <p>GET    /api/system/schedule-tasks                    任务列表
 * <p>PUT    /api/system/schedule-tasks/{taskKey}          修改 cron / 时区 / 参数
 * <p>POST   /api/system/schedule-tasks/{taskKey}/start    启用任务
 * <p>POST   /api/system/schedule-tasks/{taskKey}/stop     停用任务
 * <p>POST   /api/system/schedule-tasks/{taskKey}/run      立即执行一次
 * <p>GET    /api/system/schedule-tasks/{taskKey}/logs     最近执行日志</p>
 */
@RestController
@RequestMapping("/api/system/schedule-tasks")
@RequiredArgsConstructor
public class ScheduleTaskController {

    private final ScheduleTaskManager taskManager;

    @GetMapping
    @SaCheckPermission("system:task:query")
    public List<ScheduleTaskView> list() {
        return taskManager.listTasks();
    }

    @PutMapping("/{taskKey}")
    @SaCheckPermission("system:task:update")
    public ScheduleTaskView update(@PathVariable("taskKey") String taskKey,
                                   @RequestBody ScheduleTaskUpdateRequest request) {
        return taskManager.updateTask(taskKey, request);
    }

    @PostMapping("/{taskKey}/start")
    @SaCheckPermission("system:task:update")
    public ScheduleTaskView start(@PathVariable("taskKey") String taskKey) {
        return taskManager.setEnabled(taskKey, true);
    }

    @PostMapping("/{taskKey}/stop")
    @SaCheckPermission("system:task:update")
    public ScheduleTaskView stop(@PathVariable("taskKey") String taskKey) {
        return taskManager.setEnabled(taskKey, false);
    }

    @PostMapping("/{taskKey}/run")
    @SaCheckPermission("system:task:run")
    public Map<String, Object> run(@PathVariable("taskKey") String taskKey) {
        taskManager.runTask(taskKey);
        return Collections.<String, Object>singletonMap("started", true);
    }

    @GetMapping("/{taskKey}/logs")
    @SaCheckPermission("system:task:query")
    public List<ScheduleTaskLog> logs(@PathVariable("taskKey") String taskKey,
                                      @RequestParam(value = "limit", defaultValue = "50") int limit) {
        return taskManager.listLogs(taskKey, limit);
    }

    @GetMapping("/logs/{logId}/lines")
    @SaCheckPermission("system:task:query")
    public List<ScheduleTaskLogLine> logLines(@PathVariable("logId") Long logId) {
        return taskManager.listLogLines(logId);
    }
}
