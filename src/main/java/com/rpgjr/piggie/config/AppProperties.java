package com.rpgjr.piggie.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(String timezone, Jwt jwt, Refresh refresh, Cookie cookie, Login login, Admin admin) {

    public record Jwt(String secret, int accessTtlMinutes) {
    }

    public record Refresh(int ttlDays) {
    }

    public record Cookie(boolean secure, String sameSite) {
    }

    public record Login(int maxFailedAttempts, int lockMinutes, int ipMaxPerMinute) {
    }

    public record Admin(String username, String passwordHash, boolean resetPassword) {
    }
}
