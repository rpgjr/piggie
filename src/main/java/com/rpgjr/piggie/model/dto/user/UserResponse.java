package com.rpgjr.piggie.model.dto.user;

import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.UserStatus;

public record UserResponse(
        Long id,
        String username,
        String displayName,
        Role role,
        UserStatus status,
        boolean mustChangePassword,
        LocalDateTime lastLoginAt,
        LocalDateTime createdAt) {
}
