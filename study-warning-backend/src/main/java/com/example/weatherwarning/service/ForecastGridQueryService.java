package com.example.weatherwarning.service;

import com.example.weatherwarning.entity.WeatherGridForecast;
import com.example.weatherwarning.mapper.WeatherGridForecastMapper;
import com.example.weatherwarning.model.GridView;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 格点预报只读查询：取「最新起报时次」下的未来场次、可用时次、起报时刻。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ForecastGridQueryService {

    private final WeatherGridForecastMapper forecastMapper;
    private final ObjectMapper objectMapper;

    /**
     * 最新起报时次下最早的一个未来有效时次；库里没有预报数据时返回 null。
     */
    public GridView earliestValid(String variable) {
        WeatherGridForecast entity = forecastMapper.selectEarliestValid(variable, nowHour());
        return entity == null ? null : toView(entity);
    }

    /**
     * 指定有效时次的预报场（并列时取最新起报）；时间为 null 时退化为 earliestValid。
     */
    public GridView at(String variable, String validTime) {
        if (validTime == null || validTime.trim().isEmpty()) {
            return earliestValid(variable);
        }
        LocalDateTime time;
        try {
            time = LocalDateTime.parse(validTime.trim());
        } catch (Exception e) {
            log.warn("[forecast-grid] 时间参数无法解析：{}", validTime);
            return null;
        }
        WeatherGridForecast entity = forecastMapper.selectByValidTime(variable, time);
        return entity == null ? null : toView(entity);
    }

    /**
     * 最新起报时次下的未来有效时次列表（升序 ISO 字符串，给前端时间轴/动画用）。
     */
    public List<String> times(String variable, int limit) {
        int size = Math.min(Math.max(limit, 1), 96);
        List<LocalDateTime> rows = forecastMapper.selectForecastTimes(variable, nowHour(), size);
        List<String> result = new ArrayList<>(rows.size());
        for (LocalDateTime row : rows) {
            result.add(row.toString());
        }
        return result;
    }

    /**
     * 最新一次起报时刻（前端显示「几点起报」）。
     */
    public String latestIssueTime(String variable) {
        LocalDateTime issue = forecastMapper.selectLatestIssueTime(variable);
        return issue == null ? null : issue.toString();
    }

    private LocalDateTime nowHour() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.HOURS);
    }

    private GridView toView(WeatherGridForecast entity) {
        GridView view = new GridView();
        view.setVariable(entity.getVariable());
        view.setLabel(entity.getLabel());
        view.setUnit(entity.getUnit());
        view.setDataTime(entity.getValidTime() == null ? null : entity.getValidTime().toString());
        view.setIssueTime(entity.getIssueTime() == null ? null : entity.getIssueTime().toString());
        view.setValidTime(entity.getValidTime() == null ? null : entity.getValidTime().toString());
        view.setLeadHours(entity.getLeadHours());
        view.setMinLon(entity.getMinLon() == null ? 0 : entity.getMinLon());
        view.setMinLat(entity.getMinLat() == null ? 0 : entity.getMinLat());
        view.setMaxLon(entity.getMaxLon() == null ? 0 : entity.getMaxLon());
        view.setMaxLat(entity.getMaxLat() == null ? 0 : entity.getMaxLat());
        view.setNx(entity.getNx() == null ? 0 : entity.getNx());
        view.setNy(entity.getNy() == null ? 0 : entity.getNy());
        view.setDx(entity.getDx() == null ? 0 : entity.getDx());
        view.setDy(entity.getDy() == null ? 0 : entity.getDy());
        view.setMinValue(entity.getMinValue());
        view.setMaxValue(entity.getMaxValue());
        view.setAvgValue(entity.getAvgValue());
        view.setValidCount(entity.getValidCount());
        view.setValues(parseValues(entity.getGridData()));
        return view;
    }

    private List<Double> parseValues(String json) {
        if (json == null || json.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Double>>() {
            });
        } catch (Exception e) {
            log.warn("[forecast-grid] 场数据解析失败：{}", e.getMessage());
            return Collections.emptyList();
        }
    }
}
