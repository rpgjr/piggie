package com.rpgjr.piggie.model.dto.account;

import java.math.BigDecimal;

import com.rpgjr.piggie.enums.AccountType;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * balance is what the card holds now. includeInBalance adds it to the expense tracker's balance, includeInBudget also shows it in the budget.
 * A credit card holds no balance: it has a creditLimit and a creditTargetPercent (default 30) to stay under instead.
 */
public record AccountRequest(
        @NotBlank @Size(max = 80) String name,
        @NotNull AccountType type,
        @NotNull BigDecimal balance,
        boolean includeInBalance,
        boolean includeInBudget,
        @DecimalMin(value = "0.01", message = "Enter a limit above zero") BigDecimal creditLimit,
        @DecimalMin(value = "0.01", message = "Enter a percent from 0.01 to 100") @DecimalMax(value = "100", message = "Enter a percent from 0.01 to 100") BigDecimal creditTargetPercent) {

    public AccountRequest(String name, AccountType type, BigDecimal balance, boolean includeInBalance, boolean includeInBudget) {
        this(name, type, balance, includeInBalance, includeInBudget, null, null);
    }
}
