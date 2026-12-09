package com.rpgjr.piggie.model.dto.budget;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SectionUpdateRequest(@NotBlank @Size(max = 80) String name) {
}
