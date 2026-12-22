package com.example.weatherwarning.client;

import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.entity.GridSource;
import com.example.weatherwarning.model.GribField;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * ECMWF 开放数据客户端（原生 HttpURLConnection，不引第三方 HTTP 库）。
 *
 * <p>开放数据是一棵静态目录树，命名规则：</p>
 * <pre>
 * [ROOT]/{yyyymmdd}/{HH}z/{model}/{resol}/{stream}/{yyyymmddHH}0000-{step}h-{stream}-{type}[-{levtype}].{fmt}
 * </pre>
 *
 * <p>每个 grib2 旁边有同名 .index（JSON Lines），一行一个 GRIB 消息，带 _offset/_length：
 * 既可以用 Range 只取需要的要素，也可以用它判断某个起报是否已经发布完整。</p>
 *
 * @see <a href="https://data.ecmwf.int/forecasts">ECMWF open data</a>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EcmwfGridClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter HOUR_FMT = DateTimeFormatter.ofPattern("HH");
    private static final DateTimeFormatter STAMP_FMT = DateTimeFormatter.ofPattern("yyyyMMddHH");
    private static final int BUFFER = 64 * 1024;

    private final GridProperties properties;

    /**
     * 拼某个时效（某个分层文件）的 URL。
     *
     * @param levelFile 分层后缀（0p1 用 sfc / pl），空串表示不分层
     * @param index     true 返回 .index，false 返回 .grib2
     */
    public String stepFileUrl(GridSource source, LocalDateTime init, int step, String levelFile, boolean index) {
        StringBuilder sb = new StringBuilder(trimEnd(source.getBaseUrl()))
                .append('/').append(init.format(DATE_FMT))
                .append('/').append(init.format(HOUR_FMT)).append("z/")
                .append(source.getModel()).append('/')
                .append(source.getResolution()).append('/')
                .append(source.getStream()).append('/')
                .append(init.format(STAMP_FMT)).append("0000-")
                .append(step).append("h-")
                .append(source.getStream()).append('-')
                .append(source.getDataType());
        if (levelFile != null && !levelFile.isEmpty()) {
            sb.append('-').append(levelFile);
        }
        return sb.append('.').append(index ? "index" : "grib2").toString();
    }

    /**
     * 探活：该文件是否已发布。用 Range 取一个字节，200/206 视为存在，404 视为还没出来
     * （开放数据只保留约 4 天，过期同样是 404）。
     */
    public boolean exists(String url) {
        HttpURLConnection conn = null;
        boolean ok = false;
        try {
            conn = open(url, 0L, 0L);
            // 把 1 字节响应体读干净，连接才能回到 keep-alive 池被复用
            try (InputStream in = conn.getInputStream()) {
                while (in.read() >= 0) {
                    break;
                }
            }
            ok = true;
            return true;
        } catch (FileNotFoundException e) {
            return false;
        } catch (IOException e) {
            // 网络抖动时按「已发布」继续：真下不下来会在下载阶段暴露成 FAILED，下一轮重试
            log.warn("探活失败，按已发布继续：{} -> {}", url, e.getMessage());
            return true;
        } finally {
            release(conn, ok);
        }
    }

    /**
     * 读取索引文件，返回其中所有场记录。
     */
    public List<GribField> fetchIndex(String url) throws IOException {
        int maxTry = Math.max(1, properties.getMaxRetry());
        IOException last = null;
        for (int attempt = 1; attempt <= maxTry; attempt++) {
            HttpURLConnection conn = null;
            boolean ok = false;
            try {
                conn = open(url, -1L, -1L);
                try (InputStream in = conn.getInputStream()) {
                    ByteArrayOutputStream buffer = new ByteArrayOutputStream(64 * 1024);
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        buffer.write(buf, 0, n);
                    }
                    List<GribField> fields = parseIndex(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
                    ok = true;
                    return fields;
                }
            } catch (FileNotFoundException e) {
                throw e;
            } catch (IOException e) {
                last = e;
                log.warn("读取索引失败（第 {}/{} 次）：{} -> {}", attempt, maxTry, url, e.getMessage());
                if (attempt < maxTry) {
                    sleep(properties.getRetryBackoffMs() * attempt);
                }
            } finally {
                release(conn, ok);
            }
        }
        throw last != null ? last : new IOException("读取索引失败：" + url);
    }

    /**
     * 整文件顺序写入（不做要素过滤时用，一次请求拿全）。
     */
    public void copyWhole(String url, OutputStream out) throws IOException {
        copy(url, -1L, -1L, out);
    }

    /**
     * 按字节区间写入（要素过滤时用，只取选中的场）。
     */
    public void copyRange(String url, long offset, long length, OutputStream out) throws IOException {
        copy(url, offset, offset + length - 1, out);
    }

    /**
     * 下载一段字节并写入输出流。
     * <p>一旦已经写出字节再失败就直接抛错，让整轮合并作废：
     * 半截数据拼进 GRIB2 会让文件不可读，宁可整轮重来。</p>
     */
    private void copy(String url, long from, long to, OutputStream out) throws IOException {
        int maxTry = Math.max(1, properties.getMaxRetry());
        IOException last = null;
        for (int attempt = 1; attempt <= maxTry; attempt++) {
            long written = 0;
            HttpURLConnection conn = null;
            boolean ok = false;
            try {
                conn = open(url, from, to);
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[BUFFER];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        written += n;
                    }
                }
                out.flush();
                ok = true;
                return;
            } catch (FileNotFoundException e) {
                throw e;
            } catch (IOException e) {
                last = e;
                if (written > 0) {
                    throw new IOException("下载中断且已写入 " + written + " 字节，合并文件作废：" + url, e);
                }
                log.warn("下载失败（第 {}/{} 次）：{} -> {}", attempt, maxTry, url, e.getMessage());
                if (attempt < maxTry) {
                    sleep(properties.getRetryBackoffMs() * attempt);
                }
            } finally {
                release(conn, ok);
            }
        }
        throw last != null ? last : new IOException("下载失败：" + url);
    }

    /**
     * 连接释放策略：成功时只断开关联、不调 disconnect，把底层 socket 交回 keep-alive 池复用。
     * <p>一轮合并会产生几百次请求（每时效一个 index + 若干 Range 段），
     * 不复用连接就等于每个请求都重做一次 TLS 握手，实测能把 30 个时效拖到二十分钟以上。</p>
     */
    private void release(HttpURLConnection conn, boolean success) {
        if (conn == null) {
            return;
        }
        if (success) {
            // 正常情况下流已读到 EOF，此处不 disconnect，连接可被后续请求复用
            return;
        }
        try {
            conn.disconnect();
        } catch (RuntimeException ignore) {
            // 关闭失败不影响主流程
        }
    }

    private HttpURLConnection open(String url, Long from, Long to) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(properties.getConnectTimeout());
        conn.setReadTimeout(properties.getReadTimeout());
        conn.setInstanceFollowRedirects(true);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "study-weather-warning/1.0 (ECMWF open data)");
        // 关掉压缩：GRIB2 已经压过，再 gzip 只会让 Range 语义失效
        conn.setRequestProperty("Accept-Encoding", "identity");
        if (from != null && from >= 0) {
            conn.setRequestProperty("Range", "bytes=" + from + "-" + (to != null && to >= from ? to : ""));
        }
        int code = conn.getResponseCode();
        if (code == 404) {
            conn.disconnect();
            throw new FileNotFoundException("404 " + url);
        }
        if (code != 200 && code != 206) {
            conn.disconnect();
            throw new IOException("HTTP " + code + " " + url);
        }
        return conn;
    }

    private List<GribField> parseIndex(String text) throws IOException {
        List<GribField> fields = new ArrayList<>();
        for (String line : text.split("\n")) {
            String token = line.trim();
            if (token.isEmpty()) {
                continue;
            }
            JsonNode node = MAPPER.readTree(token);
            long offset = node.path("_offset").asLong(-1L);
            long length = node.path("_length").asLong(-1L);
            if (offset < 0 || length <= 0) {
                continue;
            }
            GribField field = new GribField();
            field.setParam(text(node, "param"));
            field.setLevtype(text(node, "levtype"));
            field.setLevelist(text(node, "levelist"));
            field.setOffset(offset);
            field.setLength(length);
            fields.add(field);
        }
        return fields;
    }

    private String text(JsonNode node, String name) {
        JsonNode value = node.get(name);
        return value == null || value.isNull() ? null : value.asText();
    }

    private String trimEnd(String url) {
        String value = url == null ? "" : url.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
