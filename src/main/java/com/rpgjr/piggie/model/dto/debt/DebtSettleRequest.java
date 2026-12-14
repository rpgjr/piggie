package com.rpgjr.piggie.model.dto.debt;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** One payment spread over the chosen debts, oldest first. It can be less than what they add up to: the rest stays owed. */
public record DebtSettleRequest(
        @NotEmpty List<Long> entryIds,
        @NotNull @DecimalMin(value = "0.01", message = "Enter an amount above zero") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal amount,
        @NotNull LocalDate paidOn,
        @Size(max = 255) String note) {
}
