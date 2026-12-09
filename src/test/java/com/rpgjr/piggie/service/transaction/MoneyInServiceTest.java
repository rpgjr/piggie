package com.rpgjr.piggie.service.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.enums.TransactionType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.entity.category.Category;
import com.rpgjr.piggie.model.entity.transaction.Transaction;
import com.rpgjr.piggie.repository.transaction.TransactionRepository;
import com.rpgjr.piggie.service.category.CategoryService;

class MoneyInServiceTest {

    private TransactionRepository repo;
    private CategoryService categories;
    private MoneyInService service;

    @BeforeEach
    void setUp() {
        repo = mock(TransactionRepository.class);
        categories = mock(CategoryService.class);
        service = new MoneyInService(repo, categories);
    }

    private static Category income(long id, String name) {
        Category c = new Category();
        c.setId(id);
        c.setName(name);
        c.setGroupType(CategoryGroup.INCOME);
        return c;
    }

    @Test
    void aSourceUsedBeforeReusesItsCategory() {
        when(categories.activeOf(5L)).thenReturn(List.of(income(7L, "Salary")));

        assertThat(service.categoryIdFor(5L, " salary ")).isEqualTo(7L);
        verify(categories, never()).createItem(anyLong(), any(), any(), any(), any());
    }

    @Test
    void aFirstUseMakesTheCategoryWithoutABudgetItem() {
        when(categories.activeOf(5L)).thenReturn(List.of());
        when(categories.createItem(5L, null, "Bonus", CategoryGroup.INCOME, null)).thenReturn(income(8L, "Bonus"));

        assertThat(service.categoryIdFor(5L, "Bonus")).isEqualTo(8L);
    }

    @Test
    void anythingOutsideTheFixedListIsRejected() {
        assertThatThrownBy(() -> service.categoryIdFor(5L, "Lottery"))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("SOURCE_REQUIRED");
        assertThatThrownBy(() -> service.categoryIdFor(5L, null)).isInstanceOf(ApiException.class);
    }

    @Test
    void receivedShowsEverySourceAndAddsUpWhatCameIn() {
        Transaction in = new Transaction();
        in.setType(TransactionType.INCOME);
        in.setAmount(new BigDecimal("7000"));
        in.setCategoryId(7L);
        Transaction out = new Transaction();
        out.setType(TransactionType.EXPENSE);
        out.setAmount(new BigDecimal("100"));
        when(repo.findByTrackerIdAndDeletedAtIsNullAndTxnDateBetweenOrderByTxnDateDescIdDesc(eq(5L), any(), any())).thenReturn(List.of(in, out));
        when(categories.nameOf(7L)).thenReturn("Contribution");

        var received = service.receivedBy(5L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        assertThat(received.keySet()).containsExactlyElementsOf(MoneyInService.SOURCES);
        assertThat(received.get("Contribution")).isEqualByComparingTo("7000");
        assertThat(received.get("Salary")).isEqualByComparingTo("0");
    }
}
