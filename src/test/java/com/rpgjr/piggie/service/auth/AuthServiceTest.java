package com.rpgjr.piggie.service.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.LoginRequest;
import com.rpgjr.piggie.model.dto.auth.SessionResult;
import com.rpgjr.piggie.model.entity.user.User;
import com.rpgjr.piggie.security.JwtService;
import com.rpgjr.piggie.security.LoginRateLimiter;
import com.rpgjr.piggie.service.user.UserService;

class AuthServiceTest {

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private UserService users;
    private RefreshTokenService tokens;
    private AuthService auth;
    private User ana;

    @BeforeEach
    void setUp() {
        var clock = TestSupport.clockAt("2026-11-30T00:00:00Z");
        users = mock(UserService.class);
        tokens = mock(RefreshTokenService.class);
        auth = new AuthService(users, tokens, new JwtService(TestSupport.props(), clock), encoder,
                new LoginRateLimiter(TestSupport.props(), clock));
        ana = new User();
        ana.setId(5L);
        ana.setUsername("ana");
        ana.setRole(Role.CREATOR);
        ana.setPasswordHash(encoder.encode("correct-horse-battery"));
    }

    private void assertFails(HttpStatus status, String code, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(status);
            assertThat(e.getCode()).isEqualTo(code);
        });
    }

    @Test
    void unknownUserGetsTheSameAnswerAsAWrongPassword() {
        when(users.findActiveByUsername("ghost")).thenReturn(Optional.empty());
        assertFails(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                () -> auth.login(new LoginRequest("ghost", "whatever-password"), "1.1.1.1", "ua"));
    }

    @Test
    void wrongPasswordCountsAgainstTheAccount() {
        when(users.findActiveByUsername("ana")).thenReturn(Optional.of(ana));
        assertFails(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                () -> auth.login(new LoginRequest("ana", "wrong-password-here"), "1.1.1.1", "ua"));
        verify(users).recordFailedLogin(5L);
        verify(tokens, never()).issue(any(), anyString(), anyString());
    }

    @Test
    void lockedAccountIsRefusedEvenWithTheRightPassword() {
        when(users.findActiveByUsername("ana")).thenReturn(Optional.of(ana));
        when(users.isLocked(ana)).thenReturn(true);
        assertFails(HttpStatus.TOO_MANY_REQUESTS, "ACCOUNT_LOCKED",
                () -> auth.login(new LoginRequest("ana", "correct-horse-battery"), "1.1.1.1", "ua"));
        verify(users, never()).recordSuccessfulLogin(any());
    }

    @Test
    void rightPasswordGivesATokenAndARefreshCookie() {
        when(users.findActiveByUsername("ana")).thenReturn(Optional.of(ana));
        when(users.recordSuccessfulLogin(5L)).thenReturn(ana);
        when(tokens.issue(5L, "ua", "1.1.1.1")).thenReturn("refresh-token");

        SessionResult result = auth.login(new LoginRequest("ana", "correct-horse-battery"), "1.1.1.1", "ua");

        assertThat(result.refreshToken()).isEqualTo("refresh-token");
        assertThat(result.body().accessToken()).isNotBlank();
        assertThat(result.body().user().username()).isEqualTo("ana");
    }

    @Test
    void tooManyAttemptsFromOneIpAreRateLimited() {
        when(users.findActiveByUsername(anyString())).thenReturn(Optional.empty());
        for (int i = 0; i < 10; i++) {
            assertFails(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    () -> auth.login(new LoginRequest("ghost", "whatever-password"), "9.9.9.9", "ua"));
        }
        assertFails(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                () -> auth.login(new LoginRequest("ghost", "whatever-password"), "9.9.9.9", "ua"));
    }

    @Test
    void refreshWithoutACookieIsRefused() {
        assertFails(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", () -> auth.refresh(null, "1.1.1.1", "ua"));
    }
}
