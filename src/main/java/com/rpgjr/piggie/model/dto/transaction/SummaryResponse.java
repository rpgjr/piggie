package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.rpgjr.piggie.enums.AccountType;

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
        List<CardBalance> cards,
        List<PaidWith> paidWith) {

    public SummaryResponse(BigDecimal income, BigDecimal expense, BigDecimal carryover, BigDecimal balance, BigDecimal needTotal,
            BigDecimal wantTotal, BigDecimal badChoiceTotal, List<CategoryTotal> byCategory) {
        this(income, expense, carryover, balance, needTotal, wantTotal, badChoiceTotal, byCategory, null, BigDecimal.ZERO, List.of(), List.of());
    }

    public SummaryResponse(BigDecimal income, BigDecimal expense, BigDecimal carryover, BigDecimal balance, BigDecimal needTotal,
            BigDecimal wantTotal, BigDecimal badChoiceTotal, List<CategoryTotal> byCategory, LocalDate progressFrom, BigDecimal owedToMembers) {
        this(income, expense, carryover, balance, needTotal, wantTotal, badChoiceTotal, byCategory, progressFrom, owedToMembers, List.of(), List.of());
    }

    /**
     * What was spent with one way of paying in the range: cash (accountId null), or a card of the budget. A credit card also carries its
     * limit and the share of it to stay under, so the screen can show what is left before that share is used.
     */
    public record PaidWith(Long accountId, String name, AccountType type, BigDecimal total, BigDecimal creditLimit, BigDecimal targetPercent) {
    }

    /** A card whose balance is part of the balance. */
    public record CardBalance(String name, BigDecimal balance) {
    }

    /** limit is the budgeted amount for the item, or null for a category with no limit. */
    public record CategoryTotal(Long categoryId, String name, BigDecimal total, BigDecimal limit) {
    }
}
