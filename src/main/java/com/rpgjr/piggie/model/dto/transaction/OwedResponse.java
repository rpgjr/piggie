package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.rpgjr.piggie.enums.SpendType;

/** What the shared pool owes one member, with the expenses behind it. owed is what is left after earlier payouts. */
public record OwedResponse(Long userId, String name, BigDecimal total, List<Item> items) {

    public record Item(Long expenseId, LocalDate txnDate, String description, SpendType spendType, BigDecimal amount, BigDecimal owed) {
    }
}
