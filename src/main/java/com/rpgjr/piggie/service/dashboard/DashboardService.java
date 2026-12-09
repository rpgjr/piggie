package com.rpgjr.piggie.service.dashboard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.DebtDirection;
import com.rpgjr.piggie.enums.InstallmentStatus;
import com.rpgjr.piggie.enums.SubscriptionStatus;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.enums.TransactionType;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.budget.PeriodResponse;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.BudgetCard;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.CategorySpend;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.DebtCard;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.Debts;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.DueSoon;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.Installments;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.ItemUse;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.Pending;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.PlanCard;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.Spending;
import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse.Subscriptions;
import com.rpgjr.piggie.model.dto.debt.DebtResponse;
import com.rpgjr.piggie.model.dto.installment.PlanResponse;
import com.rpgjr.piggie.model.dto.subscription.SubscriptionsResponse;
import com.rpgjr.piggie.model.dto.tracker.TrackerResponse;
import com.rpgjr.piggie.model.dto.transaction.SummaryResponse;
import com.rpgjr.piggie.service.budget.BudgetService;
import com.rpgjr.piggie.service.debt.DebtService;
import com.rpgjr.piggie.service.installment.InstallmentService;
import com.rpgjr.piggie.service.subscription.SubscriptionService;
import com.rpgjr.piggie.service.tracker.TrackerService;
import com.rpgjr.piggie.service.transaction.TransactionService;

import lombok.RequiredArgsConstructor;

/**
 * Brings the person's trackers together: budget left this cutoff, how they spend, what they owe, which installments are
 * paid and what subscriptions cost. It only reads, through the same services (and access checks) the tracker pages use.
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int UPCOMING_LIMIT = 5;
    private static final int DAILY_DAYS = 14;

    private final TrackerService trackerService;
    private final BudgetService budgetService;
    private final TransactionService transactionService;
    private final DebtService debtService;
    private final InstallmentService installmentService;
    private final SubscriptionService subscriptionService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public DashboardResponse build(AuthUser caller) {
        LocalDate today = LocalDate.now(clock);
        List<TrackerResponse> trackers = trackerService.list(caller, false);
        List<BudgetCard> budgets = new ArrayList<>();
        List<Pending> pending = new ArrayList<>();
        for (TrackerResponse t : ofType(trackers, TrackerType.BUDGET)) {
            Optional<PeriodResponse> current = budgetService.currentFor(t.id(), today, caller);
            if (current.isPresent()) {
                budgets.add(budgetCard(t, current.get(), today, caller));
            } else {
                pending.add(new Pending(t.id(), t.name()));
            }
        }
        List<TrackerResponse> expenseTrackers = ofType(trackers, TrackerType.EXPENSE);
        return new DashboardResponse(budgets, pending, spending(expenseTrackers, today, caller),
                debts(ofType(trackers, TrackerType.DEBT), caller),
                installments(ofType(trackers, TrackerType.INSTALLMENT), today, caller),
                subscriptions(ofType(trackers, TrackerType.SUBSCRIPTION), caller),
                dailySpend(expenseTrackers, today, caller), savings(ofType(trackers, TrackerType.BUDGET), caller));
    }

    // ---- trends ----

    /** Spending for each of the last two weeks, oldest day first. Days with nothing spent show as zero. */
    private List<DashboardResponse.DayAmount> dailySpend(List<TrackerResponse> expenseTrackers, LocalDate today, AuthUser caller) {
        LocalDate from = today.minusDays(DAILY_DAYS - 1);
        Map<LocalDate, BigDecimal> byDay = new LinkedHashMap<>();
        for (int i = 0; i < DAILY_DAYS; i++) {
            byDay.put(from.plusDays(i), BigDecimal.ZERO);
        }
        for (TrackerResponse t : expenseTrackers) {
            transactionService.list(t.id(), from, today, caller).stream().filter(x -> x.type() == TransactionType.EXPENSE)
                    .forEach(x -> byDay.merge(x.txnDate(), x.amount(), BigDecimal::add));
        }
        return byDay.entrySet().stream().map(e -> new DashboardResponse.DayAmount(e.getKey(), e.getValue())).toList();
    }

    /** What the saved budgets set aside each month, across all budgets. */
    private DashboardResponse.Savings savings(List<TrackerResponse> budgetTrackers, AuthUser caller) {
        Map<String, BigDecimal> byMonth = new java.util.TreeMap<>();
        for (TrackerResponse t : budgetTrackers) {
            budgetService.savingsByMonth(t.id(), caller).forEach((m, v) -> byMonth.merge(m, v, BigDecimal::add));
        }
        return new DashboardResponse.Savings(byMonth.entrySet().stream().map(e -> new DashboardResponse.MonthAmount(e.getKey(), e.getValue())).toList());
    }

    // ---- budget ----

    private BudgetCard budgetCard(TrackerResponse tracker, PeriodResponse p, LocalDate today, AuthUser caller) {
        SummaryResponse summary = transactionService.summary(p.expenseTrackerId(), p.startsOn(), p.endsOn(), caller);
        BigDecimal planned = plannedOut(p);
        List<ItemUse> over = summary.byCategory().stream()
                .filter(c -> c.limit() != null && c.total().compareTo(c.limit()) > 0)
                .sorted(Comparator.comparing((SummaryResponse.CategoryTotal c) -> c.total().subtract(c.limit())).reversed())
                .limit(3).map(c -> new ItemUse(c.name(), c.total(), c.limit())).toList();
        return new BudgetCard(tracker.id(), p.expenseTrackerId(), tracker.name(), label(p), p.startsOn(), p.endsOn(),
                Math.max(0, ChronoUnit.DAYS.between(today, p.endsOn()) + 1), p.totals().income(), summary.income(), planned,
                summary.expense(), planned.subtract(summary.expense()), over);
    }

    /** Everything the budget planned to send out: savings, expenses, allowance and other sections. */
    static BigDecimal plannedOut(PeriodResponse p) {
        var t = p.totals();
        return t.savings().add(t.expenses()).add(t.allowance()).add(t.custom());
    }

    private static String label(PeriodResponse p) {
        YearMonth ym = YearMonth.parse(p.month());
        return ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + ym.getYear()
                + (p.slot() == 1 ? ", 1st cutoff" : ", 2nd cutoff");
    }

    // ---- spending habits ----

    private Spending spending(List<TrackerResponse> expenseTrackers, LocalDate today, AuthUser caller) {
        YearMonth ym = YearMonth.from(today);
        YearMonth last = ym.minusMonths(1);
        BigDecimal spent = BigDecimal.ZERO, lastSpent = BigDecimal.ZERO, income = BigDecimal.ZERO;
        BigDecimal need = BigDecimal.ZERO, want = BigDecimal.ZERO, bad = BigDecimal.ZERO;
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        for (TrackerResponse t : expenseTrackers) {
            SummaryResponse now = transactionService.summary(t.id(), ym.atDay(1), ym.atEndOfMonth(), caller);
            spent = spent.add(now.expense());
            income = income.add(now.income());
            need = need.add(now.needTotal());
            want = want.add(now.wantTotal());
            bad = bad.add(now.badChoiceTotal());
            now.byCategory().stream().filter(c -> c.total().signum() > 0).forEach(c -> byCategory.merge(c.name(), c.total(), BigDecimal::add));
            lastSpent = lastSpent.add(transactionService.summary(t.id(), last.atDay(1), last.atEndOfMonth(), caller).expense());
        }
        BigDecimal perDay = spent.divide(BigDecimal.valueOf(Math.max(1, today.getDayOfMonth())), 2, RoundingMode.HALF_UP);
        List<CategorySpend> top = byCategory.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .limit(5).map(e -> new CategorySpend(e.getKey(), e.getValue())).toList();
        return new Spending(ym.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.getYear(), spent, lastSpent,
                income, need, want, bad, perDay, top);
    }

    // ---- debts ----

    private Debts debts(List<TrackerResponse> debtTrackers, AuthUser caller) {
        BigDecimal oweRemaining = BigDecimal.ZERO, owePaid = BigDecimal.ZERO, owedRemaining = BigDecimal.ZERO, owedPaid = BigDecimal.ZERO;
        int overdue = 0;
        List<DebtCard> cards = new ArrayList<>();
        for (TrackerResponse t : debtTrackers) {
            DebtResponse.Summary s = debtService.list(t.id(), caller).summary();
            if (t.debtDirection() == DebtDirection.I_OWE) {
                oweRemaining = oweRemaining.add(s.remaining());
                owePaid = owePaid.add(s.paid());
            } else {
                owedRemaining = owedRemaining.add(s.remaining());
                owedPaid = owedPaid.add(s.paid());
            }
            overdue += s.overdueCount();
            cards.add(new DebtCard(t.id(), t.name(), t.counterpartyName(), t.debtDirection(), s.total(), s.paid(), s.remaining(), s.overdueCount()));
        }
        return new Debts(oweRemaining, owePaid, owedRemaining, owedPaid, overdue, cards);
    }

    // ---- installments ----

    private Installments installments(List<TrackerResponse> trackers, LocalDate today, AuthUser caller) {
        BigDecimal remaining = BigDecimal.ZERO, paid = BigDecimal.ZERO;
        int active = 0, overdue = 0;
        List<PlanCard> cards = new ArrayList<>();
        List<DueSoon> upcoming = new ArrayList<>();
        for (TrackerResponse t : trackers) {
            for (PlanResponse p : installmentService.list(t.id(), caller)) {
                boolean completed = p.status() == InstallmentStatus.COMPLETED;
                remaining = remaining.add(p.remainingAmount());
                paid = paid.add(p.paidAmount());
                overdue += p.overdueCount();
                if (!completed) {
                    active++;
                }
                cards.add(new PlanCard(t.id(), p.name(), p.paidCount(), p.termMonths(), p.paidAmount(), p.remainingAmount(),
                        p.nextDueDate(), p.nextDueAmount(), p.overdueCount(), completed));
                if (p.nextDueDate() != null) {
                    upcoming.add(new DueSoon(t.id(), p.name(), p.nextDueDate(), p.nextDueAmount(), p.nextDueDate().isBefore(today)));
                }
            }
        }
        upcoming.sort(Comparator.comparing(DueSoon::dueDate));
        return new Installments(remaining, paid, active, overdue, cards, upcoming.stream().limit(UPCOMING_LIMIT).toList());
    }

    // ---- subscriptions ----

    private Subscriptions subscriptions(List<TrackerResponse> trackers, AuthUser caller) {
        BigDecimal monthly = BigDecimal.ZERO;
        int active = 0;
        List<DueSoon> upcoming = new ArrayList<>();
        for (TrackerResponse t : trackers) {
            SubscriptionsResponse r = subscriptionService.list(t.id(), caller);
            monthly = monthly.add(r.monthlyTotal());
            active += r.activeCount();
            r.items().stream().filter(i -> i.status() == SubscriptionStatus.ACTIVE)
                    .forEach(i -> upcoming.add(new DueSoon(t.id(), i.name(), i.nextDueDate(), i.amount(), i.overdue())));
        }
        upcoming.sort(Comparator.comparing(DueSoon::dueDate));
        return new Subscriptions(monthly, active, upcoming.stream().limit(UPCOMING_LIMIT).toList());
    }

    private static List<TrackerResponse> ofType(List<TrackerResponse> trackers, TrackerType type) {
        return trackers.stream().filter(t -> t.type() == type).toList();
    }
}
