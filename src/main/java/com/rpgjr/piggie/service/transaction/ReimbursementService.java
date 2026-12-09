package com.rpgjr.piggie.service.transaction;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.ReimbursementStatus;
import com.rpgjr.piggie.enums.TransactionType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.transaction.OwedResponse;
import com.rpgjr.piggie.model.dto.transaction.PayoutResponse;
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

import lombok.RequiredArgsConstructor;

/**
 * A member can pay for something in a shared tracker from their own pocket. The shared pool then owes them, and a payout
 * pays it back, whole or in part, for one expense or several. A payout is a REIMBURSEMENT row that takes money out of the
 * pool; its allocations say which expenses it paid back.
 */
@Service
@RequiredArgsConstructor
public class ReimbursementService {

    private static final EnumSet<ReimbursementStatus> OPEN = EnumSet.of(ReimbursementStatus.PENDING, ReimbursementStatus.PARTIAL);

    private final TransactionRepository transactionRepository;
    private final ReimbursementAllocationRepository allocationRepository;
    private final TrackerMemberService memberService;
    private final AccountService accountService;
    private final BudgetService budgetService;
    private final UserService userService;
    private final Clock clock;

    /** What the pool owes each member, with the expenses behind it. */
    @Transactional(readOnly = true)
    public List<OwedResponse> owed(Long trackerId, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        Map<Long, List<Transaction>> byPerson = openExpenses(trackerId).stream()
                .collect(Collectors.groupingBy(Transaction::getPaidBy, LinkedHashMap::new, Collectors.toList()));
        List<OwedResponse> out = new ArrayList<>();
        byPerson.forEach((userId, rows) -> {
            List<OwedResponse.Item> items = rows.stream().map(t -> new OwedResponse.Item(t.getId(), t.getTxnDate(), t.getDescription(),
                    t.getSpendType(), t.getAmount(), left(t))).toList();
            out.add(new OwedResponse(userId, nameOf(userId), items.stream().map(OwedResponse.Item::owed).reduce(BigDecimal.ZERO, BigDecimal::add), items));
        });
        return out;
    }

    /** All the pool still owes, for the summary. */
    @Transactional(readOnly = true)
    public BigDecimal owedTotal(Long trackerId) {
        return openExpenses(trackerId).stream().map(ReimbursementService::left).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Posts one payout per person and marks what they paid back. */
    @Transactional
    public List<PayoutResponse> reimburse(Long trackerId, ReimburseRequest request, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        LocalDate today = LocalDate.now(clock);
        LocalDate date = request.date() == null ? today : request.date();
        if (date.isAfter(today)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DATE_IN_FUTURE", "A payout cannot be dated in the future.");
        }
        budgetService.requireDateInBudget(trackerId, date);
        LocalDateTime now = LocalDateTime.now(clock);
        List<PayoutResponse> done = new ArrayList<>();
        for (ReimburseRequest.Payout payout : request.payouts()) {
            BigDecimal total = BigDecimal.ZERO;
            List<Transaction> expenses = new ArrayList<>();
            List<BigDecimal> amounts = new ArrayList<>();
            for (ReimburseRequest.Item item : payout.items()) {
                Transaction expense = transactionRepository.findByIdAndTrackerIdAndDeletedAtIsNull(item.expenseId(), trackerId)
                        .filter(t -> t.getType() == TransactionType.EXPENSE && payout.userId().equals(t.getPaidBy()))
                        .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "NOT_OWED", "That expense is not one this person paid for."));
                if (item.amount().compareTo(left(expense)) > 0) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_MUCH", "You can pay back at most what is still owed on an expense.");
                }
                expenses.add(expense);
                amounts.add(item.amount());
                total = total.add(item.amount());
            }
            Transaction row = new Transaction();
            row.setTrackerId(trackerId);
            row.setAccountId(accountService.defaultAccountId(trackerId));
            row.setType(TransactionType.REIMBURSEMENT);
            row.setAmount(total);
            row.setTxnDate(date);
            row.setDescription("Reimbursement to " + nameOf(payout.userId()));
            row.setPaidBy(payout.userId());
            row.setCreatedBy(caller.id());
            row.setCreatedAt(now);
            row.setUpdatedBy(caller.id());
            row.setUpdatedAt(now);
            Transaction saved = transactionRepository.save(row);
            for (int i = 0; i < expenses.size(); i++) {
                ReimbursementAllocation a = new ReimbursementAllocation();
                a.setPayoutTxnId(saved.getId());
                a.setExpenseTxnId(expenses.get(i).getId());
                a.setAmount(amounts.get(i));
                a.setCreatedAt(now);
                allocationRepository.save(a);
                Transaction expense = expenses.get(i);
                expense.setReimbursedAmount(expense.getReimbursedAmount().add(amounts.get(i)));
                expense.setReimbursementStatus(statusOf(expense));
                transactionRepository.save(expense);
            }
            done.add(new PayoutResponse(saved.getId(), payout.userId(), nameOf(payout.userId()), total));
        }
        return done;
    }

    /**
     * Undoes the reimbursement of one expense. A payout can cover several expenses, so everything that payout paid goes back
     * to being owed too.
     */
    @Transactional
    public void undoFor(Long trackerId, Long expenseId, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        transactionRepository.findByIdAndTrackerIdAndDeletedAtIsNull(expenseId, trackerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Transaction not found."));
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> payoutIds = allocationRepository.findAllByExpenseTxnIdIn(List.of(expenseId)).stream()
                .map(ReimbursementAllocation::getPayoutTxnId).distinct().toList();
        if (payoutIds.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_REIMBURSED", "Nothing was paid back for this.");
        }
        for (Long payoutId : payoutIds) {
            Transaction payout = transactionRepository.findById(payoutId).orElse(null);
            if (payout == null || payout.getDeletedAt() != null) {
                continue;
            }
            reverse(payout);
            payout.setDeletedAt(now);
            payout.setUpdatedAt(now);
            payout.setUpdatedBy(caller.id());
            transactionRepository.save(payout);
        }
    }

    /** Takes a payout back: what it paid goes back to being owed. The caller then deletes the payout row. */
    @Transactional
    public void reverse(Transaction payout) {
        for (ReimbursementAllocation a : allocationRepository.findAllByPayoutTxnId(payout.getId())) {
            transactionRepository.findById(a.getExpenseTxnId()).ifPresent(expense -> {
                expense.setReimbursedAmount(expense.getReimbursedAmount().subtract(a.getAmount()).max(BigDecimal.ZERO));
                expense.setReimbursementStatus(statusOf(expense));
                transactionRepository.save(expense);
            });
            allocationRepository.delete(a);
        }
    }

    /** The day of the last payout for each of these expenses, for the expenses that have been paid back at all. */
    @Transactional(readOnly = true)
    public Map<Long, LocalDate> lastPayoutDates(Collection<Long> expenseIds) {
        if (expenseIds.isEmpty()) {
            return Map.of();
        }
        List<ReimbursementAllocation> allocations = allocationRepository.findAllByExpenseTxnIdIn(expenseIds);
        Map<Long, LocalDate> payoutDay = transactionRepository
                .findAllById(allocations.stream().map(ReimbursementAllocation::getPayoutTxnId).distinct().toList()).stream()
                .collect(Collectors.toMap(Transaction::getId, Transaction::getTxnDate));
        Map<Long, LocalDate> out = new LinkedHashMap<>();
        for (ReimbursementAllocation a : allocations) {
            LocalDate day = payoutDay.get(a.getPayoutTxnId());
            if (day != null) {
                out.merge(a.getExpenseTxnId(), day, (x, y) -> x.isAfter(y) ? x : y);
            }
        }
        return out;
    }

    /** What an expense is waiting for, from what has been paid back so far. */
    public static ReimbursementStatus statusOf(Transaction expense) {
        if (expense.getPaidBy() == null) {
            return ReimbursementStatus.NOT_NEEDED;
        }
        BigDecimal paid = expense.getReimbursedAmount();
        return paid.signum() == 0 ? ReimbursementStatus.PENDING : paid.compareTo(expense.getAmount()) >= 0 ? ReimbursementStatus.REIMBURSED : ReimbursementStatus.PARTIAL;
    }

    private List<Transaction> openExpenses(Long trackerId) {
        return transactionRepository.findByTrackerIdAndDeletedAtIsNullAndPaidByIsNotNullAndReimbursementStatusInOrderByTxnDateAscIdAsc(trackerId, OPEN)
                .stream().filter(t -> t.getType() == TransactionType.EXPENSE).toList();
    }

    private static BigDecimal left(Transaction t) {
        return t.getAmount().subtract(t.getReimbursedAmount());
    }

    private String nameOf(Long userId) {
        return userService.findActiveById(userId).map(User::getDisplayName).orElse("Removed user");
    }
}
