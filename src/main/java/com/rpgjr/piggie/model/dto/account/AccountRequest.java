package com.rpgjr.piggie.model.dto.account;

import java.math.BigDecimal;

import com.rpgjr.piggie.enums.AccountType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** balance is what the card holds now. includeInBalance adds it to the expense tracker's balance, includeInBudget also shows it in the budget. */
public record AccountRequest(@NotBlank @Size(max = 80) String name, @NotNull AccountType type, @NotNull BigDecimal balance, boolean includeInBalance, boolean includeInBudget) {
}
