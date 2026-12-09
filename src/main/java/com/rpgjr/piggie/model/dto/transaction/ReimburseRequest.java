package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/**
 * One payout per person. Each item says which expense it pays back and how much of it, up to what is still owed. Leave date
 * out for today.
 */
public record ReimburseRequest(@NotEmpty @Valid List<Payout> payouts, LocalDate date) {

    public record Payout(@NotNull Long userId, @NotEmpty @Valid List<Item> items) {
    }

    public record Item(@NotNull Long expenseId, @NotNull @DecimalMin(value = "0.01", message = "Enter an amount above zero") BigDecimal amount) {
    }
}
