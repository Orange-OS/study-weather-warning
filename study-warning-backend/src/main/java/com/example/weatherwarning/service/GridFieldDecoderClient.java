package com.example.weatherwarning.service;

import com.example.weatherwarning.dto.GribFieldResponse;
import com.example.weatherwarning.model.GridBounds;
import com.example.weatherwarning.model.GridParamSpec;

/**
 * 网格文件解码适配层：Java 只做台账、校验与单位换算，GRIB2 解码交给网格服务。
 */
public interface GridFieldDecoderClient {

    GribFieldResponse decode(String relativePath, GridParamSpec spec, int step, GridBounds bounds);
}
