package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;
import java.util.List;

/**
 * Totals for one date range. carryover is what earlier cutoffs of the budget left unspent. balance is carryover plus
 * income minus expense.
 */
public record SummaryResponse(
        BigDecimal income,
        BigDecimal expense,
        BigDecimal carryover,
        BigDecimal balance,
        BigDecimal needTotal,
        BigDecimal wantTotal,
        BigDecimal badChoiceTotal,
        List<CategoryTotal> byCategory) {

    /** limit is the budgeted amount for the item, or null for a category with no limit. */
    public record CategoryTotal(Long categoryId, String name, BigDecimal total, BigDecimal limit) {
    }
}
