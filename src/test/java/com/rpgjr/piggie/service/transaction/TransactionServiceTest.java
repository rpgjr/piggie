package com.rpgjr.piggie.service.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.SpendType;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.enums.TransactionType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.transaction.SummaryResponse;
import com.rpgjr.piggie.model.dto.transaction.TransactionRequest;
import com.rpgjr.piggie.model.entity.category.Category;
import com.rpgjr.piggie.model.entity.transaction.Transaction;
import com.rpgjr.piggie.repository.transaction.TransactionRepository;
import com.rpgjr.piggie.service.account.AccountService;
import com.rpgjr.piggie.service.budget.BudgetService;
import com.rpgjr.piggie.service.category.CategoryService;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;
import com.rpgjr.piggie.service.user.UserService;

class TransactionServiceTest {

    private static final AuthUser ROD = new AuthUser(1L, "rod", Role.CREATOR, false);

    private TransactionRepository repo;
    private TrackerMemberService members;
    private TrackerService trackers;
    private CategoryService categories;
    private BudgetService budget;
    private MoneyInService moneyIn;
    private ReimbursementService reimbursements;
    private TransactionService service;

    @BeforeEach
    void setUp() {
        repo = mock(TransactionRepository.class);
        members = mock(TrackerMemberService.class);
        trackers = mock(TrackerService.class);
        categories = mock(CategoryService.class);
        AccountService accounts = mock(AccountService.class);
        moneyIn = mock(MoneyInService.class);
        reimbursements = mock(ReimbursementService.class);
        when(reimbursements.owedTotal(any())).thenReturn(BigDecimal.ZERO);
        when(reimbursements.lastPayoutDates(any())).thenReturn(java.util.Map.of());
        budget = mock(BudgetService.class);
        service = new TransactionService(repo, members, trackers, budget, accounts, categories, moneyIn, reimbursements, mock(UserService.class),
                TestSupport.clockAt("2026-12-08T00:00:00Z"));
        when(trackers.typeOf(5L)).thenReturn(TrackerType.EXPENSE);
        when(accounts.defaultAccountId(5L)).thenReturn(9L);
        when(accounts.countedCards(any())).thenReturn(java.util.List.of());
        when(trackers.parentIdOf(5L)).thenReturn(1L);
        Category spending = new Category();
        spending.setGroupType(CategoryGroup.EXPENSE);
        Category salary = new Category();
        salary.setGroupType(CategoryGroup.INCOME);
        when(categories.requireInTracker(1L, 5L)).thenReturn(spending);
        when(categories.requireInTracker(2L, 5L)).thenReturn(salary);
        when(repo.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction t = i.getArgument(0);
            t.setId(100L);
            return t;
        });
    }

    private static TransactionRequest expense(String amount, Long categoryId, SpendType spend, boolean bad) {
        return new TransactionRequest(TransactionType.EXPENSE, new BigDecimal(amount), LocalDate.of(2026, 12, 8),
                " Lunch ", categoryId, spend, bad, null, null);
    }

    private static Transaction row(TransactionType type, String amount, Long cat, SpendType spend, boolean bad) {
        Transaction t = new Transaction();
        t.setType(type);
        t.setAmount(new BigDecimal(amount));
        t.setCategoryId(cat);
        t.setSpendType(spend);
        t.setBadChoice(bad);
        return t;
    }

    @Test
    void addsAnExpenseToTheDefaultAccountAndTrimsTheDescription() {
        var response = service.create(5L, expense("120.50", 1L, SpendType.NEED, false), ROD);

        assertThat(response.description()).isEqualTo("Lunch");
        assertThat(response.amount()).isEqualByComparingTo("120.50");
        assertThat(response.createdBy()).isEqualTo(1L);
        verify(members).requireWrite(5L, ROD);
    }

    @Test
    void anIncomeIgnoresNeedWantAndBadChoice() {
        var income = new TransactionRequest(TransactionType.INCOME, new BigDecimal("5000"), LocalDate.of(2026, 12, 15),
                "Salary", 2L, SpendType.WANT, true, null, null);

        var response = service.create(5L, income, ROD);

        assertThat(response.spendType()).isNull();
        assertThat(response.badChoice()).isFalse();
    }

    @Test
    void moneyInFromASourceGoesUnderThatSourceAndIsNotBudgeted() {
        when(moneyIn.categoryIdFor(5L, "Bonus")).thenReturn(2L);
        var income = new TransactionRequest(TransactionType.INCOME, new BigDecimal("2000"), LocalDate.of(2026, 12, 8),
                null, null, null, false, null, "Bonus");

        var response = service.create(5L, income, ROD);

        assertThat(response.categoryId()).isEqualTo(2L);
        verify(budget, never()).requireItemInCutoff(any(), any(), any());
    }

    @Test
    void moneyInWithNoSourceIsRejected() {
        when(moneyIn.categoryIdFor(5L, null)).thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "SOURCE_REQUIRED", "x"));
        var income = new TransactionRequest(TransactionType.INCOME, new BigDecimal("500"), LocalDate.of(2026, 12, 8),
                null, null, null, false, null, null);

        assertThatThrownBy(() -> service.create(5L, income, ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("SOURCE_REQUIRED");
    }

    @Test
    void anExpenseWithoutABudgetItemIsRejected() {
        var noItem = new TransactionRequest(TransactionType.EXPENSE, BigDecimal.TEN, LocalDate.of(2026, 12, 8),
                "Lunch", null, null, false, null, null);

        assertThatThrownBy(() -> service.create(5L, noItem, ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("CATEGORY_REQUIRED");
    }

    @Test
    void onlyAnExpenseTrackerTakesTransactions() {
        when(trackers.typeOf(6L)).thenReturn(TrackerType.DEBT);

        assertThatThrownBy(() -> service.create(6L, expense("10", 1L, null, false), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("UNSUPPORTED_TRACKER_TYPE");
        verify(repo, never()).save(any());
    }

    @Test
    void anEntryCanBeLoggedForAPastDayAndUpToSevenDaysAhead() {
        // today is 2026-12-08
        assertThat(service.create(5L, dated("2026-12-01"), ROD).txnDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(service.create(5L, dated("2026-12-15"), ROD).txnDate()).isEqualTo(LocalDate.of(2026, 12, 15));
    }

    @Test
    void anEntryMoreThanSevenDaysAheadIsRejectedOnAddAndOnEdit() {
        assertThatThrownBy(() -> service.create(5L, dated("2026-12-16"), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("DATE_TOO_FAR");
        Transaction existing = row(TransactionType.EXPENSE, "10", 1L, null, false);
        when(repo.findByIdAndTrackerIdAndDeletedAtIsNull(100L, 5L)).thenReturn(Optional.of(existing));
        assertThatThrownBy(() -> service.update(5L, 100L, dated("2027-01-01"), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("DATE_TOO_FAR");
        verify(repo, never()).save(any());
    }

    private static TransactionRequest dated(String day) {
        return new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("10"), LocalDate.parse(day), "Lunch", 1L, null, false, null, null);
    }

    @Test
    void aTransferIsNotSupportedYet() {
        var transfer = new TransactionRequest(TransactionType.TRANSFER, BigDecimal.TEN, LocalDate.of(2026, 12, 8),
                null, null, null, false, null, null);

        assertThatThrownBy(() -> service.create(5L, transfer, ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("UNSUPPORTED_TYPE");
    }

    @Test
    void anIncomeCategoryCannotLabelAnExpense() {
        Category salary = new Category();
        salary.setGroupType(CategoryGroup.INCOME);
        when(categories.requireInTracker(3L, 5L)).thenReturn(salary);

        assertThatThrownBy(() -> service.create(5L, expense("10", 3L, null, false), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("CATEGORY_MISMATCH");
    }

    @Test
    void anAllowanceItemCanTakeAnExpense() {
        Category pet = new Category();
        pet.setGroupType(CategoryGroup.ALLOWANCE);
        when(categories.requireInTracker(4L, 5L)).thenReturn(pet);

        var response = service.create(5L, expense("620", 4L, SpendType.NEED, false), ROD);

        assertThat(response.categoryId()).isEqualTo(4L);
    }

    @Test
    void anEntryOutsideTheBudgetDaysIsRejected() {
        doThrow(new ApiException(HttpStatus.BAD_REQUEST, "DATE_OUTSIDE_BUDGET", "x")).when(budget)
                .requireDateInBudget(5L, LocalDate.of(2026, 12, 8));

        assertThatThrownBy(() -> service.create(5L, expense("10", 1L, null, false), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("DATE_OUTSIDE_BUDGET");
        verify(repo, never()).save(any());
    }

    @Test
    void aViewerCannotAdd() {
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "READ_ONLY", "x")).when(members).requireWrite(5L, ROD);

        assertThatThrownBy(() -> service.create(5L, expense("10", 1L, null, false), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("READ_ONLY");
        verify(repo, never()).save(any());
    }

    @Test
    void deleteIsSoft() {
        Transaction t = row(TransactionType.EXPENSE, "10", null, null, false);
        when(repo.findByIdAndTrackerIdAndDeletedAtIsNull(100L, 5L)).thenReturn(Optional.of(t));

        service.delete(5L, 100L, ROD);

        assertThat(t.getDeletedAt()).isNotNull();
        verify(repo, never()).delete(any(Transaction.class));
    }

    @Test
    void cardsCountedInTheBalanceAddToTheRangeThatHoldsToday() {
        AccountService accounts = mock(AccountService.class);
        when(accounts.countedCards(1L)).thenReturn(java.util.List.of(new com.rpgjr.piggie.model.dto.account.AccountResponse(3L, "BPI", com.rpgjr.piggie.enums.AccountType.BANK, new BigDecimal("3000"), true, false, null, null)));
        when(accounts.defaultAccountId(5L)).thenReturn(9L);
        TransactionService withCards = new TransactionService(repo, members, trackers, budget, accounts, categories, moneyIn, reimbursements,
                mock(UserService.class), TestSupport.clockAt("2026-12-08T00:00:00Z"));

        assertThat(withCards.summary(5L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15), ROD).balance()).isEqualByComparingTo("3000");
        assertThat(withCards.summary(5L, LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 31), ROD).balance()).isEqualByComparingTo("0");
    }

    @Test
    void spendingIsTotalledByCashAndByCreditCardWithItsLimit() {
        AccountService accounts = mock(AccountService.class);
        var visa = new com.rpgjr.piggie.model.dto.account.AccountResponse(7L, "Visa", com.rpgjr.piggie.enums.AccountType.CREDIT_CARD,
                BigDecimal.ZERO, false, false, new BigDecimal("50000"), new BigDecimal("30"));
        when(accounts.activeOf(1L)).thenReturn(java.util.List.of(visa));
        when(accounts.byIds(org.mockito.ArgumentMatchers.anyCollection())).thenReturn(java.util.List.of(visa));
        Transaction cash = row(TransactionType.EXPENSE, "100", 1L, null, false);
        Transaction card = row(TransactionType.EXPENSE, "2500", 1L, null, false);
        card.setPaidWithAccountId(7L);
        when(repo.findByTrackerIdAndDeletedAtIsNullAndTxnDateBetweenOrderByTxnDateDescIdDesc(5L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15)))
                .thenReturn(List.of(cash, card));
        TransactionService withCards = new TransactionService(repo, members, trackers, budget, accounts, categories, moneyIn, reimbursements,
                mock(UserService.class), TestSupport.clockAt("2026-12-08T00:00:00Z"));

        var paidWith = withCards.summary(5L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15), ROD).paidWith();

        assertThat(paidWith).hasSize(2);
        assertThat(paidWith.get(0).name()).isEqualTo("Cash");
        assertThat(paidWith.get(0).total()).isEqualByComparingTo("100");
        assertThat(paidWith.get(1).total()).isEqualByComparingTo("2500");
        assertThat(paidWith.get(1).creditLimit()).isEqualByComparingTo("50000");
        assertThat(paidWith.get(1).targetPercent()).isEqualByComparingTo("30");
    }

    @Test
    void anEarlierCutoffCarriesWhatWasReceivedMinusWhatWasSpent() {
        when(budget.categoryGroupsIn(org.mockito.ArgumentMatchers.eq(5L), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
        when(budget.savedCutoffsBefore(5L, LocalDate.of(2026, 12, 1))).thenReturn(List.of(
                new BudgetService.SavedCutoff(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15)),
                new BudgetService.SavedCutoff(LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 30))));
        Transaction spent = row(TransactionType.EXPENSE, "400", 1L, null, false);
        spent.setTxnDate(LocalDate.of(2026, 11, 20));
        Transaction received = row(TransactionType.INCOME, "5000", 2L, null, false);
        received.setTxnDate(LocalDate.of(2026, 11, 22));
        when(repo.findByTrackerIdAndDeletedAtIsNullAndTxnDateBetweenOrderByTxnDateDescIdDesc(5L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)))
                .thenReturn(List.of(spent, received));
        Transaction now = row(TransactionType.INCOME, "2000", 2L, null, false);
        now.setTxnDate(LocalDate.of(2026, 12, 2));
        when(repo.findByTrackerIdAndDeletedAtIsNullAndTxnDateBetweenOrderByTxnDateDescIdDesc(5L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15)))
                .thenReturn(List.of(now));

        var summary = service.summary(5L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15), ROD);

        // Nov 1st: nothing logged. Nov 2nd: 5000 received minus 400 spent.
        assertThat(summary.carryover()).isEqualByComparingTo("4600");
        assertThat(summary.balance()).isEqualByComparingTo("6600");
    }

    @Test
    void rejectsABackwardsOrHugeRange() {
        assertThatThrownBy(() -> service.list(5L, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1), ROD))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.list(5L, LocalDate.of(2020, 1, 1), LocalDate.of(2026, 1, 1), ROD))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void summaryAddsUpIncomeExpenseNeedWantAndBadChoices() {
        SummaryResponse s = TransactionService.summarize(List.of(
                row(TransactionType.INCOME, "10000.00", null, null, false),
                row(TransactionType.EXPENSE, "300.25", 1L, SpendType.NEED, false),
                row(TransactionType.EXPENSE, "150.00", 2L, SpendType.WANT, true),
                row(TransactionType.EXPENSE, "49.75", 1L, null, false)));

        assertThat(s.income()).isEqualByComparingTo("10000.00");
        assertThat(s.expense()).isEqualByComparingTo("500.00");
        assertThat(s.balance()).isEqualByComparingTo("9500.00");
        assertThat(s.needTotal()).isEqualByComparingTo("300.25");
        assertThat(s.wantTotal()).isEqualByComparingTo("150.00");
        assertThat(s.badChoiceTotal()).isEqualByComparingTo("150.00");
        assertThat(s.byCategory()).hasSize(2);
        assertThat(s.byCategory().get(0).categoryId()).isEqualTo(1L);
        assertThat(s.byCategory().get(0).total()).isEqualByComparingTo("350.00");
    }

    @Test
    void aMonthlyBudgetReadFromItsSecondHalfStillCountsWhatTheFirstHalfSpent() {
        Category veg = new Category();
        veg.setId(1L);
        veg.setName("Vegetables");
        veg.setGroupType(CategoryGroup.EXPENSE);
        veg.setLimitAmount(new BigDecimal("1000"));
        when(categories.activeOf(5L)).thenReturn(List.of(veg));
        when(budget.categoryGroupsIn(org.mockito.ArgumentMatchers.eq(5L), any(), any())).thenReturn(List.of(java.util.Set.of(1L)));
        when(budget.periodsStartIn(org.mockito.ArgumentMatchers.eq(5L), any(), any())).thenReturn(Optional.of(LocalDate.of(2026, 12, 1)));
        Transaction earlier = row(TransactionType.EXPENSE, "300", 1L, null, false);
        earlier.setTxnDate(LocalDate.of(2026, 12, 9));
        when(repo.findByTrackerIdAndDeletedAtIsNullAndTxnDateBetweenOrderByTxnDateDescIdDesc(5L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(earlier));
        when(repo.findByTrackerIdAndDeletedAtIsNullAndTxnDateBetweenOrderByTxnDateDescIdDesc(5L, LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of());

        var summary = service.summary(5L, LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 31), ROD);

        assertThat(summary.expense()).isEqualByComparingTo("0");
        assertThat(summary.byCategory()).singleElement().satisfies(c -> {
            assertThat(c.total()).isEqualByComparingTo("300");
            assertThat(c.limit()).isEqualByComparingTo("1000");
        });
    }

    @Test
    void theBalanceIsThePoolOnlyWhatAMemberPaidIsOwedNotDeducted() {
        Transaction added = row(TransactionType.INCOME, "8000", 2L, null, false);
        Transaction poolSpend = row(TransactionType.EXPENSE, "1000", 1L, null, false);
        Transaction ownSpend = row(TransactionType.EXPENSE, "500", 1L, null, false);
        ownSpend.setPaidBy(2L);
        Transaction payout = row(TransactionType.REIMBURSEMENT, "200", null, null, false);

        SummaryResponse summary = TransactionService.summarize(List.of(added, poolSpend, ownSpend, payout));

        assertThat(summary.expense()).isEqualByComparingTo("1500");
        assertThat(summary.balance()).isEqualByComparingTo("6800");
    }
}
