package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;
import java.util.List;

/** Totals for one date range. balance is income minus expense. */
public record SummaryResponse(
        BigDecimal income,
        BigDecimal expense,
        BigDecimal balance,
        BigDecimal needTotal,
        BigDecimal wantTotal,
        BigDecimal badChoiceTotal,
        List<CategoryTotal> byCategory) {

    public record CategoryTotal(Long categoryId, String name, BigDecimal total) {
    }
}
