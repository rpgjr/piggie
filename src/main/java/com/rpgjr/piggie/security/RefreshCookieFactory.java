package com.rpgjr.piggie.security;

import java.time.Duration;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.rpgjr.piggie.config.AppProperties;

/** Builds the httpOnly cookie that carries the refresh token. It is only sent to /api/auth. */
@Component
public class RefreshCookieFactory {

    public static final String NAME = "piggie_refresh";

    private final AppProperties props;

    public RefreshCookieFactory(AppProperties props) {
        this.props = props;
    }

    public ResponseCookie create(String refreshToken) {
        return base(refreshToken).maxAge(Duration.ofDays(props.refresh().ttlDays())).build();
    }

    public ResponseCookie clear() {
        return base("").maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(props.cookie().secure())
                .sameSite(props.cookie().sameSite())
                .path("/api/auth");
    }
}
