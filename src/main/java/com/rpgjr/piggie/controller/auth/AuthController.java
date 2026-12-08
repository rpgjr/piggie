package com.rpgjr.piggie.controller.auth;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.auth.AuthResponse;
import com.rpgjr.piggie.model.dto.auth.ChangePasswordRequest;
import com.rpgjr.piggie.model.dto.auth.LoginRequest;
import com.rpgjr.piggie.model.dto.auth.SessionResult;
import com.rpgjr.piggie.model.dto.user.UserResponse;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.security.RefreshCookieFactory;
import com.rpgjr.piggie.service.auth.AuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RefreshCookieFactory cookies;

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http,
                              HttpServletResponse response) {
        return withCookie(authService.login(request, http.getRemoteAddr(), http.getHeader(HttpHeaders.USER_AGENT)),
                response);
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@CookieValue(name = RefreshCookieFactory.NAME, required = false) String refreshToken,
                                HttpServletRequest http, HttpServletResponse response) {
        return withCookie(authService.refresh(refreshToken, http.getRemoteAddr(),
                http.getHeader(HttpHeaders.USER_AGENT)), response);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@CookieValue(name = RefreshCookieFactory.NAME, required = false) String refreshToken,
                       HttpServletResponse response) {
        authService.logout(refreshToken);
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.clear().toString());
    }

    @GetMapping("/me")
    public UserResponse me() {
        return authService.me(CurrentUser.get());
    }

    @PostMapping("/change-password")
    public AuthResponse changePassword(@Valid @RequestBody ChangePasswordRequest request, HttpServletRequest http,
                                       HttpServletResponse response) {
        return withCookie(authService.changePassword(CurrentUser.get(), request, http.getRemoteAddr(),
                http.getHeader(HttpHeaders.USER_AGENT)), response);
    }

    private AuthResponse withCookie(SessionResult result, HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.create(result.refreshToken()).toString());
        return result.body();
    }
}
