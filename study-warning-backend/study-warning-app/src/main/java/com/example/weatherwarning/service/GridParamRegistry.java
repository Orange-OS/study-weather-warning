package com.example.weatherwarning.service;

import com.example.weatherwarning.model.GridParamSpec;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 网格叠加支持的要素白名单。
 *
 * <p>这里只登记有连续数值场、且 ECMWF 开放数据里能按短名唯一取到的要素。
 * 单位换算以 ECMWF GRIB 实际单位为准：温度 K、气压 Pa、风 m/s、降水 m 或 m/s。</p>
 */
@Component
public class GridParamRegistry {

    private static final Map<String, GridParamSpec> PARAMS;

    static {
        Map<String, GridParamSpec> map = new LinkedHashMap<>();
        map.put("2t", new GridParamSpec("2t", "2米气温", "℃", 1, -273.15, 1));
        map.put("2d", new GridParamSpec("2d", "2米露点", "℃", 1, -273.15, 1));
        map.put("mn2t6", new GridParamSpec("mn2t6", "6h最低温", "℃", 1, -273.15, 1));
        map.put("mx2t6", new GridParamSpec("mx2t6", "6h最高温", "℃", 1, -273.15, 1));
        map.put("tp", new GridParamSpec("tp", "总降水", "mm", 1000, 0, 1));
        map.put("tprate", new GridParamSpec("tprate", "降水率", "mm/h", 3600000, 0, 2));
        map.put("10u", new GridParamSpec("10u", "10米U风", "km/h", 3.6, 0, 1));
        map.put("10v", new GridParamSpec("10v", "10米V风", "km/h", 3.6, 0, 1));
        map.put("10fg6", new GridParamSpec("10fg6", "10米6h最大阵风", "km/h", 3.6, 0, 1));
        map.put("msl", new GridParamSpec("msl", "海平面气压", "hPa", 0.01, 0, 1));
        map.put("mucape", new GridParamSpec("mucape", "对流有效位能", "J/kg", 1, 0, 1));
        PARAMS = Collections.unmodifiableMap(map);
    }

    public GridParamSpec find(String code) {
        return code == null ? null : PARAMS.get(code.trim());
    }
}
