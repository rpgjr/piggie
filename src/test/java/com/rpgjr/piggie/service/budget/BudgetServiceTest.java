package com.rpgjr.piggie.service.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.BudgetStatus;
import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.TrackerRole;
import com.rpgjr.piggie.enums.TrackerScope;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.budget.ApplyRequest;
import com.rpgjr.piggie.model.dto.budget.ApplyResponse;
import com.rpgjr.piggie.model.dto.budget.PeriodRequest;
import com.rpgjr.piggie.model.dto.budget.PeriodRequest.ItemInput;
import com.rpgjr.piggie.model.dto.budget.PeriodResponse;
import com.rpgjr.piggie.model.dto.tracker.TrackerResponse;
import com.rpgjr.piggie.model.entity.budget.BudgetLine;
import com.rpgjr.piggie.model.entity.budget.BudgetPeriod;
import com.rpgjr.piggie.model.entity.budget.BudgetSeries;
import com.rpgjr.piggie.model.entity.budget.BudgetSeriesItem;
import com.rpgjr.piggie.model.entity.budget.BudgetSection;
import com.rpgjr.piggie.model.entity.category.Category;
import com.rpgjr.piggie.repository.budget.BudgetLineRepository;
import com.rpgjr.piggie.repository.budget.BudgetPeriodRepository;
import com.rpgjr.piggie.repository.budget.BudgetSeriesItemRepository;
import com.rpgjr.piggie.repository.budget.BudgetSeriesRepository;
import com.rpgjr.piggie.repository.budget.BudgetSectionRepository;
import com.rpgjr.piggie.service.category.CategoryService;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;

class BudgetServiceTest {

    private static final AuthUser ROD = new AuthUser(1L, "rod", Role.CREATOR, false);
    private static final long BUDGET = 5L;

    private BudgetSectionRepository sections;
    private BudgetPeriodRepository periods;
    private BudgetLineRepository lines;
    private BudgetSeriesRepository seriesRepo;
    private BudgetSeriesItemRepository seriesItemRepo;
    private CategoryService categories;
    private com.rpgjr.piggie.service.transaction.MoneyInService moneyIn;
    private TrackerService trackers;
    private TrackerMemberService members;
    private BudgetService service;

    private final List<BudgetPeriod> storedPeriods = new ArrayList<>();
    private final List<BudgetLine> storedLines = new ArrayList<>();
    private final List<BudgetSeries> storedSeries = new ArrayList<>();
    private final List<BudgetSeriesItem> storedSeriesItems = new ArrayList<>();
    private final Map<Long, Category> storedCategories = new java.util.HashMap<>();
    private long nextId = 100;
    /** The budget's one expense tracker, once something created it. */
    private Long expenseId;

    @BeforeEach
    void setUp() {
        sections = mock(BudgetSectionRepository.class);
        periods = mock(BudgetPeriodRepository.class);
        lines = mock(BudgetLineRepository.class);
        seriesRepo = mock(BudgetSeriesRepository.class);
        seriesItemRepo = mock(BudgetSeriesItemRepository.class);
        categories = mock(CategoryService.class);
        moneyIn = mock(com.rpgjr.piggie.service.transaction.MoneyInService.class);
        trackers = mock(TrackerService.class);
        members = mock(TrackerMemberService.class);
        service = new BudgetService(sections, periods, lines, seriesRepo, seriesItemRepo, categories, moneyIn, trackers, members,
                TestSupport.clockAt("2026-12-08T00:00:00Z"));

        when(trackers.typeOf(BUDGET)).thenReturn(TrackerType.BUDGET);
        when(trackers.createLinkedExpense(eq(BUDGET), anyString(), anyString())).thenAnswer(i -> {
            expenseId = 77L;
            return 77L;
        });
        when(trackers.expenseIdOf(BUDGET)).thenAnswer(i -> java.util.Optional.ofNullable(expenseId));
        when(trackers.byId(BUDGET)).thenReturn(tracker(15));
        BudgetSection income = section(1L, "Income", CategoryGroup.INCOME);
        BudgetSection expenses = section(2L, "Expenses", CategoryGroup.EXPENSE);
        when(sections.findAllByTrackerIdAndArchivedAtIsNullOrderBySortOrderAscIdAsc(BUDGET)).thenReturn(List.of(income, expenses));
        when(sections.findByIdAndTrackerIdAndArchivedAtIsNull(1L, BUDGET)).thenReturn(java.util.Optional.of(income));
        when(sections.findByIdAndTrackerIdAndArchivedAtIsNull(2L, BUDGET)).thenReturn(java.util.Optional.of(expenses));

        when(periods.findByTrackerIdAndBudgetMonthAndCutoffSlot(anyLong(), anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenAnswer(i -> storedPeriods.stream().filter(p -> p.getBudgetMonth().equals(i.getArgument(1))
                        && p.getCutoffSlot() == (int) i.getArgument(2)).findFirst());
        when(periods.save(any(BudgetPeriod.class))).thenAnswer(i -> {
            BudgetPeriod p = i.getArgument(0);
            if (p.getId() == null) {
                p.setId(nextId++);
                storedPeriods.add(p);
            }
            return p;
        });
        when(lines.save(any(BudgetLine.class))).thenAnswer(i -> {
            BudgetLine l = i.getArgument(0);
            if (!storedLines.contains(l)) {
                storedLines.add(l);
            }
            return l;
        });
        when(lines.findAllByPeriodId(anyLong())).thenAnswer(i -> storedLines.stream().filter(l -> l.getPeriodId().equals(i.getArgument(0))).toList());
        when(lines.findByPeriodIdAndCategoryId(anyLong(), anyLong())).thenAnswer(i -> storedLines.stream()
                .filter(l -> l.getPeriodId().equals(i.getArgument(0)) && l.getCategoryId().equals(i.getArgument(1))).findFirst());
        org.mockito.Mockito.doAnswer(i -> storedLines.remove(i.getArgument(0))).when(lines).delete(any(BudgetLine.class));

        when(periods.findAllByTrackerId(anyLong())).thenAnswer(i -> new ArrayList<>(storedPeriods));
        when(seriesRepo.save(any(BudgetSeries.class))).thenAnswer(i -> {
            BudgetSeries x = i.getArgument(0);
            if (x.getId() == null) {
                x.setId(nextId++);
                storedSeries.add(x);
            }
            return x;
        });
        when(seriesRepo.findById(anyLong())).thenAnswer(i -> storedSeries.stream().filter(x -> x.getId().equals(i.getArgument(0))).findFirst());
        when(seriesRepo.findAllByTrackerIdAndStoppedAtIsNullOrderByIdDesc(anyLong())).thenAnswer(i -> storedSeries.stream()
                .filter(x -> x.getStoppedAt() == null).sorted(java.util.Comparator.comparing(BudgetSeries::getId).reversed()).toList());
        when(seriesRepo.findAllByStoppedAtIsNull()).thenAnswer(i -> storedSeries.stream().filter(x -> x.getStoppedAt() == null).toList());
        when(seriesItemRepo.save(any(BudgetSeriesItem.class))).thenAnswer(i -> {
            BudgetSeriesItem x = i.getArgument(0);
            storedSeriesItems.add(x);
            return x;
        });
        when(seriesItemRepo.findAllBySeriesIdOrderByIdAsc(anyLong())).thenAnswer(i -> storedSeriesItems.stream()
                .filter(x -> x.getSeriesId().equals(i.getArgument(0))).toList());

        when(categories.createItem(eq(BUDGET), any(), anyString(), any(), any())).thenAnswer(i -> {
            Category c = new Category();
            c.setId(nextId++);
            c.setSectionId(i.getArgument(1));
            c.setName(i.getArgument(2));
            c.setGroupType(i.getArgument(3));
            storedCategories.put(c.getId(), c);
            return c;
        });
        org.mockito.Mockito.doAnswer(i -> {
            storedCategories.get(i.<Long>getArgument(1)).setName(i.getArgument(2));
            return null;
        }).when(categories).rename(anyLong(), anyLong(), anyString());
        org.mockito.Mockito.doAnswer(i -> {
            storedCategories.get(i.<Long>getArgument(1)).setArchivedAt(java.time.LocalDateTime.now());
            return null;
        }).when(categories).archive(anyLong(), anyLong());
        when(categories.byIds(any())).thenAnswer(i -> ((Collection<Long>) i.getArgument(0)).stream()
                .map(storedCategories::get).filter(c -> c != null && c.getArchivedAt() == null).toList());
    }

    @Test
    void aMonthlyBudgetIsOnePeriodForTheWholeMonth() {
        TrackerResponse base = tracker(15);
        TrackerResponse monthly = new TrackerResponse(base.id(), base.name(), base.type(), base.scope(), null, 15, 30, null, null, 1L, null,
                TrackerRole.OWNER, true, false, null, com.rpgjr.piggie.enums.BudgetCadence.MONTHLY);

        assertThat(BudgetService.rangeFor(monthly, java.time.YearMonth.of(2026, 12), 1))
                .containsExactly(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
    }

    private static TrackerResponse tracker(int cutoff1) {
        return new TrackerResponse(BUDGET, "Monthly Budget", TrackerType.BUDGET, TrackerScope.PERSONAL, null, cutoff1, 30,
                null, null, 1L, null, TrackerRole.OWNER, true, false, null, null);
    }

    private static BudgetSection section(Long id, String name, CategoryGroup kind) {
        BudgetSection s = new BudgetSection();
        s.setId(id);
        s.setName(name);
        s.setKind(kind);
        return s;
    }

    /** What is on screen for a cutoff, as the save request would carry it. */
    private List<ItemInput> onScreen(String month, int slot) {
        List<ItemInput> out = new ArrayList<>();
        for (PeriodResponse.Section sec : service.period(BUDGET, month, slot, ROD).sections()) {
            if (sec.kind() == CategoryGroup.INCOME) {
                continue; // money in is not budgeted, so it is never sent back
            }
            for (PeriodResponse.Line l : sec.lines()) {
                out.add(new ItemInput(l.itemId(), sec.id(), l.name(), l.planned()));
            }
        }
        return out;
    }

    private PeriodResponse save(String month, int slot, List<ItemInput> items) {
        return service.saveBudget(BUDGET, month, slot, new PeriodRequest(items), ROD);
    }

    /** Adds one item to a cutoff and saves, the way a person adds an item and then clicks Save budget. */
    private PeriodResponse add(String month, int slot, long sectionId, String name, String planned) {
        List<ItemInput> items = onScreen(month, slot);
        items.add(new ItemInput(null, sectionId, name, new BigDecimal(planned)));
        return save(month, slot, items);
    }

    private PeriodResponse setAmount(String month, int slot, long itemId, String planned) {
        return save(month, slot, onScreen(month, slot).stream()
                .map(i -> i.id() != null && i.id() == itemId ? new ItemInput(i.id(), i.sectionId(), i.name(), new BigDecimal(planned)) : i).toList());
    }

    private PeriodResponse remove(String month, int slot, long itemId) {
        return save(month, slot, onScreen(month, slot).stream().filter(i -> i.id() == null || i.id() != itemId).toList());
    }

    @Test
    void excessIsIncomeMinusEverythingGoingOut() {
        Map<CategoryGroup, BigDecimal> kinds = new EnumMap<>(CategoryGroup.class);
        kinds.put(CategoryGroup.INCOME, new BigDecimal("30000"));
        kinds.put(CategoryGroup.SAVINGS, new BigDecimal("5000"));
        kinds.put(CategoryGroup.EXPENSE, new BigDecimal("18000.50"));
        kinds.put(CategoryGroup.ALLOWANCE, new BigDecimal("3000"));

        assertThat(BudgetService.totals(kinds).excess()).isEqualByComparingTo("3999.50");
    }

    @Test
    void firstCutoffEndsOnTheCutoffDayAndTheSecondRunsToMonthEnd() {
        YearMonth feb = YearMonth.of(2027, 2);

        assertThat(BudgetService.rangeFor(tracker(15), feb, 1)).containsExactly(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 15));
        assertThat(BudgetService.rangeFor(tracker(15), feb, 2)).containsExactly(LocalDate.of(2027, 2, 16), LocalDate.of(2027, 2, 28));
        assertThat(BudgetService.rangeFor(tracker(30), feb, 1)[1]).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    @Test
    void aCutoffWithNothingSavedIsEmptyAndStoresNothing() {
        PeriodResponse response = service.period(BUDGET, "2026-12", 1, ROD);

        assertThat(response.stored()).isFalse();
        assertThat(response.sections()).hasSize(2);
        assertThat(response.sections().get(1).lines()).isEmpty();
        assertThat(response.totals().excess()).isEqualByComparingTo("0");
        verify(periods, never()).save(any());
    }

    @Test
    void anItemAddedToOneCutoffDoesNotAppearInAnother() {
        add("2026-12", 1, 2, "Salary", "30000");

        PeriodResponse first = service.period(BUDGET, "2026-12", 1, ROD);
        PeriodResponse second = service.period(BUDGET, "2026-12", 2, ROD);
        PeriodResponse nextMonth = service.period(BUDGET, "2027-01", 1, ROD);

        assertThat(first.totals().expenses()).isEqualByComparingTo("30000");
        assertThat(second.totals().expenses()).isEqualByComparingTo("0");
        assertThat(nextMonth.totals().expenses()).isEqualByComparingTo("0");
    }

    @Test
    void twoItemsCanShareTheSameName() {
        add("2026-12", 1, 2, "Salary", "20000");
        add("2026-12", 1, 2, "Salary", "10000");

        PeriodResponse response = service.period(BUDGET, "2026-12", 1, ROD);

        assertThat(response.sections().get(1).lines()).extracting(l -> l.name()).containsExactly("Salary", "Salary");
        assertThat(response.totals().expenses()).isEqualByComparingTo("30000");
    }

    @Test
    void savingChangesTheAmountsOfThatCutoffOnly() {
        PeriodResponse added = add("2026-12", 1, 2, "Rent", "8000");
        long itemId = added.sections().get(1).lines().get(0).itemId();

        PeriodResponse response = setAmount("2026-12", 1, itemId, "9500");

        assertThat(response.totals().expenses()).isEqualByComparingTo("9500");
    }

    @Test
    void anItemThatIsNotInThisCutoffIsRejected() {
        assertThatThrownBy(() -> save("2026-12", 1, List.of(new ItemInput(999L, 2L, "Ghost", BigDecimal.ONE))))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("ITEM_NOT_FOUND");
    }

    @Test
    void removingAnItemTakesItOutOfThatCutoffOnly() {
        long id = add("2026-12", 1, 2, "Rent", "8000").sections().get(1).lines().get(0).itemId();
        add("2026-12", 2, 2, "Rent", "8000");

        remove("2026-12", 1, id);

        assertThat(service.period(BUDGET, "2026-12", 1, ROD).totals().expenses()).isEqualByComparingTo("0");
        assertThat(service.period(BUDGET, "2026-12", 2, ROD).totals().expenses()).isEqualByComparingTo("8000");
        verify(categories).archive(BUDGET, id);
    }

    @Test
    void nothingIsStoredUntilTheBudgetIsSaved() {
        // looking at a cutoff, or adding items on screen, writes nothing: only saveBudget does
        service.period(BUDGET, "2026-12", 1, ROD);

        assertThat(storedPeriods).isEmpty();
        assertThat(storedLines).isEmpty();
        verify(categories, never()).createItem(anyLong(), any(), anyString(), any(), any());
    }

    @Test
    void savingRenamesKeepsAndRemovesItemsInOneStep() {
        add("2026-12", 1, 2, "Rent", "8000");
        add("2026-12", 1, 2, "Snacks", "1500");
        List<ItemInput> screen = onScreen("2026-12", 1);
        long rent = screen.get(0).id();

        PeriodResponse saved = save("2026-12", 1, List.of(
                new ItemInput(rent, 2L, "House rent", new BigDecimal("9000")),
                new ItemInput(null, 2L, "Fuel", new BigDecimal("2000"))));

        assertThat(saved.sections().get(1).lines()).extracting(l -> l.name()).containsExactly("House rent", "Fuel");
        assertThat(saved.totals().expenses()).isEqualByComparingTo("11000");
        verify(categories).rename(BUDGET, rent, "House rent");
    }

    @Test
    void savingTheBudgetDoesNotCreateAnExpenseTracker() {
        long id = add("2026-12", 1, 2, "Rent", "8000").sections().get(1).lines().get(0).itemId();

        PeriodResponse saved = setAmount("2026-12", 1, id, "9000");

        assertThat(saved.status()).isEqualTo(BudgetStatus.SAVED);
        assertThat(saved.expenseTrackerId()).isNull();
        verify(trackers, never()).createLinkedExpense(anyLong(), anyString(), anyString());
        verify(categories, never()).syncLinked(anyLong(), org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyCollection());
    }

    @Test
    void onceTheExpenseTrackerExistsEveryChangeToTheBudgetUpdatesItAutomatically() {
        long id = add("2026-12", 1, 2, "Rent", "8000").sections().get(1).lines().get(0).itemId();
        service.createExpense(BUDGET, "2026-12", 1, ROD);
        org.mockito.Mockito.clearInvocations(categories);

        setAmount("2026-12", 1, id, "9000");
        verify(categories, times(1)).syncLinked(eq(77L), org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyCollection());

        add("2026-12", 1, 2, "Groceries", "6000");
        verify(categories, times(2)).syncLinked(eq(77L), org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyCollection());

        remove("2026-12", 1, id);
        verify(categories, times(3)).syncLinked(eq(77L), org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyCollection());
        verify(trackers, times(1)).createLinkedExpense(eq(BUDGET), anyString(), anyString());
    }

    @Test
    void anEmptyBudgetCanCreateItsExpenseTrackerBecauseMoneyInIsNotBudgeted() {
        PeriodResponse response = service.createExpense(BUDGET, "2026-12", 1, ROD);

        assertThat(response.expenseTrackerId()).isEqualTo(77L);
        verify(trackers, times(1)).createLinkedExpense(eq(BUDGET), anyString(), anyString());
    }

    @Test
    void askingForTheExpenseTrackerAgainNeverMakesASecondOne() {
        add("2026-12", 1, 2, "Rent", "8000");

        service.createExpense(BUDGET, "2026-12", 1, ROD);
        PeriodResponse again = service.createExpense(BUDGET, "2026-12", 1, ROD);

        assertThat(again.expenseTrackerId()).isEqualTo(77L);
        verify(trackers, times(1)).createLinkedExpense(eq(BUDGET), anyString(), anyString());
    }

    @Test
    void savingTheBudgetCreatesExactlyOneLinkedExpenseTracker() {
        add("2026-12", 1, 2, "Rent", "8000");

        PeriodResponse first = service.createExpense(BUDGET, "2026-12", 1, ROD);
        PeriodResponse second = service.createExpense(BUDGET, "2026-12", 1, ROD);

        assertThat(first.expenseTrackerId()).isEqualTo(77L);
        assertThat(second.expenseTrackerId()).isEqualTo(77L);
        assertThat(first.status()).isEqualTo(BudgetStatus.SAVED);
        verify(trackers, times(1)).createLinkedExpense(eq(BUDGET), eq("Monthly Budget Expenses"), anyString());
        verify(categories, times(3)).syncLinked(eq(77L), org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyCollection());
    }

    @Test
    void anotherCutoffOfTheSameBudgetUpdatesTheSameExpenseTracker() {
        add("2026-12", 1, 2, "Rent", "8000");
        service.createExpense(BUDGET, "2026-12", 1, ROD);

        PeriodResponse jan = add("2027-01", 1, 2, "Rent", "8500");

        verify(trackers, times(1)).createLinkedExpense(eq(BUDGET), anyString(), anyString());
        assertThat(jan.expenseTrackerId()).isEqualTo(77L);
        assertThat(service.period(BUDGET, "2026-12", 1, ROD).expenseTrackerId()).isEqualTo(77L);
    }

    @Test
    void applyingCopiesToTheChosenMonthsOnlyAndGivesEachCopyItsOwnItems() {
        add("2026-12", 1, 2, "Salary", "30000");
        service.createExpense(BUDGET, "2026-12", 1, ROD);

        ApplyResponse result = service.apply(BUDGET, "2026-12", 1, new ApplyRequest(List.of("2027-01", "2027-03"), null, false, false, false, false), ROD);

        assertThat(result.applied()).containsExactly("2027-01/1", "2027-03/1");
        assertThat(service.period(BUDGET, "2027-01", 1, ROD).totals().expenses()).isEqualByComparingTo("30000");
        assertThat(service.period(BUDGET, "2027-02", 1, ROD).totals().expenses()).isEqualByComparingTo("0");
        assertThat(service.period(BUDGET, "2027-01", 2, ROD).totals().expenses()).isEqualByComparingTo("0");
        long sourceItem = service.period(BUDGET, "2026-12", 1, ROD).sections().get(1).lines().get(0).itemId();
        long copyItem = service.period(BUDGET, "2027-01", 1, ROD).sections().get(1).lines().get(0).itemId();
        assertThat(copyItem).isNotEqualTo(sourceItem);
        // a budget has one expense tracker, however many cutoffs it has
        verify(trackers, times(1)).createLinkedExpense(anyLong(), anyString(), anyString());
    }

    @Test
    void aMonthThatAlreadyHasABudgetIsSkippedUnlessOverwriteIsOn() {
        add("2026-12", 1, 2, "Salary", "30000");
        service.createExpense(BUDGET, "2026-12", 1, ROD);
        add("2027-01", 1, 2, "Salary", "25000");

        ApplyResponse kept = service.apply(BUDGET, "2026-12", 1, new ApplyRequest(List.of("2027-01"), null, false, false, false, false), ROD);
        assertThat(kept.skipped()).containsExactly("2027-01/1");
        assertThat(service.period(BUDGET, "2027-01", 1, ROD).totals().expenses()).isEqualByComparingTo("25000");

        ApplyResponse replaced = service.apply(BUDGET, "2026-12", 1, new ApplyRequest(List.of("2027-01"), null, false, true, false, false), ROD);
        assertThat(replaced.applied()).containsExactly("2027-01/1");
        assertThat(service.period(BUDGET, "2027-01", 1, ROD).totals().expenses()).isEqualByComparingTo("30000");
    }

    @Test
    void applyingAndSavingTheCopiesNeverMakesASecondExpenseTracker() {
        add("2026-12", 1, 2, "Rent", "8000");
        service.createExpense(BUDGET, "2026-12", 1, ROD);

        service.apply(BUDGET, "2026-12", 1, new ApplyRequest(List.of("2027-01", "2027-02"), null, false, false, true, false), ROD);

        verify(trackers, times(1)).createLinkedExpense(eq(BUDGET), anyString(), anyString());
        verify(categories, times(4)).syncLinked(eq(77L), org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyCollection());
    }

    @Test
    void applyingCanTargetBothCutoffsOrJustOne() {
        add("2026-12", 1, 2, "Salary", "30000");
        service.createExpense(BUDGET, "2026-12", 1, ROD);

        ApplyResponse both = service.apply(BUDGET, "2026-12", 1, new ApplyRequest(List.of("2026-12", "2027-01"), List.of(1, 2), false, false, false, false), ROD);

        // the source itself (2026-12/1) is never a target
        assertThat(both.applied()).containsExactly("2026-12/2", "2027-01/1", "2027-01/2");
        assertThat(service.period(BUDGET, "2027-01", 2, ROD).totals().expenses()).isEqualByComparingTo("30000");

        ApplyResponse second = service.apply(BUDGET, "2026-12", 1, new ApplyRequest(List.of("2027-02"), List.of(2), false, false, false, false), ROD);
        assertThat(second.applied()).containsExactly("2027-02/2");
        assertThat(service.period(BUDGET, "2027-02", 1, ROD).totals().expenses()).isEqualByComparingTo("0");
    }

    private void savedSalary(String month) {
        add(month, 1, 2, "Salary", "30000");
        service.createExpense(BUDGET, month, 1, ROD);
    }

    private ApplyResponse repeat(String month, List<Integer> slots, boolean overwrite, boolean publish) {
        return service.apply(BUDGET, month, 1, new ApplyRequest(List.of(), slots, true, overwrite, publish, false), ROD);
    }

    @Test
    void aBudgetThatRepeatsHasNoEndDate() {
        savedSalary("2026-12");

        ApplyResponse result = repeat("2026-12", List.of(1, 2), false, false);

        assertThat(result.repeating()).isTrue();
        // nothing is stored per future month, yet every one of them has the budget when it is looked at
        assertThat(service.period(BUDGET, "2027-05", 1, ROD).totals().expenses()).isEqualByComparingTo("30000");
        assertThat(service.period(BUDGET, "2027-05", 2, ROD).totals().expenses()).isEqualByComparingTo("30000");
        assertThat(service.period(BUDGET, "2040-01", 1, ROD).totals().expenses()).isEqualByComparingTo("30000");
        // including the other cutoff of the month it started in
        assertThat(service.period(BUDGET, "2026-12", 2, ROD).totals().expenses()).isEqualByComparingTo("30000");
    }

    @Test
    void aRepeatDoesNotReachBackBeforeItsStartMonth() {
        savedSalary("2026-12");
        repeat("2026-12", List.of(1, 2), false, false);

        assertThat(service.period(BUDGET, "2026-11", 1, ROD).totals().expenses()).isEqualByComparingTo("0");
    }

    @Test
    void aRepeatOfTheFirstCutoffLeavesTheSecondAlone() {
        savedSalary("2026-12");
        repeat("2026-12", List.of(1), false, false);

        assertThat(service.period(BUDGET, "2027-05", 1, ROD).totals().expenses()).isEqualByComparingTo("30000");
        assertThat(service.period(BUDGET, "2027-05", 2, ROD).totals().expenses()).isEqualByComparingTo("0");
    }

    @Test
    void eachCutoffMadeFromARepeatHasItsOwnItems() {
        savedSalary("2026-12");
        repeat("2026-12", List.of(1, 2), false, false);

        long may = service.period(BUDGET, "2027-05", 1, ROD).sections().get(1).lines().get(0).itemId();
        long june = service.period(BUDGET, "2027-06", 1, ROD).sections().get(1).lines().get(0).itemId();
        setAmount("2027-05", 1, may, "35000");

        assertThat(may).isNotEqualTo(june);
        assertThat(service.period(BUDGET, "2027-05", 1, ROD).totals().expenses()).isEqualByComparingTo("35000");
        assertThat(service.period(BUDGET, "2027-06", 1, ROD).totals().expenses()).isEqualByComparingTo("30000");
    }

    @Test
    void stoppingARepeatKeepsWhatItMadeAndMakesNoMore() {
        savedSalary("2026-12");
        repeat("2026-12", List.of(1, 2), false, false);
        PeriodResponse jan = service.period(BUDGET, "2027-01", 1, ROD);
        assertThat(jan.repeats()).isNotNull();

        service.stopSeries(BUDGET, jan.repeats().seriesId(), ROD);

        assertThat(service.period(BUDGET, "2027-01", 1, ROD).totals().expenses()).isEqualByComparingTo("30000");
        assertThat(service.period(BUDGET, "2027-09", 1, ROD).totals().expenses()).isEqualByComparingTo("0");
        assertThat(service.period(BUDGET, "2027-01", 1, ROD).repeats()).isNull();
    }

    @Test
    void aRepeatLeavesCutoffsThatAlreadyHaveABudgetUnlessAskedToReplaceThem() {
        savedSalary("2026-12");
        add("2027-02", 1, 2, "Salary", "25000");

        ApplyResponse kept = repeat("2026-12", List.of(1), false, false);
        assertThat(kept.skipped()).containsExactly("2027-02/1");
        assertThat(service.period(BUDGET, "2027-02", 1, ROD).totals().expenses()).isEqualByComparingTo("25000");

        ApplyResponse replaced = repeat("2026-12", List.of(1), true, false);
        assertThat(replaced.applied()).containsExactly("2027-02/1");
        assertThat(service.period(BUDGET, "2027-02", 1, ROD).totals().expenses()).isEqualByComparingTo("30000");
    }

    @Test
    void theCurrentCutoffOfARepeatIsMadeAndSavedByTheDailyJobButFutureOnesAreNot() {
        savedSalary("2026-11");
        repeat("2026-11", List.of(1), false, true);

        int made = service.settleToday();

        // today is 2026-12-08, inside Dec 1 to Dec 15
        assertThat(made).isEqualTo(1);
        verify(trackers, times(1)).createLinkedExpense(eq(BUDGET), anyString(), anyString());
        // a month that has not started is made when looked at, but is not saved yet
        service.period(BUDGET, "2027-03", 1, ROD);
        verify(trackers, times(1)).createLinkedExpense(eq(BUDGET), anyString(), anyString());
        assertThat(service.period(BUDGET, "2027-03", 1, ROD).status()).isEqualTo(BudgetStatus.DRAFT);
    }

    @Test
    void aPreviewShowsWhichCutoffsAlreadyHaveABudgetAndChangesNothing() {
        savedSalary("2026-12");
        add("2027-02", 1, 2, "Salary", "25000");
        add("2027-04", 1, 2, "Salary", "25000");

        ApplyResponse repeatPreview = service.apply(BUDGET, "2026-12", 1, new ApplyRequest(List.of(), List.of(1), true, false, false, true), ROD);
        ApplyResponse monthsPreview = service.apply(BUDGET, "2026-12", 1,
                new ApplyRequest(List.of("2027-02", "2027-03"), null, false, false, false, true), ROD);

        assertThat(repeatPreview.skipped()).containsExactlyInAnyOrder("2027-02/1", "2027-04/1");
        assertThat(monthsPreview.skipped()).containsExactly("2027-02/1");
        assertThat(monthsPreview.applied()).containsExactly("2027-03/1");
        // nothing was written: no repeat exists and March is still empty
        assertThat(service.period(BUDGET, "2030-01", 1, ROD).totals().expenses()).isEqualByComparingTo("0");
        assertThat(service.period(BUDGET, "2027-03", 1, ROD).totals().expenses()).isEqualByComparingTo("0");
        assertThat(service.period(BUDGET, "2027-02", 1, ROD).totals().expenses()).isEqualByComparingTo("25000");
    }

    @Test
    void aRepeatNeedsASavedBudgetWithItems() {
        assertThatThrownBy(() -> repeat("2026-12", List.of(1), false, false))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("NOT_SAVED");
    }

    @Test
    void aBudgetThatWasNeverSavedCannotBeApplied() {
        assertThatThrownBy(() -> service.apply(BUDGET, "2026-12", 1, new ApplyRequest(List.of("2027-01"), null, false, false, false, false), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("NOT_SAVED");
    }

    @Test
    void aViewerCannotSaveABudget() {
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "READ_ONLY", "x")).when(members).requireWrite(BUDGET, ROD);

        assertThatThrownBy(() -> service.createExpense(BUDGET, "2026-12", 1, ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("READ_ONLY");
        verify(trackers, never()).createLinkedExpense(anyLong(), anyString(), anyString());
    }

    @Test
    void onlyABudgetTrackerHasABudget() {
        when(trackers.typeOf(6L)).thenReturn(TrackerType.SUBSCRIPTION);

        assertThatThrownBy(() -> service.setup(6L, ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("NOT_A_BUDGET");
    }

    @Test
    void badMonthOrCutoffIsRejected() {
        assertThatThrownBy(() -> service.period(BUDGET, "December", 1, ROD)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.period(BUDGET, "2026-12", 3, ROD)).isInstanceOf(ApiException.class);
    }
}
