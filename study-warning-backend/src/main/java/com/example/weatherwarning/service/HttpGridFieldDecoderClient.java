package com.example.weatherwarning.service;

import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.dto.GribFieldResponse;
import com.example.weatherwarning.model.GridBounds;
import com.example.weatherwarning.model.GridParamSpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * 调用 Python 网格服务的 /api/v1/grib/field，按文件相对路径读取一个场。
 */
@Slf4j
@Component
public class HttpGridFieldDecoderClient implements GridFieldDecoderClient {

    private final GridProperties properties;
    private final RestTemplate restTemplate;

    public HttpGridFieldDecoderClient(GridProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getDecoderConnectTimeoutMs());
        factory.setReadTimeout(properties.getDecoderReadTimeoutMs());
        this.restTemplate = new RestTemplate(factory);
    }

    @Override
    public GribFieldResponse decode(String relativePath, GridParamSpec spec, int step, GridBounds bounds) {
        String base = properties.getDecoderUrl();
        if (base == null || base.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "网格解码服务地址未配置");
        }
        String url = base.replaceAll("/+$", "") + "/api/v1/grib/field";
        Map<String, Object> body = new HashMap<>();
        body.put("path", relativePath);
        body.put("shortName", spec.getCode());
        body.put("step", step);
        body.put("bbox", Arrays.asList(bounds.getWest(), bounds.getSouth(), bounds.getEast(), bounds.getNorth()));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        try {
            GribFieldResponse response = restTemplate.postForObject(
                    url, new HttpEntity<>(body, headers), GribFieldResponse.class);
            if (response == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "网格解码服务返回空响应");
            }
            return response;
        } catch (HttpStatusCodeException e) {
            HttpStatus status = e.getStatusCode();
            if (status == HttpStatus.NOT_FOUND) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该要素在此时次没有网格数据");
            }
            if (status == HttpStatus.UNPROCESSABLE_ENTITY) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "网格要素或查询范围不符合要求");
            }
            if (status == HttpStatus.PAYLOAD_TOO_LARGE) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "查询范围过密，请缩小 bbox");
            }
            if (status == HttpStatus.TOO_MANY_REQUESTS || status == HttpStatus.SERVICE_UNAVAILABLE) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "网格解码服务繁忙，请稍后重试");
            }
            log.warn("[grid] 解码服务返回 {}：{}", status.value(), e.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "网格解码服务处理失败");
        } catch (ResourceAccessException e) {
            log.warn("[grid] 解码服务连接失败：{}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "网格解码服务不可用");
        }
    }
}
