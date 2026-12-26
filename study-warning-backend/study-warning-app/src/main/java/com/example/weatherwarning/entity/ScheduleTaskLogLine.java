package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 定时任务执行期间捕获的日志明细，对应表 sys_schedule_task_log_line。
 */
@Data
@TableName("sys_schedule_task_log_line")
public class ScheduleTaskLogLine {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属执行日志 id（sys_schedule_task_log.id） */
    private Long logId;

    /** 本次执行内序号 */
    private Integer lineNo;

    /** 日志时间 */
    private LocalDateTime loggedAt;

    /** 日志级别 */
    private String level;

    /** logger 名称 */
    private String logger;

    /** 日志内容（异常时含堆栈） */
    private String message;
}
