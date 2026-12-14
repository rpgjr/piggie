package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Totals for one date range. carryover is what earlier cutoffs of the budget left unspent. balance is carryover plus
 * income minus expense. progressFrom is set when the budget items' progress counts from an earlier day than the range, as in
 * the second cutoff of a monthly budget. owedToMembers is what the shared pool still owes members who paid for it. balance is the
 * pool: carryover plus income minus what the pool paid, which is spending paid by the pool plus payouts.
 */
public record SummaryResponse(
        BigDecimal income,
        BigDecimal expense,
        BigDecimal carryover,
        BigDecimal balance,
        BigDecimal needTotal,
        BigDecimal wantTotal,
        BigDecimal badChoiceTotal,
        List<CategoryTotal> byCategory,
        LocalDate progressFrom,
        BigDecimal owedToMembers,
        List<CardBalance> cards) {

    public SummaryResponse(BigDecimal income, BigDecimal expense, BigDecimal carryover, BigDecimal balance, BigDecimal needTotal,
            BigDecimal wantTotal, BigDecimal badChoiceTotal, List<CategoryTotal> byCategory) {
        this(income, expense, carryover, balance, needTotal, wantTotal, badChoiceTotal, byCategory, null, BigDecimal.ZERO, List.of());
    }

    public SummaryResponse(BigDecimal income, BigDecimal expense, BigDecimal carryover, BigDecimal balance, BigDecimal needTotal,
            BigDecimal wantTotal, BigDecimal badChoiceTotal, List<CategoryTotal> byCategory, LocalDate progressFrom, BigDecimal owedToMembers) {
        this(income, expense, carryover, balance, needTotal, wantTotal, badChoiceTotal, byCategory, progressFrom, owedToMembers, List.of());
    }

    /** A card whose balance is part of the balance. */
    public record CardBalance(String name, BigDecimal balance) {
    }

    /** limit is the budgeted amount for the item, or null for a category with no limit. */
    public record CategoryTotal(Long categoryId, String name, BigDecimal total, BigDecimal limit) {
    }
}
