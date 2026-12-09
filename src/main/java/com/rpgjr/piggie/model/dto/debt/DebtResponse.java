package com.rpgjr.piggie.model.dto.debt;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.rpgjr.piggie.enums.DebtStatus;

/** A Debt tracker: the totals first, then every IOU with its payments. */
public record DebtResponse(Summary summary, List<Entry> entries) {

    public record Summary(BigDecimal total, BigDecimal paid, BigDecimal remaining, int openCount, int overdueCount) {
    }

    public record Entry(
            Long id,
            String title,
            BigDecimal amount,
            BigDecimal amountPaid,
            BigDecimal remaining,
            LocalDate entryDate,
            LocalDate dueDate,
            DebtStatus status,
            boolean overdue,
            LocalDate paidOn,
            String note,
            List<Payment> payments) {
    }

    public record Payment(Long id, BigDecimal amount, LocalDate paidOn, String note) {
    }
}
