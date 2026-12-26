package com.example.weatherwarning.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 任务调度页面使用的任务视图，合并系统任务与网格数据源任务。
 */
@Data
public class ScheduleTaskView {

    private String key;

    private String name;

    private String type;

    private String description;

    private String cron;

    private String zone;

    private boolean enabled;

    private JsonNode params;

    private LocalDateTime lastRunAt;

    private LocalDateTime nextRunAt;

    private String lastStatus;

    private String lastMessage;

    private Long lastCostMs;
}
