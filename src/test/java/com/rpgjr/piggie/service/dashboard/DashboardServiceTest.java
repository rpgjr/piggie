package com.rpgjr.piggie.service.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.BudgetStatus;
import com.rpgjr.piggie.enums.DebtDirection;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.TrackerRole;
import com.rpgjr.piggie.enums.TrackerScope;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.budget.PeriodResponse;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse;
import com.rpgjr.piggie.model.dto.debt.DebtResponse;
import com.rpgjr.piggie.model.dto.tracker.TrackerResponse;
import com.rpgjr.piggie.model.dto.transaction.SummaryResponse;
import com.rpgjr.piggie.model.dto.transaction.SummaryResponse.CategoryTotal;
import com.rpgjr.piggie.service.budget.BudgetService;
import com.rpgjr.piggie.service.debt.DebtService;
import com.rpgjr.piggie.service.installment.InstallmentService;
import com.rpgjr.piggie.service.subscription.SubscriptionService;
import com.rpgjr.piggie.service.tracker.TrackerService;
import com.rpgjr.piggie.service.transaction.TransactionService;

class DashboardServiceTest {

    private static final AuthUser ROD = new AuthUser(1L, "rod", Role.CREATOR, false);

    private TrackerService trackers;
    private BudgetService budgets;
    private TransactionService transactions;
    private DebtService debts;
    private DashboardService service;

    @BeforeEach
    void setUp() {
        trackers = mock(TrackerService.class);
        budgets = mock(BudgetService.class);
        transactions = mock(TransactionService.class);
        debts = mock(DebtService.class);
        service = new DashboardService(trackers, budgets, transactions, debts, mock(InstallmentService.class),
                mock(SubscriptionService.class), TestSupport.clockAt("2026-12-08T04:00:00Z"));
    }

    private static TrackerResponse tracker(long id, String name, TrackerType type, DebtDirection direction) {
        return new TrackerResponse(id, name, type, TrackerScope.PERSONAL, null, 15, 30, direction, "Mia", 1L, null,
                TrackerRole.OWNER, true, false, null, null);
    }

    private static PeriodResponse period(Long expenseId) {
        var totals = new PeriodResponse.Totals(new BigDecimal("30000"), new BigDecimal("5000"), new BigDecimal("18000"),
                new BigDecimal("3000"), BigDecimal.ZERO, new BigDecimal("4000"));
        return new PeriodResponse("2026-12", 1, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15), BudgetStatus.SAVED, true,
                expenseId, List.of(), totals, null);
    }

    @Test
    void budgetLeftIsEverythingPlannedToGoOutMinusWhatIsSpent() {
        when(trackers.list(ROD, false)).thenReturn(List.of(tracker(10L, "Home", TrackerType.BUDGET, null)));
        when(budgets.currentFor(10L, LocalDate.of(2026, 12, 8), ROD)).thenReturn(Optional.of(period(20L)));
        var summary = new SummaryResponse(new BigDecimal("15000"), new BigDecimal("9000"), BigDecimal.ZERO, new BigDecimal("6000"), BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of(
                        new CategoryTotal(1L, "Groceries", new BigDecimal("7000"), new BigDecimal("6000")),
                        new CategoryTotal(2L, "Rent", new BigDecimal("2000"), new BigDecimal("8000"))));
        when(transactions.summary(eq(20L), any(), any(), eq(ROD))).thenReturn(summary);

        DashboardResponse r = service.build(ROD);

        var card = r.budgets().get(0);
        assertThat(card.planned()).isEqualByComparingTo("26000");
        assertThat(card.spent()).isEqualByComparingTo("9000");
        assertThat(card.left()).isEqualByComparingTo("17000");
        assertThat(card.daysLeft()).isEqualTo(8);
        assertThat(card.overItems()).extracting(i -> i.name()).containsExactly("Groceries");
    }

    @Test
    void aBudgetWithoutASavedCutoffIsListedAsPending() {
        when(trackers.list(ROD, false)).thenReturn(List.of(tracker(10L, "Home", TrackerType.BUDGET, null)));
        when(budgets.currentFor(anyLong(), any(), any())).thenReturn(Optional.empty());

        DashboardResponse r = service.build(ROD);

        assertThat(r.budgets()).isEmpty();
        assertThat(r.pendingBudgets()).extracting(p -> p.name()).containsExactly("Home");
    }

    @Test
    void whatIOweAndWhatIsOwedToMeAreKeptApart() {
        when(trackers.list(ROD, false)).thenReturn(List.of(
                tracker(30L, "I owe Dad", TrackerType.DEBT, DebtDirection.I_OWE),
                tracker(31L, "Mia owes me", TrackerType.DEBT, DebtDirection.OWED_TO_ME)));
        when(debts.list(30L, ROD)).thenReturn(new DebtResponse(
                new DebtResponse.Summary(new BigDecimal("5000"), new BigDecimal("2000"), new BigDecimal("3000"), 1, 1), List.of()));
        when(debts.list(31L, ROD)).thenReturn(new DebtResponse(
                new DebtResponse.Summary(new BigDecimal("800"), BigDecimal.ZERO, new BigDecimal("800"), 1, 0), List.of()));

        DashboardResponse r = service.build(ROD);

        assertThat(r.debts().iOweRemaining()).isEqualByComparingTo("3000");
        assertThat(r.debts().iOwePaid()).isEqualByComparingTo("2000");
        assertThat(r.debts().owedToMeRemaining()).isEqualByComparingTo("800");
        assertThat(r.debts().overdueCount()).isEqualTo(1);
    }

    @Test
    void spendingHabitsAddUpAcrossExpenseTrackers() {
        when(trackers.list(ROD, false)).thenReturn(List.of(tracker(20L, "Exp 1", TrackerType.EXPENSE, null),
                tracker(21L, "Exp 2", TrackerType.EXPENSE, null)));
        when(transactions.summary(anyLong(), eq(LocalDate.of(2026, 12, 1)), eq(LocalDate.of(2026, 12, 31)), eq(ROD)))
                .thenReturn(new SummaryResponse(BigDecimal.ZERO, new BigDecimal("1000"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("600"),
                        new BigDecimal("400"), new BigDecimal("100"),
                        List.of(new CategoryTotal(1L, "Food", new BigDecimal("1000"), null))));
        when(transactions.summary(anyLong(), eq(LocalDate.of(2026, 11, 1)), eq(LocalDate.of(2026, 11, 30)), eq(ROD)))
                .thenReturn(new SummaryResponse(BigDecimal.ZERO, new BigDecimal("500"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, List.of()));

        var s = service.build(ROD).spending();

        assertThat(s.spent()).isEqualByComparingTo("2000");
        assertThat(s.lastMonthSpent()).isEqualByComparingTo("1000");
        assertThat(s.need()).isEqualByComparingTo("1200");
        assertThat(s.want()).isEqualByComparingTo("800");
        assertThat(s.badChoice()).isEqualByComparingTo("200");
        assertThat(s.perDay()).isEqualByComparingTo("250");
        assertThat(s.top()).hasSize(1);
        assertThat(s.top().get(0).total()).isEqualByComparingTo("2000");
    }
}
