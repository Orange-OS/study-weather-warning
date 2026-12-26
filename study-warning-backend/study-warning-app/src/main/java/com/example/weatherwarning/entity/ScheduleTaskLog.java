package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 定时任务执行日志，对应表 sys_schedule_task_log。
 */
@Data
@TableName("sys_schedule_task_log")
public class ScheduleTaskLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 任务唯一标识 */
    private String taskKey;

    /** 任务名称快照 */
    private String taskName;

    /** 触发方式：SCHEDULE / MANUAL */
    private String triggerType;

    /** 执行状态：RUNNING / SUCCESS / FAILED / SKIPPED */
    private String status;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    private Long costMs;

    private String message;

    private LocalDateTime createTime;
}
