package com.rpgjr.piggie.model.dto.category;

import com.rpgjr.piggie.enums.CategoryGroup;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CategoryRequest(@NotBlank @Size(max = 80) String name, @NotNull CategoryGroup group) {
}
