package com.rpgjr.piggie.model.dto.auth;

import com.rpgjr.piggie.model.dto.user.UserResponse;

public record AuthResponse(String accessToken, long expiresInSeconds, UserResponse user) {
}
