package com.rpgjr.piggie.service.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.enums.TransactionType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.entity.category.Category;
import com.rpgjr.piggie.model.entity.transaction.Transaction;
import com.rpgjr.piggie.repository.transaction.TransactionRepository;
import com.rpgjr.piggie.service.category.CategoryService;

import lombok.RequiredArgsConstructor;

/**
 * Money in is never budgeted, because what comes in differs every time. It is sorted under a fixed list of sources
 * instead, and a budget shows what was received under each.
 */
@Service
@RequiredArgsConstructor
public class MoneyInService {

    public static final List<String> SOURCES = List.of("Salary", "Contribution", "Bonus", "Gift", "Other");

    private final TransactionRepository transactionRepository;
    private final CategoryService categoryService;

    /** The Expense tracker's category for a source, made the first time it is used. */
    @Transactional
    public Long categoryIdFor(Long expenseTrackerId, String source) {
        String name = SOURCES.stream().filter(s -> s.equalsIgnoreCase(source == null ? "" : source.trim())).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "SOURCE_REQUIRED", "Choose where the money came from."));
        return categoryService.activeOf(expenseTrackerId).stream()
                .filter(c -> c.getGroupType() == CategoryGroup.INCOME && c.getSourceCategoryId() == null && c.getName().equalsIgnoreCase(name))
                .map(Category::getId).findFirst()
                .orElseGet(() -> categoryService.createItem(expenseTrackerId, null, name, CategoryGroup.INCOME, null).getId());
    }

    /** What was received between two days, by source. Every source in the list is there, even at zero. */
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> receivedBy(Long expenseTrackerId, LocalDate from, LocalDate to) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        SOURCES.forEach(s -> out.put(s, BigDecimal.ZERO));
        for (Transaction t : transactionRepository.findByTrackerIdAndDeletedAtIsNullAndTxnDateBetweenOrderByTxnDateDescIdDesc(expenseTrackerId, from, to)) {
            if (t.getType() != TransactionType.INCOME) {
                continue;
            }
            String name = t.getCategoryId() == null ? "Other" : categoryService.nameOf(t.getCategoryId());
            out.merge(name == null ? "Other" : name, t.getAmount(), BigDecimal::add);
        }
        return out;
    }
}
