package com.example.weatherwarning.client;

import com.example.weatherwarning.config.WeatherProperties;
import com.example.weatherwarning.enums.GridVariableEnum;
import com.example.weatherwarning.model.GridSample;
import com.example.weatherwarning.model.GridSpec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 格点客户端：一次请求携带多组 latitude/longitude，把整片网格抓回来。
 *
 * <p>两条数据形态，同一个 endpoint、不同参数：</p>
 * <ul>
 *     <li>{@link #fetchAll} → {@code current}：一个格点一个值，得到「实况场」（写 weather_grid）；</li>
 *     <li>{@link #fetchHourly} → {@code hourly}：一个格点一条时间序列，
 *         得到「起报时次 × 有效时次」的预报场（写 weather_grid_forecast）。</li>
 * </ul>
 *
 * <p>Open-Meteo 的多坐标请求返回 JSON <b>数组</b>（单个坐标时返回对象），
 * 数组顺序与请求顺序一致，因此这里按批次下标回填，不做任何猜测。</p>
 *
 * @see <a href="https://open-meteo.com/en/docs">Open-Meteo API 文档</a>
 */
@Slf4j
@Component
public class OpenMeteoGridClient {

    /** 上游限流返回 429 + "Minutely API request limit exceeded"，Spring 会包成 HttpClientErrorException */
    private static final Pattern RATE_LIMIT = Pattern.compile("429|Too Many Requests|Minutely API request limit",
            Pattern.CASE_INSENSITIVE);

    private final RestTemplate gridRestTemplate;
    private final RestTemplate forecastGridRestTemplate;
    private final WeatherProperties properties;
    private final ObjectMapper objectMapper;

    public OpenMeteoGridClient(@Qualifier("gridRestTemplate") RestTemplate gridRestTemplate,
                               @Qualifier("forecastGridRestTemplate") RestTemplate forecastGridRestTemplate,
                               WeatherProperties properties,
                               ObjectMapper objectMapper) {
        this.gridRestTemplate = gridRestTemplate;
        this.forecastGridRestTemplate = forecastGridRestTemplate;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /**
     * 抓取整片网格的实况（current）。返回列表与 {@link GridSpec} 的下标严格对齐，抓不到的点为 null。
     * <p>单批失败只影响该批（日志 WARN），不中断整轮。</p>
     */
    public List<GridSample> fetchAll(GridSpec spec, List<GridVariableEnum> variables) {
        WeatherProperties.Grid cfg = properties.getGrid();
        int total = spec.size();
        int chunkSize = Math.max(1, cfg.getChunkSize());
        List<GridSample> samples = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            samples.add(null);
        }

        long start = System.currentTimeMillis();
        int chunks = (total + chunkSize - 1) / chunkSize;
        int failedChunks = 0;
        int batchNo = 0;

        for (int from = 0; from < total; from += chunkSize) {
            int to = Math.min(total, from + chunkSize);
            batchNo++;
            try {
                List<GridSample> part = fetchBatch(spec, variables, from, to);
                for (int k = 0; k < part.size(); k++) {
                    samples.set(from + k, part.get(k));
                }
                log.debug("[grid] 第 {}/{} 批完成：点 {}~{}", batchNo, chunks, from, to - 1);
            } catch (Exception e) {
                failedChunks++;
                log.warn("[grid] 第 {}/{} 批（点 {}~{}）抓取失败：{}", batchNo, chunks, from, to - 1, e.getMessage());
            } finally {
                // 批间留空：连打 12 批会撞上游的每分钟限流窗口
                if (to < total) {
                    sleepQuietly(Math.max(0, cfg.getBatchIntervalMs()));
                }
            }
        }

        long valid = samples.stream().filter(Objects::nonNull).count();
        log.info("[grid] 格点抓取完成：{} 要素，{} 点，有效 {} 点，失败 {}/{} 批，耗时 {}ms",
                variables.size(), total, valid, failedChunks, chunks, System.currentTimeMillis() - start);
        return samples;
    }

    /**
     * 抓取整片网格的逐时次预报（hourly）。
     *
     * @return 有效时次（ISO 本地时间，升序）→ 与 {@link GridSpec} 下标对齐的点列表；某点缺测为 null
     */
    public LinkedHashMap<String, List<GridSample>> fetchHourly(GridSpec spec, List<GridVariableEnum> variables,
                                                               int forecastDays) {
        WeatherProperties.Grid.Forecast cfg = properties.getGrid().getForecast();
        int total = spec.size();
        int chunkSize = Math.max(1, cfg.getChunkSize());
        LinkedHashMap<String, List<GridSample>> byTime = new LinkedHashMap<>();

        long start = System.currentTimeMillis();
        int chunks = (total + chunkSize - 1) / chunkSize;
        int failedChunks = 0;
        int batchNo = 0;

        for (int from = 0; from < total; from += chunkSize) {
            int to = Math.min(total, from + chunkSize);
            batchNo++;
            try {
                Map<String, List<GridSample>> part = fetchHourlyBatch(spec, variables, forecastDays, from, to);
                for (Map.Entry<String, List<GridSample>> entry : part.entrySet()) {
                    List<GridSample> slots = byTime.get(entry.getKey());
                    if (slots == null) {
                        slots = new ArrayList<>(Collections.nCopies(total, (GridSample) null));
                        byTime.put(entry.getKey(), slots);
                    }
                    List<GridSample> partSlots = entry.getValue();
                    for (int k = 0; k < partSlots.size(); k++) {
                        slots.set(from + k, partSlots.get(k));
                    }
                }
                log.debug("[forecast-grid] 第 {}/{} 批完成：点 {}~{}", batchNo, chunks, from, to - 1);
            } catch (Exception e) {
                failedChunks++;
                log.warn("[forecast-grid] 第 {}/{} 批（点 {}~{}）抓取失败：{}",
                        batchNo, chunks, from, to - 1, e.getMessage());
            } finally {
                if (to < total) {
                    sleepQuietly(Math.max(0, cfg.getBatchIntervalMs()));
                }
            }
        }

        long validSlots = byTime.values().stream()
                .flatMap(List::stream)
                .filter(Objects::nonNull)
                .count();
        log.info("[forecast-grid] 预报抓取完成：{} 要素，{} 点，{} 个时次，有效格点 {} 个次，失败 {}/{} 批，耗时 {}ms",
                variables.size(), total, byTime.size(), validSlots, failedChunks, chunks,
                System.currentTimeMillis() - start);
        return byTime;
    }

    /**
     * 抓一个批次（from 含、to 不含）——实况。
     */
    private List<GridSample> fetchBatch(GridSpec spec, List<GridVariableEnum> variables, int from, int to) {
        String[] coords = buildCoordinates(spec, from, to);
        String url = buildUrl(coords[0], coords[1], variables);
        WeatherProperties.Grid cfg = properties.getGrid();
        String body = request(gridRestTemplate, url, from, to,
                Math.max(1, cfg.getMaxRetry()), Math.max(0, cfg.getRateLimitRetry()), cfg.getRateLimitWaitMs());
        return parse(body, spec, variables, from, to);
    }

    /**
     * 抓一个批次——逐时次预报。
     */
    private Map<String, List<GridSample>> fetchHourlyBatch(GridSpec spec, List<GridVariableEnum> variables,
                                                           int forecastDays, int from, int to) {
        String[] coords = buildCoordinates(spec, from, to);
        String url = buildHourlyUrl(coords[0], coords[1], variables, forecastDays);
        WeatherProperties.Grid.Forecast cfg = properties.getGrid().getForecast();
        String body = request(forecastGridRestTemplate, url, from, to,
                Math.max(1, cfg.getMaxRetry()), Math.max(0, cfg.getRateLimitRetry()), cfg.getRateLimitWaitMs());
        return parseHourly(body, spec, variables, from, to);
    }

    /**
     * 把批次里的坐标拼成两条逗号串（latitude / longitude 必须等长且顺序一致）。
     */
    private String[] buildCoordinates(GridSpec spec, int from, int to) {
        StringBuilder lats = new StringBuilder();
        StringBuilder lons = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (i > from) {
                lats.append(',');
                lons.append(',');
            }
            lats.append(spec.latOf(spec.rowOf(i)));
            lons.append(spec.lonOf(spec.colOf(i)));
        }
        return new String[]{lats.toString(), lons.toString()};
    }

    /**
     * 发请求并按配置重试，返回非空响应体。
     */
    private String request(RestTemplate template, String url, int from, int to,
                           int maxTry, int maxRateWait, long rateLimitWaitMs) {
        int rateWaits = 0;
        int tries = 0;
        RuntimeException lastError = null;

        while (tries < maxTry) {
            tries++;
            try {
                String body = template.getForObject(url, String.class);
                if (!StringUtils.hasText(body)) {
                    throw new WeatherFetchException("响应为空");
                }
                if (tries > 1) {
                    log.info("[grid] 点 {}~{} 第 {} 次尝试成功", from, to - 1, tries);
                }
                return body;
            } catch (RuntimeException e) {
                lastError = e;
                // 限流不能按「1s、2s」这种短退避硬撞，等满一个限流窗口再试，且不占用普通重试次数
                if (isRateLimited(e) && rateWaits < maxRateWait) {
                    rateWaits++;
                    log.warn("[grid] 点 {}~{} 触发上游限流，等待 {}s 后重试（限流重试 {}/{}）",
                            from, to - 1, rateLimitWaitMs / 1000, rateWaits, maxRateWait);
                    sleepQuietly(rateLimitWaitMs);
                    tries--;
                    continue;
                }
                log.warn("[grid] 点 {}~{} 第 {}/{} 次抓取失败：{}", from, to - 1, tries, maxTry, e.getMessage());
                if (tries < maxTry) {
                    sleepQuietly(1000L * tries);
                }
            }
        }
        throw new WeatherFetchException(
                "格点批次抓取失败（点 " + from + "~" + (to - 1) + "），已重试 " + maxTry + " 次", lastError);
    }

    private boolean isRateLimited(Throwable error) {
        Throwable cur = error;
        int depth = 0;
        while (cur != null && depth++ < 5) {
            String message = cur.getMessage();
            if (message != null && RATE_LIMIT.matcher(message).find()) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    /**
     * 解析实况响应：兼容「多坐标返回数组」和「单坐标返回对象」两种形态。
     */
    private List<GridSample> parse(String body, GridSpec spec, List<GridVariableEnum> variables,
                                   int from, int to) {
        List<JsonNode> nodes = readNodes(body, from, to);
        int expected = to - from;
        List<GridSample> out = new ArrayList<>(expected);
        for (int k = 0; k < expected; k++) {
            if (k >= nodes.size()) {
                out.add(null);
                continue;
            }
            JsonNode current = nodes.get(k).get("current");
            if (current == null || current.isNull()) {
                out.add(null);
                continue;
            }
            Map<String, Double> values = new HashMap<>(variables.size() * 2);
            for (GridVariableEnum variable : variables) {
                JsonNode field = current.get(variable.getCode());
                if (field != null && field.isNumber()) {
                    values.put(variable.getCode(), field.asDouble());
                }
            }
            if (values.isEmpty()) {
                out.add(null);
                continue;
            }
            int index = from + k;
            String time = current.hasNonNull("time") ? current.get("time").asText() : null;
            out.add(new GridSample(spec.latOf(spec.rowOf(index)), spec.lonOf(spec.colOf(index)), time, values));
        }
        return out;
    }

    /**
     * 解析逐时次响应：每个点一段 hourly.time 序列，转成「时次 → 该批次各点的值」。
     */
    private Map<String, List<GridSample>> parseHourly(String body, GridSpec spec, List<GridVariableEnum> variables,
                                                      int from, int to) {
        List<JsonNode> nodes = readNodes(body, from, to);
        int expected = to - from;
        Map<String, List<GridSample>> out = new LinkedHashMap<>();

        for (int k = 0; k < expected && k < nodes.size(); k++) {
            JsonNode hourly = nodes.get(k).get("hourly");
            if (hourly == null || hourly.isNull()) {
                continue;
            }
            JsonNode timeNode = hourly.get("time");
            if (timeNode == null || !timeNode.isArray()) {
                continue;
            }
            int index = from + k;
            double lat = spec.latOf(spec.rowOf(index));
            double lon = spec.lonOf(spec.colOf(index));
            for (int t = 0; t < timeNode.size(); t++) {
                String time = timeNode.get(t).asText();
                Map<String, Double> values = new HashMap<>(variables.size() * 2);
                for (GridVariableEnum variable : variables) {
                    JsonNode series = hourly.get(variable.getCode());
                    if (series != null && series.isArray() && t < series.size()) {
                        JsonNode value = series.get(t);
                        if (value.isNumber()) {
                            values.put(variable.getCode(), value.asDouble());
                        }
                    }
                }
                if (values.isEmpty()) {
                    continue;
                }
                List<GridSample> slots = out.get(time);
                if (slots == null) {
                    slots = new ArrayList<>(Collections.nCopies(expected, (GridSample) null));
                    out.put(time, slots);
                }
                slots.set(k, new GridSample(lat, lon, time, values));
            }
        }
        return out;
    }

    private List<JsonNode> readNodes(String body, int from, int to) {
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (Exception e) {
            throw new WeatherFetchException("格点响应解析失败：" + e.getMessage(), e);
        }
        List<JsonNode> nodes = new ArrayList<>();
        if (root.isArray()) {
            root.forEach(nodes::add);
        } else {
            nodes.add(root);
        }
        int expected = to - from;
        if (nodes.size() != expected) {
            log.warn("[grid] 点 {}~{} 预期 {} 个响应对象，实际 {} 个，按顺序截断",
                    from, to - 1, expected, nodes.size());
        }
        return nodes;
    }

    private String buildUrl(String lats, String lons, List<GridVariableEnum> variables) {
        WeatherProperties.Grid cfg = properties.getGrid();
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(properties.getApi().getBaseUrl())
                .path("/forecast")
                .queryParam("latitude", lats)
                .queryParam("longitude", lons)
                .queryParam("current", joinCodes(variables))
                .queryParam("timezone", cfg.getZone());
        if (StringUtils.hasText(cfg.getModel())) {
            builder.queryParam("models", cfg.getModel());
        }
        // build() 不做百分号编码，坐标里的逗号保持原样（这正是多坐标的语法）
        return builder.build().toUriString();
    }

    private String buildHourlyUrl(String lats, String lons, List<GridVariableEnum> variables, int forecastDays) {
        WeatherProperties.Grid cfg = properties.getGrid();
        WeatherProperties.Grid.Forecast forecast = cfg.getForecast();
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(properties.getApi().getBaseUrl())
                .path("/forecast")
                .queryParam("latitude", lats)
                .queryParam("longitude", lons)
                .queryParam("hourly", joinCodes(variables))
                .queryParam("forecast_days", forecastDays)
                .queryParam("timezone", forecast.getZone());
        if (StringUtils.hasText(forecast.getModel())) {
            builder.queryParam("models", forecast.getModel());
        }
        return builder.build().toUriString();
    }

    private String joinCodes(List<GridVariableEnum> variables) {
        StringBuilder codes = new StringBuilder();
        for (GridVariableEnum variable : variables) {
            if (codes.length() > 0) {
                codes.append(',');
            }
            codes.append(variable.getCode());
        }
        return codes.toString();
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
