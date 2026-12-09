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
    private TransactionService service;

    @BeforeEach
    void setUp() {
        repo = mock(TransactionRepository.class);
        members = mock(TrackerMemberService.class);
        trackers = mock(TrackerService.class);
        categories = mock(CategoryService.class);
        AccountService accounts = mock(AccountService.class);
        service = new TransactionService(repo, members, trackers, accounts, categories, mock(UserService.class),
                TestSupport.clockAt("2026-12-08T00:00:00Z"));
        when(trackers.typeOf(5L)).thenReturn(TrackerType.EXPENSE);
        when(accounts.defaultAccountId(5L)).thenReturn(9L);
        when(repo.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction t = i.getArgument(0);
            t.setId(100L);
            return t;
        });
    }

    private static TransactionRequest expense(String amount, Long categoryId, SpendType spend, boolean bad) {
        return new TransactionRequest(TransactionType.EXPENSE, new BigDecimal(amount), LocalDate.of(2026, 12, 8),
                " Lunch ", categoryId, spend, bad, null);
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
        var response = service.create(5L, expense("120.50", null, SpendType.NEED, false), ROD);

        assertThat(response.description()).isEqualTo("Lunch");
        assertThat(response.amount()).isEqualByComparingTo("120.50");
        assertThat(response.createdBy()).isEqualTo(1L);
        verify(members).requireWrite(5L, ROD);
    }

    @Test
    void anIncomeIgnoresNeedWantAndBadChoice() {
        var income = new TransactionRequest(TransactionType.INCOME, new BigDecimal("5000"), LocalDate.of(2026, 12, 15),
                "Salary", null, SpendType.WANT, true, null);

        var response = service.create(5L, income, ROD);

        assertThat(response.spendType()).isNull();
        assertThat(response.badChoice()).isFalse();
    }

    @Test
    void onlyAnExpenseTrackerTakesTransactions() {
        when(trackers.typeOf(6L)).thenReturn(TrackerType.DEBT);

        assertThatThrownBy(() -> service.create(6L, expense("10", null, null, false), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("UNSUPPORTED_TRACKER_TYPE");
        verify(repo, never()).save(any());
    }

    @Test
    void aTransferIsNotSupportedYet() {
        var transfer = new TransactionRequest(TransactionType.TRANSFER, BigDecimal.TEN, LocalDate.of(2026, 12, 8),
                null, null, null, false, null);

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
    void aViewerCannotAdd() {
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "READ_ONLY", "x")).when(members).requireWrite(5L, ROD);

        assertThatThrownBy(() -> service.create(5L, expense("10", null, null, false), ROD))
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
}
