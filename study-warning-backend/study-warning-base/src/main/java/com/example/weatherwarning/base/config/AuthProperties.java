package com.example.weatherwarning.base.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "auth")
public class AuthProperties {

    private long tokenTimeoutSeconds = 8 * 3600L;
    private long rememberTimeoutSeconds = 7 * 24 * 3600L;
    private int maxLoginFailures = 5;
    private long loginFailureWindowSeconds = 600;
}
