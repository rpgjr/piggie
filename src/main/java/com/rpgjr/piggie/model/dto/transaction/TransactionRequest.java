package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.rpgjr.piggie.enums.SpendType;
import com.rpgjr.piggie.enums.TransactionType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Used to add and to edit. Every entry says what it was. An expense also needs its budget item. Money in may leave
 * categoryId out: it then becomes a new income item in the budget, named after the description. Type is INCOME or
 * EXPENSE; spendType and badChoice only apply to an expense and may be left out.
 */
public record TransactionRequest(
        @NotNull TransactionType type,
        @NotNull @DecimalMin(value = "0.01", message = "Enter an amount above zero") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal amount,
        @NotNull LocalDate txnDate,
        @NotBlank(message = "Enter what this was") @Size(max = 255) String description,
        Long categoryId,
        SpendType spendType,
        Boolean badChoice,
        @Size(max = 2000) String note) {
}
