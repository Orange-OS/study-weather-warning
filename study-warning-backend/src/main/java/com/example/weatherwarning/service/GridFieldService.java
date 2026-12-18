package com.example.weatherwarning.service;

import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.dto.GridFieldView;
import com.example.weatherwarning.dto.GribFieldResponse;
import com.example.weatherwarning.entity.WeatherGridFile;
import com.example.weatherwarning.mapper.WeatherGridFileMapper;
import com.example.weatherwarning.model.GridBounds;
import com.example.weatherwarning.model.GridParamSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * 网格场查询：校验台账与参数，调用解码服务，换算单位并做有界缓存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GridFieldService {

    private static final int CACHE_SIZE = 32;
    private static final int MAX_CONCURRENT_DECODES = 2;

    private final WeatherGridFileMapper fileMapper;
    private final GridProperties properties;
    private final GridStepService stepService;
    private final GridParamRegistry paramRegistry;
    private final GridFieldDecoderClient decoderClient;

    private final Map<String, GridFieldView> cache = Collections.synchronizedMap(
            new LinkedHashMap<String, GridFieldView>(CACHE_SIZE * 2, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, GridFieldView> eldest) {
                    return size() > CACHE_SIZE;
                }
            });
    private final Semaphore decodeSlots = new Semaphore(MAX_CONCURRENT_DECODES);

    public GridFieldView field(Long fileId, String paramCode, Integer step, String bboxText) {
        if (fileId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少 fileId");
        }
        WeatherGridFile file = fileMapper.selectById(fileId);
        if (file == null || !WeatherGridFile.STATUS_READY.equals(file.getStatus())
                || file.getInitTime() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "网格文件不存在或尚未就绪");
        }
        GridParamSpec spec = paramRegistry.find(paramCode);
        if (spec == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "该要素暂不支持网格叠加");
        }
        if (!paramAllowed(file, spec.getCode())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "该文件不包含所选要素");
        }
        if (step == null || !stepService.allows(file, step)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "该文件不包含所选时效");
        }
        GridBounds bounds;
        try {
            bounds = GridBounds.parse(bboxText);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }

        Path root = Paths.get(properties.getRootDir()).toAbsolutePath().normalize();
        Path path = resolveFilePath(file, root);
        long modified;
        long size;
        try {
            modified = Files.getLastModifiedTime(path).toMillis();
            size = Files.size(path);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "网格文件已不存在");
        }
        String key = path + "|" + modified + "|" + size + "|" + spec.getCode() + "|" + step + "|"
                + bounds.describe();
        GridFieldView cached = cache.get(key);
        if (cached != null) {
            return cached;
        }

        String relativePath = root.relativize(path).toString().replace('\\', '/');
        GribFieldResponse raw;
        boolean acquired = false;
        try {
            acquired = decodeSlots.tryAcquire(15, TimeUnit.SECONDS);
            if (!acquired) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "网格解码任务繁忙，请稍后重试");
            }
            raw = decoderClient.decode(relativePath, spec, step, bounds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "网格解码任务被中断");
        } finally {
            if (acquired) {
                decodeSlots.release();
            }
        }

        GridFieldView view = convert(file, spec, step, raw);
        cache.put(key, view);
        return view;
    }

    private boolean paramAllowed(WeatherGridFile file, String code) {
        String raw = file.getParamCodes();
        if (!StringUtils.hasText(raw) || "*".equals(raw.trim())) {
            return true;
        }
        for (String item : raw.split(",")) {
            if (code.equals(item.trim())) {
                return true;
            }
        }
        return false;
    }

    private Path resolveFilePath(WeatherGridFile file, Path root) {
        if (!StringUtils.hasText(file.getFilePath())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "网格文件路径为空");
        }
        Path path = Paths.get(file.getFilePath());
        if (!path.isAbsolute()) {
            path = root.resolve(path);
        }
        path = path.toAbsolutePath().normalize();
        if (!path.startsWith(root)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "网格文件路径超出数据目录");
        }
        if (!Files.isRegularFile(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "网格文件已不存在");
        }
        return path;
    }

    private GridFieldView convert(WeatherGridFile file, GridParamSpec spec, int step, GribFieldResponse raw) {
        if (raw == null || raw.getValues() == null || raw.getNx() <= 0 || raw.getNy() <= 0
                || raw.getValues().size() != raw.getNx() * raw.getNy()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "网格解码服务返回了无效的场数据");
        }
        List<Double> converted = new ArrayList<>(raw.getValues().size());
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        int valid = 0;
        for (Double value : raw.getValues()) {
            if (value == null || Double.isNaN(value) || Double.isInfinite(value)) {
                converted.add(null);
                continue;
            }
            double out = round3(value * spec.getScale() + spec.getOffset());
            converted.add(out);
            min = Math.min(min, out);
            max = Math.max(max, out);
            valid++;
        }
        GridFieldView view = new GridFieldView();
        view.setFileId(file.getId());
        view.setSourceCode(file.getSourceCode());
        view.setSourceName(file.getSourceName());
        view.setParam(spec.getCode());
        view.setLabel(spec.getLabel());
        view.setUnit(spec.getUnit());
        view.setInitTime(file.getInitTime());
        view.setStep(step);
        view.setValidTime(file.getInitTime().plusHours(step));
        view.setNx(raw.getNx());
        view.setNy(raw.getNy());
        view.setWest(raw.getWest());
        view.setSouth(raw.getSouth());
        view.setEast(raw.getEast());
        view.setNorth(raw.getNorth());
        view.setDlon(raw.getDlon());
        view.setDlat(raw.getDlat());
        view.setValues(converted);
        view.setMin(valid > 0 ? min : null);
        view.setMax(valid > 0 ? max : null);
        view.setValidCount(valid);
        return view;
    }

    private double round3(double value) {
        return Math.round(value * 1000d) / 1000d;
    }
}
