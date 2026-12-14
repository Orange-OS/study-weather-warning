package com.example.weatherwarning.controller;

import com.example.weatherwarning.enums.GridVariableEnum;
import com.example.weatherwarning.model.GridField;
import com.example.weatherwarning.model.GridView;
import com.example.weatherwarning.service.GridQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 格点场查询接口（只读）。
 */
@RestController
@RequestMapping("/api/weather/grid")
@RequiredArgsConstructor
public class GridController {

    private final GridQueryService gridQueryService;

    /**
     * 最新一场格点数据，例如
     * {@code /api/weather/grid?variable=temperature_2m}。
     * <p>返回 404 表示还没有采到该要素的场次，前端据此回退。</p>
     */
    @GetMapping
    public ResponseEntity<GridView> grid(@RequestParam(required = false) String variable) {
        String code = StringUtils.hasText(variable)
                ? variable
                : GridVariableEnum.TEMPERATURE.getCode();
        GridView view = gridQueryService.latest(code);
        if (view == null || view.getValues() == null || view.getValues().isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(view);
    }

    /**
     * 某要素最近可用时次，例如 {@code /api/weather/grid/times?variable=temperature_2m&limit=12}
     */
    @GetMapping("/times")
    public List<String> times(@RequestParam(required = false) String variable,
                              @RequestParam(required = false, defaultValue = "12") Integer limit) {
        String code = StringUtils.hasText(variable)
                ? variable
                : GridVariableEnum.TEMPERATURE.getCode();
        return gridQueryService.times(code, limit == null ? 12 : limit);
    }

    /**
     * 支持的格点要素清单，例如 {@code /api/weather/grid/fields}
     */
    @GetMapping("/fields")
    public List<GridField> fields() {
        return gridQueryService.fields();
    }
}
