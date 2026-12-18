package com.example.weatherwarning.service;

import com.example.weatherwarning.dto.GridStepView;
import com.example.weatherwarning.entity.WeatherGridFile;
import com.example.weatherwarning.util.GridStepSpec;
import com.example.weatherwarning.util.GridTimes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 按文件快照解析允许的预报时效，供下拉框与网格场接口共用同一口径。
 */
@Slf4j
@Service
public class GridStepService {

    public List<GridStepView> steps(WeatherGridFile file) {
        if (file == null || file.getInitTime() == null || file.getStepSpec() == null) {
            return Collections.emptyList();
        }
        List<Integer> all;
        try {
            int initHourUtc = GridTimes.toUtc(file.getInitTime()).getHour();
            all = GridStepSpec.stepsFor(file.getStepSpec(), initHourUtc);
        } catch (IllegalArgumentException e) {
            log.warn("[{}] 时效公式解析失败：{}", file.getSourceCode(), e.getMessage());
            return Collections.emptyList();
        }
        if (CollectionUtils.isEmpty(all)) {
            return Collections.emptyList();
        }
        List<GridStepView> out = new ArrayList<>(all.size());
        for (Integer step : all) {
            if (file.getFirstStep() != null && step < file.getFirstStep()) {
                continue;
            }
            if (file.getLastStep() != null && step > file.getLastStep()) {
                continue;
            }
            out.add(new GridStepView(step, file.getInitTime().plusHours(step)));
        }
        return out;
    }

    public boolean allows(WeatherGridFile file, Integer step) {
        if (step == null) {
            return false;
        }
        for (GridStepView view : steps(file)) {
            if (step.equals(view.getStep())) {
                return true;
            }
        }
        return false;
    }
}
