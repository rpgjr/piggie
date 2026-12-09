package com.rpgjr.piggie.service.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.ReimbursementStatus;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.TransactionType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.transaction.ReimburseRequest;
import com.rpgjr.piggie.model.entity.transaction.ReimbursementAllocation;
import com.rpgjr.piggie.model.entity.transaction.Transaction;
import com.rpgjr.piggie.model.entity.user.User;
import com.rpgjr.piggie.repository.transaction.ReimbursementAllocationRepository;
import com.rpgjr.piggie.repository.transaction.TransactionRepository;
import com.rpgjr.piggie.service.account.AccountService;
import com.rpgjr.piggie.service.budget.BudgetService;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.user.UserService;

class ReimbursementServiceTest {

    private static final AuthUser ROD = new AuthUser(1L, "rod", Role.CREATOR, false);
    private static final long ANA = 2L;

    private TransactionRepository repo;
    private ReimbursementAllocationRepository allocations;
    private BudgetService budget;
    private ReimbursementService service;

    @BeforeEach
    void setUp() {
        repo = mock(TransactionRepository.class);
        allocations = mock(ReimbursementAllocationRepository.class);
        budget = mock(BudgetService.class);
        AccountService accounts = mock(AccountService.class);
        UserService users = mock(UserService.class);
        User ana = new User();
        ana.setId(ANA);
        ana.setDisplayName("Ana");
        when(users.findActiveById(ANA)).thenReturn(Optional.of(ana));
        when(accounts.defaultAccountId(5L)).thenReturn(9L);
        when(repo.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction t = i.getArgument(0);
            if (t.getId() == null) {
                t.setId(100L);
            }
            return t;
        });
        service = new ReimbursementService(repo, allocations, mock(TrackerMemberService.class), accounts, budget, users,
                TestSupport.clockAt("2026-12-10T04:00:00Z"));
    }

    private Transaction paidByAna(long id, String amount) {
        Transaction t = new Transaction();
        t.setId(id);
        t.setType(TransactionType.EXPENSE);
        t.setAmount(new BigDecimal(amount));
        t.setTxnDate(LocalDate.of(2026, 12, 9));
        t.setPaidBy(ANA);
        t.setReimbursementStatus(ReimbursementStatus.PENDING);
        when(repo.findByIdAndTrackerIdAndDeletedAtIsNull(id, 5L)).thenReturn(Optional.of(t));
        return t;
    }

    private static ReimburseRequest pay(long expenseId, String amount) {
        return new ReimburseRequest(List.of(new ReimburseRequest.Payout(ANA, List.of(new ReimburseRequest.Item(expenseId, new BigDecimal(amount))))), null);
    }

    @Test
    void aPayoutPaysAnExpenseBackInFullAndMarksItReimbursed() {
        Transaction dinner = paidByAna(7L, "1280");

        var done = service.reimburse(5L, pay(7L, "1280"), ROD);

        assertThat(done).singleElement().satisfies(p -> assertThat(p.amount()).isEqualByComparingTo("1280"));
        assertThat(dinner.getReimbursementStatus()).isEqualTo(ReimbursementStatus.REIMBURSED);
        assertThat(dinner.getReimbursedAmount()).isEqualByComparingTo("1280");
        verify(budget).requireDateInBudget(5L, LocalDate.of(2026, 12, 10));
    }

    @Test
    void aPartialPayoutLeavesTheRestOwed() {
        Transaction dinner = paidByAna(7L, "500");

        service.reimburse(5L, pay(7L, "250"), ROD);

        assertThat(dinner.getReimbursementStatus()).isEqualTo(ReimbursementStatus.PARTIAL);
        assertThat(dinner.getReimbursedAmount()).isEqualByComparingTo("250");
    }

    @Test
    void youCannotPayBackMoreThanIsOwed() {
        paidByAna(7L, "500");

        assertThatThrownBy(() -> service.reimburse(5L, pay(7L, "501"), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("TOO_MUCH");
    }

    @Test
    void anExpenseThePoolPaidCannotBeReimbursed() {
        Transaction pool = paidByAna(7L, "500");
        pool.setPaidBy(null);

        assertThatThrownBy(() -> service.reimburse(5L, pay(7L, "100"), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("NOT_OWED");
    }

    @Test
    void deletingAPayoutPutsWhatItPaidBackToOwed() {
        Transaction dinner = paidByAna(7L, "500");
        dinner.setReimbursedAmount(new BigDecimal("500"));
        dinner.setReimbursementStatus(ReimbursementStatus.REIMBURSED);
        Transaction payout = new Transaction();
        payout.setId(100L);
        ReimbursementAllocation a = new ReimbursementAllocation();
        a.setPayoutTxnId(100L);
        a.setExpenseTxnId(7L);
        a.setAmount(new BigDecimal("200"));
        when(allocations.findAllByPayoutTxnId(100L)).thenReturn(List.of(a));
        when(repo.findById(7L)).thenReturn(Optional.of(dinner));

        service.reverse(payout);

        assertThat(dinner.getReimbursedAmount()).isEqualByComparingTo("300");
        assertThat(dinner.getReimbursementStatus()).isEqualTo(ReimbursementStatus.PARTIAL);
    }

    @Test
    void whatTheExpenseIsWaitingForFollowsWhatWasPaidBack() {
        Transaction t = paidByAna(7L, "100");
        assertThat(ReimbursementService.statusOf(t)).isEqualTo(ReimbursementStatus.PENDING);
        t.setPaidBy(null);
        assertThat(ReimbursementService.statusOf(t)).isEqualTo(ReimbursementStatus.NOT_NEEDED);
    }

    @Test
    void undoingAnExpensesReimbursementDeletesItsPayoutAndMakesItOwedAgain() {
        Transaction dinner = paidByAna(7L, "500");
        dinner.setReimbursedAmount(new BigDecimal("500"));
        dinner.setReimbursementStatus(ReimbursementStatus.REIMBURSED);
        Transaction payout = new Transaction();
        payout.setId(100L);
        ReimbursementAllocation a = new ReimbursementAllocation();
        a.setPayoutTxnId(100L);
        a.setExpenseTxnId(7L);
        a.setAmount(new BigDecimal("500"));
        when(allocations.findAllByExpenseTxnIdIn(List.of(7L))).thenReturn(List.of(a));
        when(allocations.findAllByPayoutTxnId(100L)).thenReturn(List.of(a));
        when(repo.findById(100L)).thenReturn(Optional.of(payout));
        when(repo.findById(7L)).thenReturn(Optional.of(dinner));

        service.undoFor(5L, 7L, ROD);

        assertThat(payout.getDeletedAt()).isNotNull();
        assertThat(dinner.getReimbursementStatus()).isEqualTo(ReimbursementStatus.PENDING);
        assertThat(dinner.getReimbursedAmount()).isEqualByComparingTo("0");
    }
}
