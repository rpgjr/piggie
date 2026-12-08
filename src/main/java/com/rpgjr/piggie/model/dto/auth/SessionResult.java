package com.rpgjr.piggie.model.dto.auth;

/** What the controller needs after login or refresh: the JSON body and the cookie value. */
public record SessionResult(AuthResponse body, String refreshToken) {
}
