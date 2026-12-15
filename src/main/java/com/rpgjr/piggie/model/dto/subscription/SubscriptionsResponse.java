package com.rpgjr.piggie.model.dto.subscription;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.rpgjr.piggie.enums.BillingCycle;
import com.rpgjr.piggie.enums.SubscriptionStatus;

/** monthlyTotal is what the active subscriptions cost in an average month, whatever their cycles. */
public record SubscriptionsResponse(BigDecimal monthlyTotal, BigDecimal yearlyTotal, int activeCount, List<Item> items) {

    public record Item(
            Long id,
            String name,
            BigDecimal amount,
            BillingCycle billingCycle,
            BigDecimal monthlyCost,
            LocalDate nextDueDate,
            long daysUntilDue,
            boolean overdue,
            SubscriptionStatus status,
            LocalDate startedOn,
            List<Payment> payments) {
    }

    /** One payment made: the due date it covered, the amount and the day it was paid. */
    public record Payment(Long id, LocalDate dueDate, BigDecimal amount, LocalDate paidOn) {
    }
}
