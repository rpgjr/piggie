package com.rpgjr.piggie.model.dto.user;

import com.rpgjr.piggie.enums.Role;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
        @NotBlank
        @Pattern(regexp = "^[a-zA-Z0-9._-]{3,30}$", message = "3 to 30 letters, digits, dot, underscore or dash")
        String username,
        @NotBlank @Size(max = 80) String displayName,
        @NotBlank @Size(min = 8, max = 72, message = "Use 8 to 72 characters") String password,
        @NotNull Role role) {
}
