package com.rpgjr.piggie.model.dto.account;

import java.math.BigDecimal;

import com.rpgjr.piggie.enums.AccountType;

public record AccountResponse(Long id, String name, AccountType type, BigDecimal balance, boolean includeInBalance, boolean includeInBudget,
        BigDecimal creditLimit, BigDecimal creditTargetPercent) {
}
