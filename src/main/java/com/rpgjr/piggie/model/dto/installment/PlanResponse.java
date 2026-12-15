package com.rpgjr.piggie.model.dto.installment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.rpgjr.piggie.enums.InstallmentStatus;
import com.rpgjr.piggie.enums.PaymentStatus;

/** One plan with its progress. A pending month past its due date shows as OVERDUE. */
public record PlanResponse(
        Long id,
        String name,
        String merchant,
        BigDecimal totalAmount,
        BigDecimal downPayment,
        int termMonths,
        BigDecimal monthlyAmount,
        LocalDate startDate,
        int dueDay,
        InstallmentStatus status,
        int paidCount,
        BigDecimal paidAmount,
        BigDecimal remainingAmount,
        LocalDate nextDueDate,
        BigDecimal nextDueAmount,
        int overdueCount,
        List<Payment> payments,
        boolean split,
        LocalDate purchasedOn) {

    public record Payment(
            Long id,
            int seqNo,
            LocalDate dueDate,
            BigDecimal amountDue,
            BigDecimal amountPaid,
            LocalDate paidOn,
            PaymentStatus status,
            List<Share> shares) {
    }

    /** One member's part of a month. paidOn is null until they pay it. */
    public record Share(Long userId, String name, BigDecimal amountDue, LocalDate paidOn) {
    }
}
