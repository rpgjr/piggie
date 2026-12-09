package com.rpgjr.piggie.model.dto.budget;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.rpgjr.piggie.enums.BudgetStatus;
import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.enums.SeriesSlots;

/**
 * One budget (a month and a cutoff). saved is false until the first save: then the amounts are the defaults and
 * nothing is stored yet. expenseTrackerId is set once the budget has been saved.
 */
public record PeriodResponse(
        String month,
        int slot,
        LocalDate startsOn,
        LocalDate endsOn,
        BudgetStatus status,
        boolean stored,
        Long expenseTrackerId,
        List<Section> sections,
        Totals totals,
        Repeat repeats) {

    /** Set when this cutoff belongs to a budget that repeats, so it can be stopped. */
    public record Repeat(Long seriesId, String startMonth, SeriesSlots slots) {
    }

    public record Section(Long id, String name, CategoryGroup kind, BigDecimal total, List<Line> lines) {
    }

    public record Line(Long itemId, String name, BigDecimal planned) {
    }

    /** excess is income minus everything planned to go out. */
    public record Totals(
            BigDecimal income,
            BigDecimal savings,
            BigDecimal expenses,
            BigDecimal allowance,
            BigDecimal custom,
            BigDecimal excess) {
    }
}
