package com.example.weatherwarning.service;

import com.example.weatherwarning.entity.WeatherGrid;
import com.example.weatherwarning.enums.GridVariableEnum;
import com.example.weatherwarning.mapper.WeatherGridMapper;
import com.example.weatherwarning.model.GridField;
import com.example.weatherwarning.model.GridView;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 格点场只读查询：取最新一场、可用时次、可用要素。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GridQueryService {

    private final WeatherGridMapper gridMapper;
    private final ObjectMapper objectMapper;

    /**
     * 某要素最新一场；库里还没有数据时返回 null。
     */
    public GridView latest(String variable) {
        WeatherGrid grid = gridMapper.selectLatest(variable);
        if (grid == null) {
            return null;
        }
        return toView(grid);
    }

    /**
     * 某要素最近若干时次（倒序，ISO 字符串，前端直接显示即可）。
     */
    public List<String> times(String variable, int limit) {
        int size = Math.min(Math.max(limit, 1), 72);
        List<LocalDateTime> rows = gridMapper.selectTimes(variable, size);
        List<String> result = new ArrayList<>(rows.size());
        for (LocalDateTime row : rows) {
            result.add(row.toString());
        }
        return result;
    }

    /**
     * 支持的要素清单。
     */
    public List<GridField> fields() {
        List<GridField> fields = new ArrayList<>();
        for (GridVariableEnum value : GridVariableEnum.values()) {
            fields.add(new GridField(value.getCode(), value.getLabel(), value.getUnit()));
        }
        return fields;
    }

    /**
     * 实体 → 前端视图：把 JSON 数组解析回 List，前端可直接下标访问。
     */
    private GridView toView(WeatherGrid grid) {
        GridView view = new GridView();
        view.setVariable(grid.getVariable());
        view.setLabel(grid.getLabel());
        view.setUnit(grid.getUnit());
        view.setDataTime(grid.getDataTime() == null ? null : grid.getDataTime().toString());
        view.setMinLon(grid.getMinLon() == null ? 0 : grid.getMinLon());
        view.setMinLat(grid.getMinLat() == null ? 0 : grid.getMinLat());
        view.setMaxLon(grid.getMaxLon() == null ? 0 : grid.getMaxLon());
        view.setMaxLat(grid.getMaxLat() == null ? 0 : grid.getMaxLat());
        view.setNx(grid.getNx() == null ? 0 : grid.getNx());
        view.setNy(grid.getNy() == null ? 0 : grid.getNy());
        view.setDx(grid.getDx() == null ? 0 : grid.getDx());
        view.setDy(grid.getDy() == null ? 0 : grid.getDy());
        view.setMinValue(grid.getMinValue());
        view.setMaxValue(grid.getMaxValue());
        view.setAvgValue(grid.getAvgValue());
        view.setValidCount(grid.getValidCount());
        view.setValues(parseValues(grid.getGridData()));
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
            log.warn("[grid] 场数据解析失败（variable={}）：{}", json.length() > 32 ? "…" : json, e.getMessage());
            return Collections.emptyList();
        }
    }
}
