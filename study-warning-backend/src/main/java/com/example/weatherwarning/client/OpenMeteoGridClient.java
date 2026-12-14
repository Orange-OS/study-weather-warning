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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 格点场客户端：一次请求携带多组 latitude/longitude，把整片网格抓回来。
 *
 * <p>Open-Meteo 的多坐标请求返回 JSON <b>数组</b>（单个坐标时返回对象），
 * 数组顺序与请求顺序一致，因此这里按批次下标回填，不做任何猜测。</p>
 *
 * <p>请求量估算：0.05° 网格约 1120 点，chunkSize=100 → 每轮 12 次请求。
 * 免费额度约 1 万次/天，逐小时抓一轮约 288 次/天，余量充足。</p>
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
    private final WeatherProperties properties;
    private final ObjectMapper objectMapper;

    public OpenMeteoGridClient(@Qualifier("gridRestTemplate") RestTemplate gridRestTemplate,
                               WeatherProperties properties,
                               ObjectMapper objectMapper) {
        this.gridRestTemplate = gridRestTemplate;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /**
     * 抓取整片网格。返回列表与 {@link GridSpec} 的下标严格对齐，抓不到的点为 null。
     * <p>单批失败只影响该批（日志 WARN），不中断整轮。</p>
     */
    public List<GridSample> fetchAll(GridSpec spec, List<GridVariableEnum> variables) {
        int total = spec.size();
        int chunkSize = Math.max(1, properties.getGrid().getChunkSize());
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
                    sleepQuietly(Math.max(0, properties.getGrid().getBatchIntervalMs()));
                }
            }
        }

        long valid = samples.stream().filter(Objects::nonNull).count();
        log.info("[grid] 格点抓取完成：{} 要素，{} 点，有效 {} 点，失败 {}/{} 批，耗时 {}ms",
                variables.size(), total, valid, failedChunks, chunks, System.currentTimeMillis() - start);
        return samples;
    }

    /**
     * 抓一个批次（from 含、to 不含）。
     */
    private List<GridSample> fetchBatch(GridSpec spec, List<GridVariableEnum> variables, int from, int to) {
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

        String url = buildUrl(lats, lons, variables);
        String body = request(url, from, to);
        return parse(body, spec, variables, from, to);
    }

    /**
     * 发请求并按配置重试，返回非空响应体。
     */
    private String request(String url, int from, int to) {
        int maxTry = Math.max(1, properties.getGrid().getMaxRetry());
        int maxRateWait = Math.max(0, properties.getGrid().getRateLimitRetry());
        int rateWaits = 0;
        int tries = 0;
        RuntimeException lastError = null;

        while (tries < maxTry) {
            tries++;
            try {
                String body = gridRestTemplate.getForObject(url, String.class);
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
                    long wait = properties.getGrid().getRateLimitWaitMs();
                    log.warn("[grid] 点 {}~{} 触发上游限流，等待 {}s 后重试（限流重试 {}/{}）",
                            from, to - 1, wait / 1000, rateWaits, maxRateWait);
                    sleepQuietly(wait);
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
     * 解析响应：兼容「多坐标返回数组」和「单坐标返回对象」两种形态。
     */
    private List<GridSample> parse(String body, GridSpec spec, List<GridVariableEnum> variables,
                                   int from, int to) {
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
            log.warn("[grid] 点 {}~{} 预期 {} 个响应对象，实际 {} 个，按顺序截断", from, to - 1, expected, nodes.size());
        }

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

    private String buildUrl(StringBuilder lats, StringBuilder lons, List<GridVariableEnum> variables) {
        WeatherProperties.Grid cfg = properties.getGrid();
        StringBuilder codes = new StringBuilder();
        for (GridVariableEnum variable : variables) {
            if (codes.length() > 0) {
                codes.append(',');
            }
            codes.append(variable.getCode());
        }

        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(properties.getApi().getBaseUrl())
                .path("/forecast")
                .queryParam("latitude", lats.toString())
                .queryParam("longitude", lons.toString())
                .queryParam("current", codes.toString())
                .queryParam("timezone", cfg.getZone());
        if (StringUtils.hasText(cfg.getModel())) {
            builder.queryParam("models", cfg.getModel());
        }
        // build() 不做百分号编码，坐标里的逗号保持原样（这正是多坐标的语法）
        return builder.build().toUriString();
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
