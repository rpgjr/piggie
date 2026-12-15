package com.rpgjr.piggie.service.installment;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.enums.InstallmentStatus;
import com.rpgjr.piggie.enums.PaymentStatus;
import com.rpgjr.piggie.model.dto.installment.PlanResponse;
import com.rpgjr.piggie.model.entity.installment.InstallmentPayment;
import com.rpgjr.piggie.model.entity.installment.InstallmentPlan;

class InstallmentServiceTest {

    @Test
    void theScheduleAddsUpToExactlyTheFinancedAmount() {
        List<InstallmentPayment> rows = InstallmentService.schedule(1L, new BigDecimal("10000.00"), 3, LocalDate.of(2026, 12, 15), 15);

        assertThat(rows).hasSize(3);
        assertThat(rows.stream().map(InstallmentPayment::getAmountDue).reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("10000.00");
        assertThat(rows.get(0).getAmountDue()).isEqualByComparingTo("3333.33");
        assertThat(rows.get(2).getAmountDue()).isEqualByComparingTo("3333.34");
    }

    @Test
    void datesFollowTheDueDayAndShortMonthsUseTheirLastDay() {
        List<InstallmentPayment> rows = InstallmentService.schedule(1L, new BigDecimal("300"), 3, LocalDate.of(2027, 1, 31), 31);

        assertThat(rows).extracting(InstallmentPayment::getDueDate)
                .containsExactly(LocalDate.of(2027, 1, 31), LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31));
    }

    @Test
    void aPendingMonthPastItsDateShowsAsOverdueAndCountsInTheProgress() {
        InstallmentPlan plan = new InstallmentPlan();
        plan.setId(1L);
        plan.setName("Washing machine");
        plan.setStatus(InstallmentStatus.ACTIVE);
        plan.setTermMonths(3);
        plan.setTotalAmount(new BigDecimal("900"));
        plan.setDownPayment(BigDecimal.ZERO);
        plan.setMonthlyAmount(new BigDecimal("300"));
        List<InstallmentPayment> rows = InstallmentService.schedule(1L, new BigDecimal("900"), 3, LocalDate.of(2026, 10, 5), 5);
        rows.get(0).setStatus(PaymentStatus.PAID);
        rows.get(0).setAmountPaid(rows.get(0).getAmountDue());

        PlanResponse r = InstallmentService.toResponse(plan, rows, LocalDate.of(2026, 12, 8));

        assertThat(r.paidCount()).isEqualTo(1);
        assertThat(r.paidAmount()).isEqualByComparingTo("300");
        assertThat(r.remainingAmount()).isEqualByComparingTo("600");
        assertThat(r.overdueCount()).isEqualTo(2);
        assertThat(r.nextDueDate()).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(r.payments().get(1).status()).isEqualTo(PaymentStatus.OVERDUE);
        assertThat(r.payments().get(2).status()).isEqualTo(PaymentStatus.OVERDUE);
    }

    @Test
    void aFixedMonthlyPaymentGivesTheMonthsAndTheLastOneTakesWhatIsLeft() {
        List<InstallmentPayment> rows = InstallmentService.scheduleFixed(1L, new BigDecimal("10000.00"), new BigDecimal("3000"), 4, LocalDate.of(2026, 12, 15), 15);

        assertThat(rows).extracting(InstallmentPayment::getAmountDue).usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(new BigDecimal("3000"), new BigDecimal("3000"), new BigDecimal("3000"), new BigDecimal("1000.00"));
    }

    @Test
    void aSplitMonthDividesBetweenTheMembersAndAddsUpExactly() {
        InstallmentPayment month = new InstallmentPayment();
        month.setId(9L);
        month.setAmountDue(new BigDecimal("1000.01"));
        var people = List.of(
                new com.rpgjr.piggie.model.dto.tracker.MemberResponse(1L, "ana", "Ana", com.rpgjr.piggie.enums.TrackerRole.OWNER),
                new com.rpgjr.piggie.model.dto.tracker.MemberResponse(2L, "rod", "Rod", com.rpgjr.piggie.enums.TrackerRole.CONTRIBUTOR));

        var shares = InstallmentService.sharesOf(List.of(month), people);

        assertThat(shares).hasSize(2);
        assertThat(shares.get(0).getAmountDue()).isEqualByComparingTo("500.00");
        assertThat(shares.get(1).getAmountDue()).isEqualByComparingTo("500.01");
    }
}
