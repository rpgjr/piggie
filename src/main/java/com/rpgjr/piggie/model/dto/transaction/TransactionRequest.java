package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.rpgjr.piggie.enums.SpendType;
import com.rpgjr.piggie.enums.TransactionType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Used to add and to edit. An expense says what it was and needs its budget item. Money in says where it came from, one
 * of the fixed sources (Salary, Contribution, Bonus and so on), and may carry a short description. paidWithId is the budget card the expense was paid with, or null for cash. paidBy is the member who paid an expense from their own pocket in a shared tracker, or null for the shared pool. Type is INCOME or
 * EXPENSE; spendType and badChoice only apply to an expense and may be left out.
 */
public record TransactionRequest(
        @NotNull TransactionType type,
        @NotNull @DecimalMin(value = "0.01", message = "Enter an amount above zero") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal amount,
        @NotNull LocalDate txnDate,
        @Size(max = 255) String description,
        Long categoryId,
        SpendType spendType,
        Boolean badChoice,
        @Size(max = 2000) String note,
        String source,
        Long paidBy,
        Long paidWithId) {

    public TransactionRequest(TransactionType type, BigDecimal amount, LocalDate txnDate, String description, Long categoryId,
            SpendType spendType, Boolean badChoice, String note, String source) {
        this(type, amount, txnDate, description, categoryId, spendType, badChoice, note, source, null, null);
    }
}
