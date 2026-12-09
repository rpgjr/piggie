package com.rpgjr.piggie.model.dto.budget;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The whole budget of one cutoff, as the person left it on screen. Items with an id are kept (amount and name updated),
 * items without one are new, and items left out are removed. Nothing is stored until this is sent.
 */
public record PeriodRequest(@NotNull @Valid List<ItemInput> items) {

    public record ItemInput(
            Long id,
            @NotNull Long sectionId,
            @NotBlank @Size(max = 80) String name,
            @NotNull @DecimalMin("0") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal planned) {
    }
}
