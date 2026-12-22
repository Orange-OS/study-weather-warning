package com.example.weatherwarning.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 网格文件里的一个预报时效档位。
 * <p>供前端「预报」模式的时间轴使用：step 是时效小时数（相对起报），
 * validTime 是该时效对应的有效时间（UTC，= 起报 + step 小时）。</p>
 */
@Data
public class GridStepView {

    /** 预报时效（小时），如 0 / 3 / 144 */
    private Integer step;

    /** 有效时间（UTC） */
    private LocalDateTime validTime;

    public GridStepView() {
    }

    public GridStepView(Integer step, LocalDateTime validTime) {
        this.step = step;
        this.validTime = validTime;
    }
}
