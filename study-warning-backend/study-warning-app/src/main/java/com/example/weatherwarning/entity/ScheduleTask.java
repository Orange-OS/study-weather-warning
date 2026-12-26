package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 系统定时任务定义，对应表 sys_schedule_task。
 * <p>天气类任务（实况/预报同步）的 cron、启用状态和运行参数以本表为准，
 * 启动时由调度器注册，修改后无需重启即可生效。</p>
 */
@Data
@TableName("sys_schedule_task")
public class ScheduleTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 任务唯一标识，如 weather-current / weather-forecast */
    private String taskKey;

    /** 任务显示名称 */
    private String taskName;

    /** 任务类型：WEATHER_CURRENT / WEATHER_FORECAST */
    private String taskType;

    /** 任务说明 */
    private String description;

    /** cron 表达式 */
    private String cronExpression;

    /** cron 时区 */
    private String zone;

    /** 是否启用：1 启用，0 停用 */
    private Integer enabled;

    /** 运行参数 JSON */
    private String paramsJson;

    private LocalDateTime lastRunAt;

    private String lastStatus;

    private String lastMessage;

    private Long lastCostMs;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    public boolean isActive() {
        return enabled != null && enabled == 1;
    }
}
