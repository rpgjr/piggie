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
        SummaryResponse raw = summarize(rows(trackerId, from, to));
        Map<Long, BigDecimal> spent = raw.byCategory().stream().filter(c -> c.categoryId() != null)
                .collect(Collectors.toMap(CategoryTotal::categoryId, CategoryTotal::total));
        List<CategoryTotal> merged = new ArrayList<>();
        // Every budgeted item shows, even before anything is spent on it.
        java.util.Set<Long> inCutoff = budgetService.categoryIdsAt(trackerId, from);
        for (Category c : categoryService.activeOf(trackerId)) {
            if (c.getGroupType() != CategoryGroup.INCOME && inCutoff.contains(c.getId())) {
                merged.add(new CategoryTotal(c.getId(), c.getName(), spent.getOrDefault(c.getId(), BigDecimal.ZERO),
                        c.getLimitAmount()));
            }
        }
        raw.byCategory().stream().filter(c -> c.categoryId() == null)
                .forEach(c -> merged.add(new CategoryTotal(null, "Uncategorized", c.total(), null)));
        merged.sort(Comparator.comparing(CategoryTotal::total).reversed());
        BigDecimal carryover = carryover(trackerId, from);
        return new SummaryResponse(raw.income(), raw.expense(), carryover, carryover.add(raw.balance()), raw.needTotal(),
                raw.wantTotal(), raw.badChoiceTotal(), merged);
    }

    /**
     * What the cutoffs before this day left unspent, added up. Each cutoff leaves what it planned to receive (or what it
     * really received, if that was more) minus what was spent in it. So a cutoff nobody logged anything in passes on its
     * whole planned income.
     */
    private BigDecimal carryover(Long trackerId, LocalDate from) {
        List<BudgetService.PlannedIncome> earlier = budgetService.savedCutoffsBefore(trackerId, from);
        if (earlier.isEmpty()) {
            return BigDecimal.ZERO;
        }
        LocalDate first = earlier.stream().map(BudgetService.PlannedIncome::startsOn).min(LocalDate::compareTo).get();
        List<Transaction> rows = rows(trackerId, first, from.minusDays(1));
        BigDecimal total = BigDecimal.ZERO;
        for (BudgetService.PlannedIncome cutoff : earlier) {
            BigDecimal in = BigDecimal.ZERO;
            BigDecimal out = BigDecimal.ZERO;
            for (Transaction t : rows) {
                if (t.getTxnDate().isBefore(cutoff.startsOn()) || t.getTxnDate().isAfter(cutoff.endsOn())) {
                    continue;
                }
                if (t.getType() == TransactionType.INCOME) {
                    in = in.add(t.getAmount());
                } else if (t.getType() == TransactionType.EXPENSE) {
                    out = out.add(t.getAmount());
                }
            }
            total = total.add(in.max(cutoff.planned()).subtract(out));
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
        budgetService.requireDateInBudget(trackerId, request.txnDate());
        requireNotTooFarAhead(request.txnDate());
        Long before = t.getCategoryId();
        apply(t, request, trackerId, caller, LocalDateTime.now(clock));
        TransactionResponse saved = toResponses(List.of(transactionRepository.save(t))).get(0);
        if (before != null && !before.equals(t.getCategoryId())) {
            budgetService.releaseIncomeItem(trackerId, before);
        }
        return saved;
    }

    @Transactional
    public void delete(Long trackerId, Long id, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        Transaction t = load(trackerId, id);
        LocalDateTime now = LocalDateTime.now(clock);
        t.setDeletedAt(now);
        t.setUpdatedAt(now);
        t.setUpdatedBy(caller.id());
        transactionRepository.save(t);
        if (t.getCategoryId() != null) {
            budgetService.releaseIncomeItem(trackerId, t.getCategoryId());
        }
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
        if (categoryId == null) {
            if (!income) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "CATEGORY_REQUIRED", "Choose a budget item.");
            }
            // Money in that fits no income item becomes a new one in the budget, named after what it was.
            categoryId = budgetService.addIncomeItem(trackerId, r.txnDate(), r.description().trim(), r.amount());
        }
        Category category = categoryService.requireInTracker(categoryId, trackerId);
        budgetService.requireItemInCutoff(trackerId, r.txnDate(), category.getSourceCategoryId());
        // Money out can go to any item except an income one (expenses, allowance, savings, other). Money in goes to income.
        if ((category.getGroupType() == CategoryGroup.INCOME) != income) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CATEGORY_MISMATCH",
                    "That category does not fit an " + r.type().name().toLowerCase() + ".");
        }
        boolean expense = r.type() == TransactionType.EXPENSE;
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
        Map<Long, String> people = rows.stream().map(Transaction::getCreatedBy).distinct()
                .map(id -> userService.findActiveById(id))
                .flatMap(Optional::stream)
                .collect(Collectors.toMap(User::getId, User::getDisplayName));
        return rows.stream().map(t -> new TransactionResponse(t.getId(), t.getType(), t.getAmount(), t.getTxnDate(),
                t.getDescription(), t.getCategoryId(), t.getCategoryId() == null ? null : categories.get(t.getCategoryId()),
                t.getSpendType(), t.isBadChoice(), t.getNote(), t.getCreatedBy(),
                people.getOrDefault(t.getCreatedBy(), "Removed user"), t.getCreatedAt())).toList();
    }

    /** Pure maths on the rows, kept apart so it can be tested without a database. */
    static SummaryResponse summarize(List<Transaction> rows) {
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        BigDecimal need = BigDecimal.ZERO;
        BigDecimal want = BigDecimal.ZERO;
        BigDecimal bad = BigDecimal.ZERO;
        Map<Long, BigDecimal> byCategory = new LinkedHashMap<>();
        for (Transaction t : rows) {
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
        return new SummaryResponse(income, expense, BigDecimal.ZERO, income.subtract(expense), need, want, bad, totals);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
