package com.example.weatherwarning.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.entity.WeatherLocation;
import com.example.weatherwarning.mapper.WeatherLocationMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

/**
 * 采集站点管理接口。
 *
 * <p>GET  /api/weather/stations              全部站点（含停用）
 * <p>POST /api/weather/stations              新增站点
 * <p>PUT  /api/weather/stations/{id}         修改站点
 * <p>PUT  /api/weather/stations/{id}/enabled 启用/停用站点</p>
 */
@RestController
@RequestMapping("/api/weather/stations")
@RequiredArgsConstructor
public class WeatherStationController {

    private final WeatherLocationMapper locationMapper;

    @GetMapping
    @SaCheckPermission("weather:station:query")
    public List<WeatherLocation> list() {
        return locationMapper.selectList(Wrappers.<WeatherLocation>lambdaQuery()
                .orderByAsc(WeatherLocation::getSortNo)
                .orderByAsc(WeatherLocation::getCode));
    }

    @PostMapping
    @SaCheckPermission("weather:station:create")
    public WeatherLocation create(@RequestBody StationRequest request) {
        validate(request);
        String code = request.getCode().trim();
        if (locationMapper.selectCount(Wrappers.<WeatherLocation>lambdaQuery()
                .eq(WeatherLocation::getCode, code)) > 0) {
            throw ApiException.badRequest("点位编码已存在");
        }
        WeatherLocation entity = new WeatherLocation();
        entity.setCode(code);
        apply(entity, request);
        locationMapper.insert(entity);
        return locationMapper.selectById(entity.getId());
    }

    @PutMapping("/{id}")
    @SaCheckPermission("weather:station:update")
    public WeatherLocation update(@PathVariable Long id, @RequestBody StationRequest request) {
        WeatherLocation existing = requireStation(id);
        validate(request);
        String code = request.getCode().trim();
        if (!existing.getCode().equals(code)) {
            throw ApiException.badRequest("点位编码创建后不可修改");
        }
        apply(existing, request);
        locationMapper.updateById(existing);
        return locationMapper.selectById(id);
    }

    @PutMapping("/{id}/enabled")
    @SaCheckPermission("weather:station:update")
    public WeatherLocation setEnabled(@PathVariable Long id, @RequestBody EnabledRequest request) {
        WeatherLocation existing = requireStation(id);
        if (request == null || request.getEnabled() == null
                || (request.getEnabled() != 0 && request.getEnabled() != 1)) {
            throw ApiException.badRequest("启用状态只能是 0 或 1");
        }
        existing.setEnabled(request.getEnabled());
        locationMapper.updateById(existing);
        return locationMapper.selectById(id);
    }

    private WeatherLocation requireStation(Long id) {
        WeatherLocation station = locationMapper.selectById(id);
        if (station == null) {
            throw ApiException.notFound("站点不存在");
        }
        return station;
    }

    private void validate(StationRequest request) {
        if (request == null) {
            throw ApiException.badRequest("站点信息不能为空");
        }
        String code = request.getCode() == null ? "" : request.getCode().trim();
        if (!code.matches("^[A-Za-z0-9_-]{1,32}$")) {
            throw ApiException.badRequest("点位编码只能包含字母、数字、下划线或短横线，且不超过 32 位");
        }
        if (!StringUtils.hasText(request.getName())) {
            throw ApiException.badRequest("请输入站点名称");
        }
        if (request.getName().trim().length() > 64) {
            throw ApiException.badRequest("站点名称不能超过 64 个字符");
        }
        if (request.getLatitude() == null
                || request.getLatitude().compareTo(BigDecimal.valueOf(-90)) < 0
                || request.getLatitude().compareTo(BigDecimal.valueOf(90)) > 0) {
            throw ApiException.badRequest("纬度必须在 -90 到 90 之间");
        }
        if (request.getLongitude() == null
                || request.getLongitude().compareTo(BigDecimal.valueOf(-180)) < 0
                || request.getLongitude().compareTo(BigDecimal.valueOf(180)) > 0) {
            throw ApiException.badRequest("经度必须在 -180 到 180 之间");
        }
        if (request.getEnabled() != null && request.getEnabled() != 0 && request.getEnabled() != 1) {
            throw ApiException.badRequest("启用状态只能是 0 或 1");
        }
    }

    private void apply(WeatherLocation entity, StationRequest request) {
        entity.setName(request.getName().trim());
        entity.setProvince(trimToNull(request.getProvince()));
        entity.setCity(trimToNull(request.getCity()));
        entity.setLatitude(request.getLatitude());
        entity.setLongitude(request.getLongitude());
        entity.setTimezone(StringUtils.hasText(request.getTimezone())
                ? request.getTimezone().trim() : "Asia/Shanghai");
        if (request.getEnabled() != null) {
            entity.setEnabled(request.getEnabled());
        } else if (entity.getEnabled() == null) {
            entity.setEnabled(1);
        }
        entity.setSortNo(request.getSortNo() == null ? 0 : request.getSortNo());
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    @Data
    public static class StationRequest {
        private String code;
        private String name;
        private String province;
        private String city;
        private BigDecimal latitude;
        private BigDecimal longitude;
        private String timezone;
        private Integer enabled;
        private Integer sortNo;
    }

    @Data
    public static class EnabledRequest {
        private Integer enabled;
    }
}
