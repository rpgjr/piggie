package com.rpgjr.piggie.model.dto.budget;

import com.rpgjr.piggie.enums.CategoryGroup;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** kind decides how the section counts: INCOME adds, every other kind is money going out. */
public record SectionRequest(@NotBlank @Size(max = 80) String name, @NotNull CategoryGroup kind) {
}
