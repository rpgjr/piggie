package com.rpgjr.piggie.service.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.model.entity.category.Category;
import com.rpgjr.piggie.repository.category.CategoryRepository;
import com.rpgjr.piggie.service.category.CategoryService.ItemSpec;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;

class CategoryServiceTest {

    private CategoryRepository repo;
    private CategoryService service;

    @BeforeEach
    void setUp() {
        repo = mock(CategoryRepository.class);
        service = new CategoryService(repo, mock(TrackerMemberService.class), TestSupport.clockAt("2026-12-08T00:00:00Z"));
        when(repo.save(any(Category.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static Category linked(long id, long source, String name) {
        Category c = new Category();
        c.setId(id);
        c.setSourceCategoryId(source);
        c.setName(name);
        c.setGroupType(CategoryGroup.EXPENSE);
        c.setLimitAmount(new BigDecimal("500"));
        return c;
    }

    @Test
    void itemNamesAreNotUnique() {
        Category a = service.createItem(5L, 1L, "Salary", CategoryGroup.INCOME, null);
        Category b = service.createItem(5L, 1L, "Salary", CategoryGroup.INCOME, null);

        assertThat(a.getName()).isEqualTo(b.getName());
    }

    @Test
    void syncingUpdatesTheLimitOfAnItemThatIsStillInTheBudget() {
        Category rent = linked(10L, 1L, "Rent");
        when(repo.findByTrackerIdAndSourceCategoryId(20L, 1L)).thenReturn(java.util.Optional.of(rent));
        when(repo.findAllByTrackerIdAndSourceCategoryIdIsNotNullAndArchivedAtIsNull(20L)).thenReturn(List.of(rent));

        service.syncLinked(20L, List.of(new ItemSpec(1L, "Rent", CategoryGroup.EXPENSE, new BigDecimal("9000"))), List.of());

        assertThat(rent.getLimitAmount()).isEqualByComparingTo("9000");
        assertThat(rent.getArchivedAt()).isNull();
    }

    @Test
    void anItemRemovedFromTheBudgetLeavesTheExpenseTrackerUnlessEntriesWereLoggedOnIt() {
        Category unused = linked(11L, 2L, "Pet");
        Category used = linked(12L, 3L, "Office");
        when(repo.findAllByTrackerIdAndSourceCategoryIdIsNotNullAndArchivedAtIsNull(20L)).thenReturn(List.of(unused, used));
        when(repo.findByTrackerIdAndSourceCategoryId(20L, 2L)).thenReturn(java.util.Optional.of(unused));
        when(repo.findByTrackerIdAndSourceCategoryId(20L, 3L)).thenReturn(java.util.Optional.of(used));
        when(repo.countEntries(11L)).thenReturn(0L);
        when(repo.countEntries(12L)).thenReturn(4L);

        service.syncLinked(20L, List.of(), List.of(2L, 3L));

        assertThat(unused.getArchivedAt()).isNotNull();
        assertThat(used.getArchivedAt()).isNull();
        assertThat(used.getLimitAmount()).isNull();
    }

    @Test
    void anIncomeItemRemovedFromTheBudgetTakesItsEntriesWithIt() {
        Category salary = linked(13L, 4L, "Salary");
        salary.setGroupType(CategoryGroup.INCOME);
        when(repo.findByTrackerIdAndSourceCategoryId(20L, 4L)).thenReturn(java.util.Optional.of(salary));
        when(repo.countEntries(13L)).thenReturn(1L);

        service.syncLinked(20L, List.of(), List.of(4L));

        org.mockito.Mockito.verify(repo).deleteEntries(org.mockito.ArgumentMatchers.eq(13L), any());
        assertThat(salary.getArchivedAt()).isNotNull();
    }

    @Test
    void renamingAnIncomeItemRelabelsEntriesThatCarriedItsOldName() {
        Category salary = linked(13L, 4L, "Salawy");
        salary.setGroupType(CategoryGroup.INCOME);
        when(repo.findByTrackerIdAndSourceCategoryId(20L, 4L)).thenReturn(java.util.Optional.of(salary));

        service.syncLinked(20L, List.of(new ItemSpec(4L, "Salary", CategoryGroup.INCOME, new BigDecimal("99000"))), List.of());

        org.mockito.Mockito.verify(repo).renameEntries(13L, "Salawy", "Salary");
        assertThat(salary.getName()).isEqualTo("Salary");
    }
}
