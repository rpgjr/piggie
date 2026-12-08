package com.rpgjr.piggie.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.config.AppProperties;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.model.dto.auth.AuthUser;

class JwtServiceTest {

    private final AuthUser user = new AuthUser(7L, "ana", Role.CREATOR, false);

    @Test
    void validTokenGivesBackTheUserId() {
        JwtService jwt = new JwtService(TestSupport.props(), TestSupport.clockAt("2026-11-30T00:00:00Z"));
        assertThat(jwt.parseUserId(jwt.issue(user))).contains(7L);
    }

    @Test
    void expiredTokenIsRejected() {
        Clock issuedAt = TestSupport.clockAt("2026-11-30T00:00:00Z");
        Clock later = Clock.offset(issuedAt, Duration.ofMinutes(16));
        String token = new JwtService(TestSupport.props(), issuedAt).issue(user);
        assertThat(new JwtService(TestSupport.props(), later).parseUserId(token)).isEmpty();
    }

    @Test
    void tamperedOrForeignTokenIsRejected() {
        Clock clock = TestSupport.clockAt("2026-11-30T00:00:00Z");
        JwtService jwt = new JwtService(TestSupport.props(), clock);
        String token = jwt.issue(user);
        assertThat(jwt.parseUserId(token.substring(0, token.length() - 3) + "abc")).isEmpty();
        assertThat(jwt.parseUserId("not-a-token")).isEmpty();

        AppProperties other = new AppProperties("Asia/Manila", new AppProperties.Jwt("another-secret-another-secret-12345", 15),
                null, null, null, null);
        assertThat(new JwtService(other, clock).parseUserId(token)).isEmpty();
    }

    @Test
    void shortSecretFailsAtStartup() {
        AppProperties weak = new AppProperties("Asia/Manila", new AppProperties.Jwt("short", 15), null, null, null, null);
        assertThatThrownBy(() -> new JwtService(weak, Clock.systemUTC())).isInstanceOf(IllegalStateException.class);
        assertThat(Instant.now()).isNotNull();
    }
}
