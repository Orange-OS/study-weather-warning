package com.example.weatherwarning.service;

import com.example.weatherwarning.entity.WeatherColorScale;
import com.example.weatherwarning.mapper.WeatherColorScaleMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 多要素色卡配置服务。
 *
 * <p>色卡 version 2 的 stops 使用实际要素值（温度 ℃、湿度 %、风速 km/h ...），
 * 不再使用 0~1 相对位置。一个要素一行，接口与前端注册表共用同一组要素 key。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ColorScaleService {

    public static final List<String> ELEMENTS = Collections.unmodifiableList(Arrays.asList(
            "temperature", "apparentTemp", "humidity", "windSpeed",
            "pressure", "precipitation", "precipProb"));

    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final int VERSION = 2;
    private static final int MAX_STOPS = 20;
    private static final String NO_DATA_COLOR = "#5b7a92";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 各要素色阶数值的合理范围，与前端 config/elements.js 的 bounds 对齐 */
    private static final Map<String, double[]> BOUNDS = createBounds();
    private static final Map<String, String> DEFAULT_CONFIGS = createDefaults();

    private final WeatherColorScaleMapper colorScaleMapper;

    /** 全部要素的生效配置；库中缺失或损坏的要素回退默认配置 */
    public Map<String, JsonNode> listAll() {
        Map<String, String> stored = new HashMap<>();
        colorScaleMapper.selectList(null).forEach(row -> stored.put(row.getElement(), row.getConfigJson()));

        Map<String, JsonNode> result = new LinkedHashMap<>();
        for (String element : ELEMENTS) {
            JsonNode node = parseValid(element, stored.get(element));
            if (node == null) {
                node = defaultNode(element);
            }
            result.put(element, node);
        }
        return result;
    }

    /** 校验并覆盖单个要素的色卡配置 */
    public JsonNode save(String element, JsonNode config) {
        requireElement(element);
        validate(element, config);
        String json;
        try {
            json = MAPPER.writeValueAsString(config);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("色卡配置无法序列化");
        }

        LocalDateTime now = LocalDateTime.now();
        WeatherColorScale row = colorScaleMapper.selectById(element);
        if (row == null) {
            row = new WeatherColorScale();
            row.setElement(element);
            row.setConfigJson(json);
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            colorScaleMapper.insert(row);
        } else {
            row.setConfigJson(json);
            row.setUpdatedAt(now);
            colorScaleMapper.updateById(row);
        }
        log.info("[color-scale] 已保存要素 {} 的色卡，色阶数 {}", element, config.get("stops").size());
        return config;
    }

    private void requireElement(String element) {
        if (!ELEMENTS.contains(element)) {
            throw new IllegalArgumentException("不支持的着色要素：" + element);
        }
    }

    private void validate(String element, JsonNode config) {
        if (config == null || !config.isObject()) {
            throw new IllegalArgumentException("色卡配置必须是 JSON 对象");
        }
        if (!config.path("version").isIntegralNumber() || config.path("version").asInt() != VERSION) {
            throw new IllegalArgumentException("色卡配置版本必须为 " + VERSION);
        }
        String mode = config.path("mode").asText();
        if (!"fixed".equals(mode) && !"adaptive".equals(mode)) {
            throw new IllegalArgumentException("mode 只能是 fixed 或 adaptive");
        }
        String interpolation = config.path("interpolation").asText();
        if (!"linear".equals(interpolation) && !"step".equals(interpolation)) {
            throw new IllegalArgumentException("interpolation 只能是 linear 或 step");
        }
        if (!HEX_COLOR.matcher(config.path("noDataColor").asText()).matches()) {
            throw new IllegalArgumentException("noDataColor 必须是 #rrggbb 格式");
        }

        JsonNode stops = config.get("stops");
        if (stops == null || !stops.isArray() || stops.size() < 2) {
            throw new IllegalArgumentException("至少需要 2 个色阶");
        }
        if (stops.size() > MAX_STOPS) {
            throw new IllegalArgumentException("色阶数量最多 " + MAX_STOPS + " 个");
        }

        double[] bounds = BOUNDS.get(element);
        double previous = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < stops.size(); i++) {
            JsonNode stop = stops.get(i);
            if (stop == null || !stop.isObject()) {
                throw new IllegalArgumentException("第 " + (i + 1) + " 个色阶格式不正确");
            }
            JsonNode valueNode = stop.get("value");
            if (valueNode == null || !valueNode.isNumber() || !Double.isFinite(valueNode.asDouble())) {
                throw new IllegalArgumentException("第 " + (i + 1) + " 个色阶的数值必须是数字");
            }
            double value = valueNode.asDouble();
            if (value < bounds[0] || value > bounds[1]) {
                throw new IllegalArgumentException(
                        element + " 的色阶数值需在 " + bounds[0] + "~" + bounds[1] + " 之间");
            }
            if (value <= previous) {
                throw new IllegalArgumentException("色阶数值必须严格递增，不能重复");
            }
            if (!HEX_COLOR.matcher(stop.path("color").asText()).matches()) {
                throw new IllegalArgumentException("第 " + (i + 1) + " 个色阶的颜色必须是 #rrggbb 格式");
            }
            previous = value;
        }
    }

    private JsonNode parseValid(String element, String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(json);
            validate(element, node);
            return node;
        } catch (Exception e) {
            log.warn("[color-scale] 库中要素 {} 的色卡配置不合法，使用默认配置：{}", element, e.getMessage());
            return null;
        }
    }

    private JsonNode defaultNode(String element) {
        try {
            return MAPPER.readTree(DEFAULT_CONFIGS.get(element));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("内置色卡配置损坏：" + element, e);
        }
    }

    private static Map<String, double[]> createBounds() {
        Map<String, double[]> bounds = new HashMap<>();
        bounds.put("temperature", new double[]{-60, 60});
        bounds.put("apparentTemp", new double[]{-70, 70});
        bounds.put("humidity", new double[]{0, 100});
        bounds.put("windSpeed", new double[]{0, 200});
        bounds.put("pressure", new double[]{800, 1100});
        bounds.put("precipitation", new double[]{0, 500});
        bounds.put("precipProb", new double[]{0, 100});
        return Collections.unmodifiableMap(bounds);
    }

    private static Map<String, String> createDefaults() {
        Map<String, String> defaults = new LinkedHashMap<>();
        defaults.put("temperature", scale("fixed", new String[][]{
                {"-20", "#1e3a8a"}, {"-10", "#2563eb"}, {"0", "#0e9aa7"},
                {"10", "#2fa05f"}, {"20", "#fbbf24"}, {"30", "#fb923c"}, {"40", "#dc2626"}
        }));
        defaults.put("apparentTemp", scale("fixed", new String[][]{
                {"-25", "#1e3a8a"}, {"-15", "#2563eb"}, {"-5", "#0e9aa7"},
                {"5", "#2fa05f"}, {"15", "#fbbf24"}, {"25", "#fb923c"}, {"35", "#dc2626"}
        }));
        defaults.put("humidity", scale("fixed", new String[][]{
                {"0", "#8c6d46"}, {"20", "#b59a6b"}, {"40", "#c9c77a"},
                {"60", "#7cc576"}, {"80", "#2fa05f"}, {"100", "#0e7a5f"}
        }));
        defaults.put("windSpeed", scale("fixed", new String[][]{
                {"0", "#2fa05f"}, {"5", "#9bd03c"}, {"10", "#fbbf24"},
                {"20", "#fb923c"}, {"30", "#dc2626"}, {"50", "#7f1d1d"}
        }));
        defaults.put("pressure", scale("fixed", new String[][]{
                {"950", "#1e3a8a"}, {"980", "#2563eb"}, {"1000", "#0e9aa7"},
                {"1010", "#e2e8f0"}, {"1020", "#fbbf24"}, {"1030", "#fb923c"}, {"1050", "#dc2626"}
        }));
        defaults.put("precipitation", scale("fixed", new String[][]{
                {"0", "#1e5aa8"}, {"5", "#0e9aa7"}, {"10", "#2fa05f"},
                {"25", "#fbbf24"}, {"50", "#fb923c"}, {"100", "#dc2626"}
        }));
        defaults.put("precipProb", scale("fixed", new String[][]{
                {"0", "#1e5aa8"}, {"20", "#0e9aa7"}, {"40", "#7ee0c8"},
                {"60", "#fbbf24"}, {"80", "#fb923c"}, {"100", "#dc2626"}
        }));
        return Collections.unmodifiableMap(defaults);
    }

    private static String scale(String mode, String[][] stops) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("version", VERSION);
        root.put("mode", mode);
        ArrayNode array = root.putArray("stops");
        for (String[] stop : stops) {
            ObjectNode node = array.addObject();
            node.put("value", Double.parseDouble(stop[0]));
            node.put("color", stop[1]);
        }
        root.put("interpolation", "linear");
        root.put("noDataColor", NO_DATA_COLOR);
        try {
            return MAPPER.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("内置色卡配置构建失败", e);
        }
    }
}
