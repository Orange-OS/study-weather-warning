package com.example.weatherwarning.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

/**
 * 修改任务 cron、时区与运行参数。
 */
@Data
public class ScheduleTaskUpdateRequest {

    private String cron;

    private String zone;

    private JsonNode params;
}
