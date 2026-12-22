package com.example.weatherwarning.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.example.weatherwarning.service.ColorScaleService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 多要素色卡配置接口。
 *
 * <p>GET  /api/weather/color-scales             全部要素的生效色卡
 * <p>PUT  /api/weather/color-scales/{element}   校验并覆盖单个要素的色卡</p>
 */
@RestController
@RequestMapping("/api/weather/color-scales")
@RequiredArgsConstructor
public class ColorScaleController {

    private final ColorScaleService colorScaleService;

    @GetMapping
    public Map<String, JsonNode> list() {
        return colorScaleService.listAll();
    }

    @PutMapping("/{element}")
    @SaCheckPermission("weather:color-scale:update")
    public ResponseEntity<JsonNode> save(@PathVariable("element") String element,
                                         @RequestBody JsonNode config) {
        try {
            return ResponseEntity.ok(colorScaleService.save(element, config));
        } catch (IllegalArgumentException e) {
            ObjectNode error = JsonNodeFactory.instance.objectNode();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }
}
