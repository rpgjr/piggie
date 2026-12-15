package com.rpgjr.piggie.service.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.enums.BillingCycle;
import com.rpgjr.piggie.enums.SubscriptionStatus;
import com.rpgjr.piggie.model.dto.subscription.SubscriptionsResponse;
import com.rpgjr.piggie.model.dto.subscription.SubscriptionsResponse.Item;

class SubscriptionServiceTest {

    private static Item item(String amount, BillingCycle cycle, SubscriptionStatus status) {
        BigDecimal a = new BigDecimal(amount);
        return new Item(1L, "x", a, cycle, SubscriptionService.monthlyCost(a, cycle), LocalDate.of(2026, 12, 20), 12, false, status,
                LocalDate.of(2026, 1, 1), List.of());
    }

    @Test
    void everyCycleIsShownAsACostPerMonth() {
        assertThat(SubscriptionService.monthlyCost(new BigDecimal("549"), BillingCycle.MONTHLY)).isEqualByComparingTo("549");
        assertThat(SubscriptionService.monthlyCost(new BigDecimal("1200"), BillingCycle.YEARLY)).isEqualByComparingTo("100");
        assertThat(SubscriptionService.monthlyCost(new BigDecimal("100"), BillingCycle.WEEKLY)).isEqualByComparingTo("433.33");
    }

    @Test
    void thePaymentMovesTheNextDueDateByOneCycle() {
        LocalDate due = LocalDate.of(2026, 12, 31);

        assertThat(SubscriptionService.next(due, BillingCycle.WEEKLY)).isEqualTo(LocalDate.of(2027, 1, 7));
        assertThat(SubscriptionService.next(due, BillingCycle.MONTHLY)).isEqualTo(LocalDate.of(2027, 1, 31));
        assertThat(SubscriptionService.next(due, BillingCycle.YEARLY)).isEqualTo(LocalDate.of(2027, 12, 31));
    }

    @Test
    void onlyActiveSubscriptionsCountTowardTheMonthlyTotal() {
        SubscriptionsResponse r = SubscriptionService.summarize(List.of(
                item("549", BillingCycle.MONTHLY, SubscriptionStatus.ACTIVE),
                item("1200", BillingCycle.YEARLY, SubscriptionStatus.ACTIVE),
                item("999", BillingCycle.MONTHLY, SubscriptionStatus.PAUSED)));

        assertThat(r.activeCount()).isEqualTo(2);
        assertThat(r.monthlyTotal()).isEqualByComparingTo("649");
        assertThat(r.yearlyTotal()).isEqualByComparingTo("7788");
    }
}
