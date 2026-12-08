package com.rpgjr.piggie.security;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.rpgjr.piggie.config.AppProperties;
import com.rpgjr.piggie.exception.ApiException;

/** Allows a limited number of login attempts per IP per minute. Kept in memory: fine for one server. */
@Component
public class LoginRateLimiter {

    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();
    private final int maxPerMinute;
    private final Clock clock;

    public LoginRateLimiter(AppProperties props, Clock clock) {
        this.maxPerMinute = props.login().ipMaxPerMinute();
        this.clock = clock;
    }

    public void check(String ip) {
        Instant now = clock.instant();
        Instant cutoff = now.minusSeconds(60);
        if (hits.size() > 1000) {
            hits.values().removeIf(q -> q.isEmpty() || q.peekLast().isBefore(cutoff));
        }
        Deque<Instant> queue = hits.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (queue) {
            while (!queue.isEmpty() && queue.peekFirst().isBefore(cutoff)) {
                queue.pollFirst();
            }
            if (queue.size() >= maxPerMinute) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                        "Too many attempts. Try again in a minute.");
            }
            queue.addLast(now);
        }
    }
}
