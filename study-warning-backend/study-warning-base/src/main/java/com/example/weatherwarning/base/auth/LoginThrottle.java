package com.example.weatherwarning.base.auth;

import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单实例登录失败限流。仅保存最近一个窗口内的失败时间，重启后清空。
 */
@Component
@RequiredArgsConstructor
public class LoginThrottle {

    private final AuthProperties properties;
    private final Clock clock;
    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    public synchronized void checkAllowed(String key) {
        Deque<Instant> attempts = failures.get(key);
        if (attempts == null) {
            return;
        }
        prune(attempts);
        if (attempts.size() >= properties.getMaxLoginFailures()) {
            throw ApiException.tooManyRequests("登录失败次数过多，请稍后再试");
        }
    }

    public synchronized void recordFailure(String key) {
        Deque<Instant> attempts = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
        prune(attempts);
        attempts.addLast(clock.instant());
        if (attempts.size() >= properties.getMaxLoginFailures()) {
            // 达到阈值后保留窗口内的记录，checkAllowed 会持续拒绝，直到最早一次失败过期。
            prune(attempts);
        }
    }

    public synchronized void clear(String key) {
        failures.remove(key);
    }

    private void prune(Deque<Instant> attempts) {
        Instant threshold = clock.instant().minusSeconds(properties.getLoginFailureWindowSeconds());
        while (!attempts.isEmpty() && attempts.peekFirst().isBefore(threshold)) {
            attempts.removeFirst();
        }
    }
}
