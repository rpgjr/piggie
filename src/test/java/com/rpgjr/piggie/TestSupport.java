package com.rpgjr.piggie;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import com.rpgjr.piggie.config.AppProperties;

public final class TestSupport {

    public static final String SECRET = "test-secret-test-secret-test-secret-123";

    private TestSupport() {
    }

    public static AppProperties props() {
        return new AppProperties("Asia/Manila",
                new AppProperties.Jwt(SECRET, 15),
                new AppProperties.Refresh(14),
                new AppProperties.Cookie(false, "Lax"),
                new AppProperties.Login(5, 15, 10),
                new AppProperties.Admin("", "", false));
    }

    public static Clock clockAt(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneId.of("Asia/Manila"));
    }
}
