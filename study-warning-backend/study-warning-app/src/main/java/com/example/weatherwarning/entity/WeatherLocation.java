package com.example.weatherwarning.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 采集地点配置，对应表 weather_location。
 * <p>点位从数据库维护，新增/停用地点无需改代码、无需重启。</p>
 */
@Data
@TableName("weather_location")
public class WeatherLocation {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 地点编码，唯一（使用国标行政区划代码，如 130102） */
    private String code;

    /** 地点名称，如 长安区 */
    private String name;

    /** 省，如 河北省 */
    private String province;

    /** 市，如 石家庄市 */
    private String city;

    /** 纬度 */
    private BigDecimal latitude;

    /** 经度 */
    private BigDecimal longitude;

    /** 时区，默认东八区 */
    private String timezone;

    /** 是否启用：1 启用，0 停用 */
    private Integer enabled;

    /** 排序号，越小越靠前 */
    private Integer sortNo;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /**
     * 展示名：优先「市 + 区县」，避免同名区县混淆。
     */
    public String displayName() {
        if (city != null && !city.isEmpty() && name != null && !name.startsWith(city)) {
            return city + name;
        }
        return name;
    }
}
