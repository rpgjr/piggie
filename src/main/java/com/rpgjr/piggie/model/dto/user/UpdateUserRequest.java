package com.rpgjr.piggie.model.dto.user;

import com.rpgjr.piggie.enums.Role;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Every field is optional; only the ones sent are changed. */
public record UpdateUserRequest(
        @Pattern(regexp = "^[a-zA-Z0-9._-]{3,30}$", message = "3 to 30 letters, digits, dot, underscore or dash")
        String username,
        @Size(min = 1, max = 80) String displayName,
        Role role) {
}
