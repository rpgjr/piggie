package com.rpgjr.piggie.model.dto.debt;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DebtEntryRequest(
        @NotBlank @Size(max = 120) String title,
        @NotNull @DecimalMin(value = "0.01", message = "Enter an amount above zero") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal amount,
        @NotNull LocalDate entryDate,
        LocalDate dueDate,
        @Size(max = 2000) String note,
        Long lenderId,
        Long borrowerId,
        @DecimalMin(value = "0.01", message = "Enter a total above zero") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal totalAmount) {

    public DebtEntryRequest(String title, BigDecimal amount, LocalDate entryDate, LocalDate dueDate, String note) {
        this(title, amount, entryDate, dueDate, note, null, null, null);
    }

    public DebtEntryRequest(String title, BigDecimal amount, LocalDate entryDate, LocalDate dueDate, String note, Long lenderId, Long borrowerId) {
        this(title, amount, entryDate, dueDate, note, lenderId, borrowerId, null);
    }
}
