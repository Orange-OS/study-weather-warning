package com.example.weatherwarning.service;

import com.example.weatherwarning.client.EcmwfGridClient;
import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.entity.GridSource;
import com.example.weatherwarning.model.GribField;
import com.example.weatherwarning.model.MergeOutcome;
import com.example.weatherwarning.util.GridTimes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.BufferedOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * GRIB2 合并器：把同一起报下不同预报时效、不同要素的 grib2 串成一个文件。
 *
 * <p>GRIB2 本身是「多消息容器」：一个文件里可以顺序排列任意多条 GRIB...7777 消息，
 * 所以合并就是把消息按「时效升序」依次写进同一个文件。合并后的文件
 * ecCodes / wgrib2 / NetCDF-Java 都能直接读，按 step 取任意时效。</p>
 *
 * <p>要素过滤走相邻的 .index：只下载选中的场，用 Range 请求跳过其余字节；
 * 224 字节的空占位场（0 时刻的累积量）直接丢弃。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GribMerger {

    /** 空占位场的字节上限（ECMWF 对 0 时刻累积量只写一个空消息，实测 224 字节） */
    private static final int EMPTY_FIELD_BYTES = 1024;
    private static final DateTimeFormatter DIR_FMT = DateTimeFormatter.ofPattern("yyyyMMdd_HH");
    private static final DateTimeFormatter STAMP_FMT = DateTimeFormatter.ofPattern("yyyyMMddHH");

    private final GridProperties properties;
    private final EcmwfGridClient client;

    /**
     * 合并某个起报的全部时效，落盘后返回结果。
     *
     * @param steps 时效列表（升序）
     */
    public MergeOutcome merge(GridSource source, LocalDateTime init, List<Integer> steps) throws IOException {
        Path target = resolveTarget(source, init);
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");

        Set<String> wanted = parseParams(source.getParamCodes());
        MessageDigest digest = newSha256();

        int fieldCount = 0;
        int done = 0;
        try (OutputStream fileOut = Files.newOutputStream(tmp,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            DigestOutputStream out = new DigestOutputStream(new BufferedOutputStream(fileOut, 1 << 16), digest);
            for (Integer step : steps) {
                fieldCount += appendStep(source, init, step, wanted, out);
                done++;
                if (done % 10 == 0 || done == steps.size()) {
                    out.flush();
                    log.info("[{}] 起报 {} 合并进度 {}/{} 步，已写 {}",
                            source.getSourceCode(), GridTimes.describe(init), done, steps.size(),
                            mib(Files.size(tmp)));
                }
            }
            out.flush();
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }

        long size = Files.size(tmp);
        if (size <= 0) {
            Files.deleteIfExists(tmp);
            throw new IOException("合并结果为空文件：" + target);
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);

        MergeOutcome outcome = new MergeOutcome();
        outcome.setFilePath(target.toString());
        outcome.setFileName(target.getFileName().toString());
        outcome.setFileSize(size);
        outcome.setFieldCount(fieldCount);
        outcome.setChecksum(toHex(digest.digest()));
        log.info("[{}] 起报 {} 合并完成：{} 步 / {} 场 / {} -> {}",
                source.getSourceCode(), GridTimes.describe(init), steps.size(), fieldCount, mib(size), target);
        return outcome;
    }

    /**
     * 人类可读的体积：小于 1 MB 用 KB，避免「已写 0 MB」这种误导。
     */
    private String mib(long bytes) {
        if (bytes < 1024 * 1024) {
            return String.format("%.0f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /**
     * 合并后的落盘路径：rootDir/源目录/yyyyMMdd_HH/源编码_起报_resol_stream_type.grib2
     */
    public Path resolveTarget(GridSource source, LocalDateTime init) {
        Path base = Paths.get(properties.getRootDir()).toAbsolutePath().normalize();
        Path dir = base.resolve(source.effectiveStorageDir()).resolve(init.format(DIR_FMT));
        String name = String.format("%s_%sz_%s_%s_%s.grib2",
                source.getSourceCode(), init.format(STAMP_FMT),
                source.getResolution(), source.getStream(), source.getDataType());
        return dir.resolve(name);
    }

    /**
     * 追加一个时效的所有分层文件，返回写入的场数。
     */
    private int appendStep(GridSource source, LocalDateTime init, int step, Set<String> wanted, OutputStream out)
            throws IOException {
        int fields = 0;
        for (String levelFile : source.levelFileList()) {
            String dataUrl = client.stepFileUrl(source, init, step, levelFile, false);
            String indexUrl = client.stepFileUrl(source, init, step, levelFile, true);

            List<GribField> all;
            try {
                all = client.fetchIndex(indexUrl);
            } catch (FileNotFoundException e) {
                // 该时效还没出来（或已过保留期）：跳过，不让整轮失败
                log.warn("[{}] 起报 {} 时效 {}h 缺少索引，该时效被跳过",
                        source.getSourceCode(), GridTimes.describe(init), step);
                continue;
            }

            if (wanted.isEmpty()) {
                client.copyWhole(dataUrl, out);
                fields += all.size();
                continue;
            }

            List<GribField> selected = new ArrayList<>();
            for (GribField field : all) {
                if (field.getLength() <= EMPTY_FIELD_BYTES) {
                    continue;
                }
                if (field.getParam() != null && wanted.contains(field.getParam().toLowerCase(Locale.ROOT))) {
                    selected.add(field);
                }
            }
            if (selected.isEmpty()) {
                log.debug("[{}] 起报 {} 时效 {}h 没有命中要素，跳过",
                        source.getSourceCode(), GridTimes.describe(init), step);
                continue;
            }
            fields += selected.size();
            for (long[] segment : coalesce(selected)) {
                client.copyRange(dataUrl, segment[0], segment[1] - segment[0] + 1, out);
            }
        }
        return fields;
    }

    /**
     * 把选中的场按字节区间合并成尽量少的连续段，减少请求次数。
     */
    private List<long[]> coalesce(List<GribField> fields) {
        List<GribField> sorted = new ArrayList<>(fields);
        sorted.sort(Comparator.comparingLong(GribField::getOffset));
        List<long[]> segments = new ArrayList<>();
        long start = -1;
        long end = -1;
        for (GribField field : sorted) {
            long s = field.getOffset();
            long e = field.getOffset() + field.getLength() - 1;
            if (start < 0) {
                start = s;
                end = e;
            } else if (s <= end + 1) {
                end = Math.max(end, e);
            } else {
                segments.add(new long[]{start, end});
                start = s;
                end = e;
            }
        }
        if (start >= 0) {
            segments.add(new long[]{start, end});
        }
        return segments;
    }

    /**
     * 解析要素配置：空、*、ALL 都表示全量。
     */
    private Set<String> parseParams(String paramCodes) {
        Set<String> params = new HashSet<>();
        if (!StringUtils.hasText(paramCodes)) {
            return params;
        }
        String text = paramCodes.trim();
        if ("*".equals(text) || "ALL".equalsIgnoreCase(text)) {
            return params;
        }
        for (String item : text.split(",")) {
            String code = item.trim();
            if (!code.isEmpty()) {
                params.add(code.toLowerCase(Locale.ROOT));
            }
        }
        return params;
    }

    private MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 不支持 SHA-256", e);
        }
    }

    private String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
