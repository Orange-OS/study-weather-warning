package com.example.weatherwarning.base.auth;

import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.config.AuthProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoginThrottleTest {

    @Test
    void blocksAfterConfiguredFailuresAndClearsOnSuccessOrPasswordChange() {
        AuthProperties properties = new AuthProperties();
        properties.setMaxLoginFailures(2);
        properties.setLoginFailureWindowSeconds(600);
        LoginThrottle throttle = new LoginThrottle(properties,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneId.of("UTC")));

        throttle.recordFailure("admin|127.0.0.1");
        throttle.recordFailure("admin|127.0.0.1");
        ApiException ex = assertThrows(ApiException.class,
                () -> throttle.checkAllowed("admin|127.0.0.1"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());

        throttle.clear("admin|127.0.0.1");
        assertDoesNotThrow(() -> throttle.checkAllowed("admin|127.0.0.1"));
    }
}
