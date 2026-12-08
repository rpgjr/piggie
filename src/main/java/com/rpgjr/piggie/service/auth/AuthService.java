package com.rpgjr.piggie.service.auth;

import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthResponse;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.auth.ChangePasswordRequest;
import com.rpgjr.piggie.model.dto.auth.LoginRequest;
import com.rpgjr.piggie.model.dto.auth.SessionResult;
import com.rpgjr.piggie.model.dto.user.UserResponse;
import com.rpgjr.piggie.model.entity.user.User;
import com.rpgjr.piggie.security.JwtService;
import com.rpgjr.piggie.security.LoginRateLimiter;
import com.rpgjr.piggie.service.user.UserService;

import lombok.RequiredArgsConstructor;

/** Login, refresh, logout and password change. Not transactional as a whole: a failed login must still save its counter. */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserService userService;
    private final RefreshTokenService refreshTokenService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final LoginRateLimiter rateLimiter;

    /** Checked against when the username does not exist, so a missing user takes as long as a wrong password. */
    private volatile String dummyHash;

    public SessionResult login(LoginRequest request, String ip, String userAgent) {
        rateLimiter.check(ip);
        Optional<User> found = userService.findActiveByUsername(request.username());
        if (found.isEmpty()) {
            passwordEncoder.matches(request.password(), dummyHash());
            throw invalidCredentials();
        }
        User user = found.get();
        if (userService.isLocked(user)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ACCOUNT_LOCKED",
                    "Too many wrong passwords. Try again later.");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            userService.recordFailedLogin(user.getId());
            throw invalidCredentials();
        }
        return session(userService.recordSuccessfulLogin(user.getId()), ip, userAgent);
    }

    public SessionResult refresh(String refreshToken, String ip, String userAgent) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw unauthorized();
        }
        RefreshTokenService.Rotated rotated = refreshTokenService.rotate(refreshToken, userAgent, ip);
        User user = userService.findActiveById(rotated.userId()).orElseThrow(AuthService::unauthorized);
        return new SessionResult(response(user), rotated.newToken());
    }

    public void logout(String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenService.revoke(refreshToken);
        }
    }

    public UserResponse me(AuthUser current) {
        return userService.getResponse(current.id());
    }

    /** Needs the current password. A wrong one counts toward the lockout, like a wrong login. */
    public SessionResult changePassword(AuthUser current, ChangePasswordRequest request, String ip, String userAgent) {
        User user = userService.findActiveById(current.id()).orElseThrow(AuthService::unauthorized);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            userService.recordFailedLogin(user.getId());
            throw new ApiException(HttpStatus.BAD_REQUEST, "WRONG_PASSWORD", "The current password is wrong.");
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SAME_PASSWORD", "Choose a different password.");
        }
        return session(userService.changeOwnPassword(user.getId(), request.newPassword()), ip, userAgent);
    }

    private SessionResult session(User user, String ip, String userAgent) {
        String refresh = refreshTokenService.issue(user.getId(), userAgent, ip);
        return new SessionResult(response(user), refresh);
    }

    private AuthResponse response(User user) {
        String access = jwtService.issue(UserService.toAuthUser(user));
        return new AuthResponse(access, jwtService.ttlSeconds(), UserService.toResponse(user));
    }

    private String dummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordEncoder.encode("not-a-real-password");
        }
        return dummyHash;
    }

    private static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Wrong username or password.");
    }

    private static ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Log in to continue.");
    }
}
