package com.rpgjr.piggie.model.dto.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.rpgjr.piggie.enums.DebtDirection;

/** Everything on the Dashboard, worked out for the person who asks. */
public record DashboardResponse(
        List<BudgetCard> budgets,
        List<Pending> pendingBudgets,
        Spending spending,
        Debts debts,
        Installments installments,
        Subscriptions subscriptions,
        List<DayAmount> dailySpend,
        Savings savings) {

    /** What was spent on one day, across all the expense trackers. */
    public record DayAmount(LocalDate date, BigDecimal amount) {
    }

    /** What the saved budgets set aside, month by month, oldest first. */
    public record Savings(List<MonthAmount> months) {
    }

    public record MonthAmount(String month, BigDecimal amount) {
    }

    /** The budget for the cutoff that includes today, and how much of it is spent. */
    public record BudgetCard(
            Long budgetTrackerId,
            Long expenseTrackerId,
            String name,
            String label,
            LocalDate from,
            LocalDate to,
            long daysLeft,
            BigDecimal plannedIncome,
            BigDecimal receivedIncome,
            BigDecimal planned,
            BigDecimal spent,
            BigDecimal left,
            List<ItemUse> overItems) {
    }

    public record ItemUse(String name, BigDecimal spent, BigDecimal limit) {
    }

    /** A budget with nothing saved for the current cutoff yet. */
    public record Pending(Long trackerId, String name) {
    }

    public record Spending(
            String monthLabel,
            BigDecimal spent,
            BigDecimal lastMonthSpent,
            BigDecimal income,
            BigDecimal need,
            BigDecimal want,
            BigDecimal badChoice,
            BigDecimal perDay,
            List<CategorySpend> top) {
    }

    public record CategorySpend(String name, BigDecimal total) {
    }

    public record Debts(
            BigDecimal iOweRemaining,
            BigDecimal iOwePaid,
            BigDecimal owedToMeRemaining,
            BigDecimal owedToMePaid,
            int overdueCount,
            List<DebtCard> cards) {
    }

    public record DebtCard(
            Long trackerId,
            String name,
            String counterparty,
            DebtDirection direction,
            BigDecimal total,
            BigDecimal paid,
            BigDecimal remaining,
            int overdueCount) {
    }

    public record Installments(
            BigDecimal remaining,
            BigDecimal paid,
            int activePlans,
            int overdueCount,
            List<PlanCard> plans,
            List<DueSoon> upcoming) {
    }

    public record PlanCard(
            Long trackerId,
            String name,
            int paidCount,
            int termMonths,
            BigDecimal paid,
            BigDecimal remaining,
            LocalDate nextDueDate,
            BigDecimal nextDueAmount,
            int overdueCount,
            boolean completed) {
    }

    public record DueSoon(Long trackerId, String name, LocalDate dueDate, BigDecimal amount, boolean overdue) {
    }

    public record Subscriptions(BigDecimal monthlyTotal, int activeCount, List<DueSoon> upcoming) {
    }
}
