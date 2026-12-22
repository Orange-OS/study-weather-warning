package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 网格数据源配置，对应表 weather_grid_source。
 * <p>地址、要素、步长、调度 cron 全部落在表里：接一个新网格源（ECMWF 集合、AIFS、别家厂商）
 * 只需要插一行，不改代码、不重启。</p>
 */
@Data
@TableName("weather_grid_source")
public class GridSource {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 源编码，唯一，如 ECMWF_IFS_OPER_0P25 */
    private String sourceCode;

    /** 源名称 */
    private String sourceName;

    /** 源类型，如 ECMWF_OPEN_DATA */
    private String sourceType;

    /** 是否启用：1 启用，0 停用 */
    private Integer enabled;

    /** 根地址，如 https://data.ecmwf.int/forecasts */
    private String baseUrl;

    /** 模式：ifs / aifs-single / aifs-ens */
    private String model;

    /** 分辨率：0p25 / 0p1 */
    private String resolution;

    /** 预报流：oper / wave / enfo / waef */
    private String stream;

    /** 产品类型：fc / ef / ep / pf */
    private String dataType;

    /** 仅分层分辨率使用：空=单文件；sfc / pl / sfc,pl */
    private String levelFiles;

    /** 起报时次（UTC），逗号分隔 */
    private String initHours;

    /** 步长公式，如 *:0-144/3,150-360/6;6:0-90/3 */
    private String stepsSpec;

    /** 要合并的要素；空或 * 表示该文件全部要素 */
    private String paramCodes;

    /** 合并方式：GRIB_CONCAT */
    private String mergeMode;

    /** 落盘子目录；空则用 sourceCode */
    private String storageDir;

    /** 调度 cron */
    private String pollCron;

    /** cron 时区 */
    private String zone;

    /** 保留天数，0=不清理 */
    private Integer retentionDays;

    /** 向前回溯小时数 */
    private Integer lookbackHours;

    /** 优先级，大者先跑 */
    private Integer priority;

    /** 备注 */
    private String remark;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    public boolean isActive() {
        return enabled != null && enabled == 1;
    }

    /**
     * 分层文件后缀列表。未分层的源返回单元素空串，拼 URL 时不做任何追加。
     */
    public List<String> levelFileList() {
        if (!StringUtils.hasText(levelFiles)) {
            return Collections.singletonList("");
        }
        List<String> list = new ArrayList<>();
        for (String item : levelFiles.split(",")) {
            if (StringUtils.hasText(item)) {
                list.add(item.trim());
            }
        }
        return list.isEmpty() ? Collections.singletonList("") : list;
    }

    /**
     * 起报时次集合，配置缺失时按 00/06/12/18 处理。
     */
    public Set<Integer> initHourSet() {
        Set<Integer> hours = new LinkedHashSet<>();
        if (StringUtils.hasText(initHours)) {
            for (String item : initHours.split(",")) {
                String v = item.trim();
                if (v.isEmpty()) {
                    continue;
                }
                try {
                    int h = Integer.parseInt(v);
                    if (h >= 0 && h <= 23) {
                        hours.add(h);
                    }
                } catch (NumberFormatException ignore) {
                    // 非法项直接忽略，避免一行脏配置把整轮任务拖死
                }
            }
        }
        if (hours.isEmpty()) {
            hours.addAll(Arrays.asList(0, 6, 12, 18));
        }
        return hours;
    }

    /**
     * 落盘子目录。
     */
    public String effectiveStorageDir() {
        return StringUtils.hasText(storageDir) ? storageDir.trim() : sourceCode;
    }
}
