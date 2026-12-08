package com.rpgjr.piggie.model.dto.auth;

import com.rpgjr.piggie.enums.Role;

/** The logged-in person as the security layer sees them. */
public record AuthUser(Long id, String username, Role role, boolean mustChangePassword) {
}
