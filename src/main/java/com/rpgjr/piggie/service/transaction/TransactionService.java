package com.rpgjr.piggie.service.transaction;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.enums.SpendType;
import com.rpgjr.piggie.enums.TrackerScope;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.enums.TransactionType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.transaction.SummaryResponse;
import com.rpgjr.piggie.model.dto.transaction.SummaryResponse.CategoryTotal;
import com.rpgjr.piggie.model.dto.transaction.TransactionRequest;
import com.rpgjr.piggie.model.dto.transaction.TransactionResponse;
import com.rpgjr.piggie.model.entity.category.Category;
import com.rpgjr.piggie.model.entity.transaction.Transaction;
import com.rpgjr.piggie.model.entity.user.User;
import com.rpgjr.piggie.repository.transaction.TransactionRepository;
import com.rpgjr.piggie.service.account.AccountService;
import com.rpgjr.piggie.service.budget.BudgetService;
import com.rpgjr.piggie.service.category.CategoryService;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;
import com.rpgjr.piggie.service.user.UserService;

import lombok.RequiredArgsConstructor;

/** Add, edit, delete and total the money that moved in an expense tracker. */
@Service
@RequiredArgsConstructor
public class TransactionService {

    private static final int MAX_RANGE_DAYS = 400;
    /** Entries can be logged for any day of the cutoff already begun, and up to this many days ahead of today. */
    private static final int MAX_DAYS_AHEAD = 7;

    private final TransactionRepository transactionRepository;
    private final TrackerMemberService memberService;
    private final TrackerService trackerService;
    private final BudgetService budgetService;
    private final AccountService accountService;
    private final CategoryService categoryService;
    private final MoneyInService moneyInService;
    private final ReimbursementService reimbursementService;
    private final UserService userService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<TransactionResponse> list(Long trackerId, LocalDate from, LocalDate to, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        requireRange(from, to);
        return toResponses(rows(trackerId, from, to));
    }

    @Transactional(readOnly = true)
    public SummaryResponse summary(Long trackerId, LocalDate from, LocalDate to, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        requireRange(from, to);
        List<Transaction> rangeRows = rows(trackerId, from, to);
        SummaryResponse raw = summarize(rangeRows);
        // A limit covers its whole budget period. Read part way through a monthly budget, the progress counts the month so far.
        LocalDate spanFrom = budgetService.periodsStartIn(trackerId, from, to).filter(d -> d.isBefore(from)).orElse(null);
        SummaryResponse progress = spanFrom == null ? raw : summarize(rows(trackerId, spanFrom, to));
        Map<Long, BigDecimal> spent = progress.byCategory().stream().filter(c -> c.categoryId() != null)
                .collect(Collectors.toMap(CategoryTotal::categoryId, CategoryTotal::total));
        List<CategoryTotal> merged = new ArrayList<>();
        // Every budgeted item shows, even before anything is spent on it.
        List<java.util.Set<Long>> groups = budgetService.categoryGroupsIn(trackerId, from, to);
        java.util.Set<Long> inRange = groups.stream().flatMap(java.util.Set::stream).collect(Collectors.toSet());
        // A range over more than one budget (a month of a per-cutoff budget) shows each item once, with the cutoffs added up.
        Map<String, CategoryTotal> byName = new java.util.LinkedHashMap<>();
        for (Category c : categoryService.activeOf(trackerId)) {
            if (c.getGroupType() != CategoryGroup.INCOME && inRange.contains(c.getId())) {
                CategoryTotal row = new CategoryTotal(c.getId(), c.getName(), spent.getOrDefault(c.getId(), BigDecimal.ZERO),
                        c.getLimitAmount());
                if (groups.size() < 2) {
                    merged.add(row);
                } else {
                    byName.merge(c.getName().trim().toLowerCase() + "/" + c.getGroupType(), row, (a, b) -> new CategoryTotal(a.categoryId(),
                            a.name(), a.total().add(b.total()), a.limit() == null ? b.limit() : b.limit() == null ? a.limit() : a.limit().add(b.limit())));
                }
            }
        }
        merged.addAll(byName.values());
        progress.byCategory().stream().filter(c -> c.categoryId() == null)
                .forEach(c -> merged.add(new CategoryTotal(null, "Uncategorized", c.total(), null)));
        merged.sort(Comparator.comparing(CategoryTotal::total).reversed());
        BigDecimal carryover = carryover(trackerId, from);
        List<SummaryResponse.CardBalance> cards = countedCards(trackerId, from, to);
        BigDecimal cardTotal = cards.stream().map(SummaryResponse.CardBalance::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new SummaryResponse(raw.income(), raw.expense(), carryover, carryover.add(raw.balance()).add(cardTotal), raw.needTotal(),
                raw.wantTotal(), raw.badChoiceTotal(), merged, spanFrom, reimbursementService.owedTotal(trackerId), cards,
                paidWith(trackerId, rangeRows));
    }

    /**
     * What was spent with each way of paying: cash first, then every card used in the range, and every credit card of the budget even
     * when nothing was spent on it, so its limit shows.
     */
    private List<SummaryResponse.PaidWith> paidWith(Long trackerId, List<Transaction> rows) {
        Map<Long, BigDecimal> byCard = new LinkedHashMap<>();
        BigDecimal cash = BigDecimal.ZERO;
        for (Transaction t : rows) {
            if (t.getType() != TransactionType.EXPENSE) {
                continue;
            }
            if (t.getPaidWithAccountId() == null) {
                cash = cash.add(t.getAmount());
            } else {
                byCard.merge(t.getPaidWithAccountId(), t.getAmount(), BigDecimal::add);
            }
        }
        Long budgetId = trackerService.parentIdOf(trackerId);
        java.util.Set<Long> ids = new java.util.LinkedHashSet<>(byCard.keySet());
        if (budgetId != null) {
            accountService.activeOf(budgetId).stream().filter(a -> a.type() == com.rpgjr.piggie.enums.AccountType.CREDIT_CARD).forEach(a -> ids.add(a.id()));
        }
        List<SummaryResponse.PaidWith> out = new ArrayList<>();
        out.add(new SummaryResponse.PaidWith(null, "Cash", com.rpgjr.piggie.enums.AccountType.CASH, cash, null, null));
        for (com.rpgjr.piggie.model.dto.account.AccountResponse a : accountService.byIds(ids)) {
            out.add(new SummaryResponse.PaidWith(a.id(), a.name(), a.type(), byCard.getOrDefault(a.id(), BigDecimal.ZERO), a.creditLimit(),
                    a.creditTargetPercent()));
        }
        return out;
    }

    /** Cards the budget counts in the balance add their balance to the range that holds today. */
    private List<SummaryResponse.CardBalance> countedCards(Long trackerId, LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(clock);
        Long budgetId = trackerService.parentIdOf(trackerId);
        if (budgetId == null || today.isBefore(from) || today.isAfter(to)) {
            return List.of();
        }
        return accountService.countedCards(budgetId).stream().map(c -> new SummaryResponse.CardBalance(c.name(), c.balance())).toList();
    }

    /**
     * What the cutoffs before this day left unspent, added up. Each saved cutoff leaves what was received in it minus what
     * was spent in it.
     */
    private BigDecimal carryover(Long trackerId, LocalDate from) {
        List<BudgetService.SavedCutoff> earlier = budgetService.savedCutoffsBefore(trackerId, from);
        if (earlier.isEmpty()) {
            return BigDecimal.ZERO;
        }
        LocalDate first = earlier.stream().map(BudgetService.SavedCutoff::startsOn).min(LocalDate::compareTo).get();
        List<Transaction> rows = rows(trackerId, first, from.minusDays(1));
        BigDecimal total = BigDecimal.ZERO;
        for (BudgetService.SavedCutoff cutoff : earlier) {
            BigDecimal in = BigDecimal.ZERO;
            BigDecimal out = BigDecimal.ZERO;
            for (Transaction t : rows) {
                if (t.getTxnDate().isBefore(cutoff.startsOn()) || t.getTxnDate().isAfter(cutoff.endsOn())) {
                    continue;
                }
                if (t.getType() == TransactionType.INCOME) {
                    in = in.add(t.getAmount());
                } else if (poolPaid(t)) {
                    out = out.add(t.getAmount());
                }
            }
            total = total.add(in.subtract(out));
        }
        return total;
    }

    @Transactional
    public TransactionResponse create(Long trackerId, TransactionRequest request, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        requireLedgerTracker(trackerId);
        budgetService.requireDateInBudget(trackerId, request.txnDate());
        requireNotTooFarAhead(request.txnDate());
        Transaction t = new Transaction();
        t.setTrackerId(trackerId);
        t.setAccountId(accountService.defaultAccountId(trackerId));
        t.setCreatedBy(caller.id());
        LocalDateTime now = LocalDateTime.now(clock);
        t.setCreatedAt(now);
        apply(t, request, trackerId, caller, now);
        return toResponses(List.of(transactionRepository.save(t))).get(0);
    }

    @Transactional
    public TransactionResponse update(Long trackerId, Long id, TransactionRequest request, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        Transaction t = load(trackerId, id);
        if (t.getType() == TransactionType.REIMBURSEMENT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PAYOUT_LOCKED", "A payout cannot be edited. Delete it and make another.");
        }
        if (t.getReimbursedAmount().signum() > 0 && (request.type() != t.getType() || request.amount().compareTo(t.getAmount()) != 0
                || !java.util.Objects.equals(request.paidBy(), t.getPaidBy()))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ALREADY_REIMBURSED",
                    "Part of this was already paid back. Delete the payout first to change its amount or who paid.");
        }
        budgetService.requireDateInBudget(trackerId, request.txnDate());
        requireNotTooFarAhead(request.txnDate());
        apply(t, request, trackerId, caller, LocalDateTime.now(clock));
        return toResponses(List.of(transactionRepository.save(t))).get(0);
    }

    @Transactional
    public void delete(Long trackerId, Long id, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        Transaction t = load(trackerId, id);
        if (t.getReimbursedAmount().signum() > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ALREADY_REIMBURSED", "Part of this was already paid back. Delete the payout first.");
        }
        if (t.getType() == TransactionType.REIMBURSEMENT) {
            reimbursementService.reverse(t);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        t.setDeletedAt(now);
        t.setUpdatedAt(now);
        t.setUpdatedBy(caller.id());
        transactionRepository.save(t);
    }

    // ---- helpers ----

    private void requireNotTooFarAhead(LocalDate date) {
        LocalDate latest = LocalDate.now(clock).plusDays(MAX_DAYS_AHEAD);
        if (date.isAfter(latest)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DATE_TOO_FAR",
                    "You can log entries up to " + MAX_DAYS_AHEAD + " days ahead. The latest date is " + latest + ".");
        }
    }

    private void requireLedgerTracker(Long trackerId) {
        if (trackerService.typeOf(trackerId) != TrackerType.EXPENSE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_TRACKER_TYPE",
                    "Transactions can be added to an Expense tracker.");
        }
    }

    private void apply(Transaction t, TransactionRequest r, Long trackerId, AuthUser caller, LocalDateTime now) {
        if (r.type() != TransactionType.EXPENSE && r.type() != TransactionType.INCOME) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_TYPE", "Choose Expense or Income.");
        }
        boolean income = r.type() == TransactionType.INCOME;
        Long categoryId = r.categoryId();
        if (income) {
            // Money in is not budgeted. It goes under a fixed source; an older entry may keep the category it already has.
            if (categoryId == null || r.source() != null) {
                categoryId = moneyInService.categoryIdFor(trackerId, r.source());
            }
        } else {
            if (blankToNull(r.description()) == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "DESCRIPTION_REQUIRED", "Enter what this was.");
            }
            if (categoryId == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "CATEGORY_REQUIRED", "Choose a budget item.");
            }
        }
        Category category = categoryService.requireInTracker(categoryId, trackerId);
        if (!income) {
            budgetService.requireItemInCutoff(trackerId, r.txnDate(), category.getSourceCategoryId());
        }
        // Money out can go to any item except an income one (expenses, allowance, savings, other). Money in goes to income.
        if ((category.getGroupType() == CategoryGroup.INCOME) != income) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CATEGORY_MISMATCH",
                    "That category does not fit an " + r.type().name().toLowerCase() + ".");
        }
        boolean expense = r.type() == TransactionType.EXPENSE;
        Long paidBy = expense ? requirePayer(trackerId, r.paidBy()) : null;
        t.setPaidBy(paidBy);
        t.setPaidWithAccountId(expense ? requirePaidWith(trackerId, r.paidWithId(), t.getPaidWithAccountId()) : null);
        t.setReimbursementStatus(ReimbursementService.statusOf(t));
        t.setType(r.type());
        t.setAmount(r.amount());
        t.setTxnDate(r.txnDate());
        t.setDescription(blankToNull(r.description()));
        t.setNote(blankToNull(r.note()));
        t.setCategoryId(categoryId);
        t.setSpendType(expense ? r.spendType() : null);
        t.setBadChoice(expense && Boolean.TRUE.equals(r.badChoice()));
        t.setUpdatedBy(caller.id());
        t.setUpdatedAt(now);
    }

    /** A member who paid from their own pocket has to be on a shared tracker. Null is the shared pool. */
    private Long requirePayer(Long trackerId, Long paidBy) {
        if (paidBy == null) {
            return null;
        }
        if (trackerService.byId(trackerId).scope() != TrackerScope.SHARED || !memberService.isMember(trackerId, paidBy)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PAID_BY_INVALID", "Choose the shared pool or a member of this tracker.");
        }
        return paidBy;
    }

    /** The card an expense was paid with has to be one of the budget's cards. Null is cash. An old entry may keep a card that was since removed. */
    private Long requirePaidWith(Long trackerId, Long paidWithId, Long current) {
        if (paidWithId == null || paidWithId.equals(current)) {
            return paidWithId;
        }
        Long budgetId = trackerService.parentIdOf(trackerId);
        if (budgetId == null || accountService.activeOf(budgetId).stream().noneMatch(a -> a.id().equals(paidWithId))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PAID_WITH_INVALID", "Choose cash or one of the budget's cards.");
        }
        return paidWithId;
    }

    /** Money the shared pool paid out: spending nobody covered personally, and payouts to members. */
    static boolean poolPaid(Transaction t) {
        return (t.getType() == TransactionType.EXPENSE && t.getPaidBy() == null) || t.getType() == TransactionType.REIMBURSEMENT;
    }

    private Transaction load(Long trackerId, Long id) {
        return transactionRepository.findByIdAndTrackerIdAndDeletedAtIsNull(id, trackerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Transaction not found."));
    }

    private List<Transaction> rows(Long trackerId, LocalDate from, LocalDate to) {
        return transactionRepository.findByTrackerIdAndDeletedAtIsNullAndTxnDateBetweenOrderByTxnDateDescIdDesc(
                trackerId, from, to);
    }

    private static void requireRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || from.plusDays(MAX_RANGE_DAYS).isBefore(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RANGE", "Choose a valid date range of up to 400 days.");
        }
    }

    private List<TransactionResponse> toResponses(List<Transaction> rows) {
        Map<Long, String> categories = rows.stream().map(Transaction::getCategoryId).filter(java.util.Objects::nonNull)
                .distinct().collect(Collectors.toMap(Function.identity(), id -> Optional.ofNullable(categoryService.nameOf(id)).orElse("")));
        Map<Long, String> people = rows.stream().flatMap(t -> java.util.stream.Stream.of(t.getCreatedBy(), t.getPaidBy())).filter(java.util.Objects::nonNull).distinct()
                .map(id -> userService.findActiveById(id))
                .flatMap(Optional::stream)
                .collect(Collectors.toMap(User::getId, User::getDisplayName));
        Map<Long, java.time.LocalDate> paidBackOn = reimbursementService.lastPayoutDates(rows.stream()
                .filter(t -> t.getReimbursedAmount().signum() > 0).map(Transaction::getId).toList());
        Map<Long, String> cardNames = accountService.byIds(rows.stream().map(Transaction::getPaidWithAccountId).filter(java.util.Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(com.rpgjr.piggie.model.dto.account.AccountResponse::id, com.rpgjr.piggie.model.dto.account.AccountResponse::name));
        return rows.stream().map(t -> new TransactionResponse(t.getId(), t.getType(), t.getAmount(), t.getTxnDate(),
                t.getDescription(), t.getCategoryId(), t.getCategoryId() == null ? null : categories.get(t.getCategoryId()),
                t.getSpendType(), t.isBadChoice(), t.getNote(), t.getCreatedBy(),
                people.getOrDefault(t.getCreatedBy(), "Removed user"), t.getCreatedAt(),
                t.getPaidBy(), t.getPaidBy() == null ? null : people.getOrDefault(t.getPaidBy(), "Removed user"), t.getReimbursementStatus(),
                t.getReimbursedAmount(), paidBackOn.get(t.getId()), t.getPaidWithAccountId(),
                t.getPaidWithAccountId() == null ? null : cardNames.get(t.getPaidWithAccountId()))).toList();
    }

    /** Pure maths on the rows, kept apart so it can be tested without a database. */
    static SummaryResponse summarize(List<Transaction> rows) {
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        BigDecimal need = BigDecimal.ZERO;
        BigDecimal want = BigDecimal.ZERO;
        BigDecimal bad = BigDecimal.ZERO;
        BigDecimal poolOut = BigDecimal.ZERO;
        Map<Long, BigDecimal> byCategory = new LinkedHashMap<>();
        for (Transaction t : rows) {
            if (poolPaid(t)) {
                poolOut = poolOut.add(t.getAmount());
            }
            if (t.getType() == TransactionType.INCOME) {
                income = income.add(t.getAmount());
            } else if (t.getType() == TransactionType.EXPENSE) {
                expense = expense.add(t.getAmount());
                if (t.getSpendType() == SpendType.NEED) {
                    need = need.add(t.getAmount());
                } else if (t.getSpendType() == SpendType.WANT) {
                    want = want.add(t.getAmount());
                }
                if (t.isBadChoice()) {
                    bad = bad.add(t.getAmount());
                }
                byCategory.merge(t.getCategoryId() == null ? 0L : t.getCategoryId(), t.getAmount(), BigDecimal::add);
            }
        }
        List<CategoryTotal> totals = byCategory.entrySet().stream()
                .sorted(Map.Entry.<Long, BigDecimal>comparingByValue().reversed())
                .map(e -> new CategoryTotal(e.getKey() == 0L ? null : e.getKey(), null, e.getValue(), null)).toList();
        return new SummaryResponse(income, expense, BigDecimal.ZERO, income.subtract(poolOut), need, want, bad, totals);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
