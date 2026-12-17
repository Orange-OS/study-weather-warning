package com.example.weatherwarning.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.dto.GridStepView;
import com.example.weatherwarning.entity.GridSource;
import com.example.weatherwarning.entity.WeatherGridFile;
import com.example.weatherwarning.mapper.GridSourceMapper;
import com.example.weatherwarning.mapper.WeatherGridFileMapper;
import com.example.weatherwarning.util.GridTimes;
import com.example.weatherwarning.util.GridStepSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 网格文件只读接口：给前端「预报」模式的三个下拉框和预报时间轴供数。
 *
 * <p>三级联动：数据源 → 已就绪的起报 → 该文件包含的预报时效。
 * 只暴露 READY 的文件，FAILED / DOWNLOADING 的起报不会出现在下拉里。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/weather/grid")
@RequiredArgsConstructor
public class GridController {

    private final GridSourceMapper sourceMapper;
    private final WeatherGridFileMapper fileMapper;

    /**
     * 启用的网格数据源（第一个下拉框），例如 /api/weather/grid/sources
     */
    @GetMapping("/sources")
    public List<GridSource> sources() {
        return sourceMapper.selectList(Wrappers.<GridSource>lambdaQuery()
                .eq(GridSource::getEnabled, 1)
                .orderByDesc(GridSource::getPriority)
                .orderByAsc(GridSource::getSourceCode));
    }

    /**
     * 某数据源下已就绪的起报（第二个下拉框），按起报时间倒序，例如
     * /api/weather/grid/files?sourceCode=ECMWF_IFS_OPER_0P25
     */
    @GetMapping("/files")
    public List<WeatherGridFile> files(@RequestParam(required = false) String sourceCode) {
        if (!StringUtils.hasText(sourceCode)) {
            return Collections.emptyList();
        }
        return fileMapper.selectList(Wrappers.<WeatherGridFile>lambdaQuery()
                .eq(WeatherGridFile::getSourceCode, sourceCode)
                .eq(WeatherGridFile::getStatus, WeatherGridFile.STATUS_READY)
                .orderByDesc(WeatherGridFile::getInitTime));
    }

    /**
     * 某个网格文件包含的预报时效（第三个下拉框与预报时间轴），例如
     * /api/weather/grid/steps?fileId=7
     *
     * <p>时效由文件快照的 steps_spec 按起报时次解析，再用 first_step / last_step 夹一遍，
     * 保证和文件里真实存在的场数对得上（06/18z 只到 90h，00/12z 到 360h）。</p>
     *
     * <p>时间口径：台账 init_time 存的是北京时间（见 {@link GridTimes}），
     * 所以有效时间直接 plusHours 即可；但 steps_spec 的时次键是 UTC 的 0/6/12/18，
     * 解析前必须把起报时次转回 UTC，否则 06/18z 会错配到默认规则。</p>
     */
    @GetMapping("/steps")
    public List<GridStepView> steps(@RequestParam Long fileId) {
        WeatherGridFile file = fileMapper.selectById(fileId);
        if (file == null || !WeatherGridFile.STATUS_READY.equals(file.getStatus()) || file.getInitTime() == null) {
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
}
