package com.rpgjr.piggie.model.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank @Size(min = 8, max = 72, message = "Use 8 to 72 characters") String password) {
}
