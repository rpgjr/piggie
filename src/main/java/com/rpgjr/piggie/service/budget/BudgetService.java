package com.rpgjr.piggie.service.budget;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.BudgetStatus;
import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.enums.SeriesSlots;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.budget.ApplyRequest;
import com.rpgjr.piggie.model.dto.budget.ApplyResponse;
import com.rpgjr.piggie.model.dto.budget.PeriodRequest;
import com.rpgjr.piggie.model.dto.budget.PeriodResponse;
import com.rpgjr.piggie.model.dto.budget.PeriodResponse.Line;
import com.rpgjr.piggie.model.dto.budget.PeriodResponse.Section;
import com.rpgjr.piggie.model.dto.budget.PeriodResponse.Totals;
import com.rpgjr.piggie.model.dto.budget.SectionRequest;
import com.rpgjr.piggie.model.dto.budget.SectionUpdateRequest;
import com.rpgjr.piggie.model.dto.budget.SetupSection;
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
import com.rpgjr.piggie.service.category.CategoryService.ItemSpec;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;

import lombok.RequiredArgsConstructor;

/**
 * Budget trackers. A budget is set up once as sections of items. Each cutoff gets its own amounts. Saving a cutoff
 * creates its Expense tracker: the only way an Expense tracker exists.
 */
@Service
@RequiredArgsConstructor
public class BudgetService {

    private static final List<SectionRequest> DEFAULT_SECTIONS = List.of(
            new SectionRequest("Income", CategoryGroup.INCOME),
            new SectionRequest("Savings", CategoryGroup.SAVINGS),
            new SectionRequest("Expenses", CategoryGroup.EXPENSE),
            new SectionRequest("Allowance", CategoryGroup.ALLOWANCE));

    private final BudgetSectionRepository sectionRepository;
    private final BudgetPeriodRepository periodRepository;
    private final BudgetLineRepository lineRepository;
    private final BudgetSeriesRepository seriesRepository;
    private final BudgetSeriesItemRepository seriesItemRepository;
    private final CategoryService categoryService;
    private final TrackerService trackerService;
    private final TrackerMemberService memberService;
    private final Clock clock;

    // ---- set up: sections and items ----

    @Transactional(readOnly = true)
    public List<SetupSection> setup(Long trackerId, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        requireBudget(trackerId);
        return sections(trackerId).stream().map(x -> new SetupSection(x.getId(), x.getName(), x.getKind())).toList();
    }

    /** Income, Savings, Expenses and Allowance, for a budget that has no sections yet. */
    @Transactional
    public List<SetupSection> addDefaultSections(Long trackerId, AuthUser caller) {
        requireWritableBudget(trackerId, caller);
        if (!sections(trackerId).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_SET_UP", "This budget already has sections.");
        }
        DEFAULT_SECTIONS.forEach(s -> saveSection(trackerId, s));
        return setup(trackerId, caller);
    }

    @Transactional
    public List<SetupSection> addSection(Long trackerId, SectionRequest request, AuthUser caller) {
        requireWritableBudget(trackerId, caller);
        saveSection(trackerId, request);
        return setup(trackerId, caller);
    }

    @Transactional
    public List<SetupSection> renameSection(Long trackerId, Long sectionId, SectionUpdateRequest request, AuthUser caller) {
        requireWritableBudget(trackerId, caller);
        BudgetSection section = loadSection(trackerId, sectionId);
        section.setName(request.name().trim());
        sectionRepository.save(section);
        return setup(trackerId, caller);
    }

    @Transactional
    public List<SetupSection> removeSection(Long trackerId, Long sectionId, AuthUser caller) {
        requireWritableBudget(trackerId, caller);
        BudgetSection section = loadSection(trackerId, sectionId);
        section.setArchivedAt(LocalDateTime.now(clock));
        sectionRepository.save(section);
        categoryService.archiveSection(sectionId);
        return setup(trackerId, caller);
    }

    // ---- one budget: a month and a cutoff ----

    /**
     * One cutoff's budget. A cutoff that belongs to a repeating budget is created from it the first time it is looked at,
     * so this writes, even though it reads.
     */
    @Transactional
    public PeriodResponse period(Long trackerId, String month, int slot, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        TrackerResponse tracker = requireBudget(trackerId);
        YearMonth ym = parseMonth(month);
        requireSlot(slot);
        BudgetPeriod stored = settle(tracker, month, slot);
        LocalDate[] range = rangeFor(tracker, ym, slot);
        return build(trackerId, month, slot, range[0], range[1], stored);
    }

    /**
     * Saves this cutoff's budget: exactly the items and amounts sent. New items are created, missing ones are removed,
     * the rest are updated, and the budget is marked saved. If the cutoff already has its expense tracker, that is brought
     * up to date in the same step. Other cutoffs are never touched.
     */
    @Transactional
    public PeriodResponse saveBudget(Long trackerId, String month, int slot, PeriodRequest request, AuthUser caller) {
        TrackerResponse tracker = requireWritableBudget(trackerId, caller);
        BudgetPeriod period = ensurePeriod(tracker, month, slot);
        Map<Long, BudgetLine> existing = lineRepository.findAllByPeriodId(period.getId()).stream()
                .collect(Collectors.toMap(BudgetLine::getCategoryId, Function.identity()));
        java.util.Set<Long> kept = new java.util.HashSet<>();
        for (PeriodRequest.ItemInput in : request.items()) {
            BudgetSection section = loadSection(trackerId, in.sectionId());
            if (in.id() == null) {
                Category made = categoryService.createItem(trackerId, section.getId(), in.name(), section.getKind(), null);
                saveLine(period.getId(), made.getId(), in.planned());
                continue;
            }
            BudgetLine line = existing.get(in.id());
            if (line == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ITEM_NOT_FOUND", "One of the items is not in this budget.");
            }
            categoryService.rename(trackerId, in.id(), in.name());
            line.setPlannedAmount(in.planned());
            lineRepository.save(line);
            kept.add(in.id());
        }
        List<Long> removed = new ArrayList<>();
        for (BudgetLine line : existing.values()) {
            if (!kept.contains(line.getCategoryId())) {
                lineRepository.delete(line);
                categoryService.archive(trackerId, line.getCategoryId());
                removed.add(line.getCategoryId());
            }
        }
        period.setStatus(BudgetStatus.SAVED);
        period.setSavedAt(LocalDateTime.now(clock));
        period.setSavedBy(caller.id());
        periodRepository.save(period);
        syncExpense(tracker, period, removed);
        return period(trackerId, month, slot, caller);
    }

    /**
     * Creates the budget's Expense tracker. A budget has exactly one, for all its cutoffs, so asking again changes nothing
     * except bringing it up to date. Once it exists, every change to any cutoff of the budget updates it by itself.
     */
    @Transactional
    public PeriodResponse createExpense(Long trackerId, String month, int slot, AuthUser caller) {
        TrackerResponse tracker = requireWritableBudget(trackerId, caller);
        BudgetPeriod period = ensurePeriod(tracker, month, slot);
        if (lineRepository.findAllByPeriodId(period.getId()).isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_BUDGET", "Add items to this budget before creating its expense tracker.");
        }
        publishPeriod(tracker, period, caller.id());
        return period(trackerId, month, slot, caller);
    }

    /** Creates the budget's Expense tracker if there is none, brings it up to date, and marks the cutoff saved. */
    private void publishPeriod(TrackerResponse tracker, BudgetPeriod period, Long actorId) {
        if (trackerService.expenseIdOf(tracker.id()).isEmpty()) {
            trackerService.createLinkedExpense(tracker.id(), expenseName(tracker.name()), "Spending log for " + tracker.name() + ".");
            // The new tracker needs the items of every cutoff the budget already has, not only this one.
            for (BudgetPeriod other : periodRepository.findAllByTrackerId(tracker.id())) {
                syncExpense(tracker, other, List.of());
            }
        }
        syncExpense(tracker, period, List.of());
        period.setStatus(BudgetStatus.SAVED);
        period.setSavedAt(LocalDateTime.now(clock));
        period.setSavedBy(actorId);
        periodRepository.save(period);
    }

    /** If the budget already has its Expense tracker, make its items and limits for this cutoff match the budget. */
    private void syncExpense(TrackerResponse tracker, BudgetPeriod period, List<Long> removed) {
        Long expenseId = trackerService.expenseIdOf(tracker.id()).orElse(null);
        if (expenseId == null) {
            return;
        }
        List<BudgetLine> lines = lineRepository.findAllByPeriodId(period.getId());
        Map<Long, Category> items = categoryService.byIds(lines.stream().map(BudgetLine::getCategoryId).toList()).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
        List<ItemSpec> specs = new ArrayList<>();
        for (BudgetLine line : lines) {
            Category item = items.get(line.getCategoryId());
            if (item != null) {
                specs.add(new ItemSpec(item.getId(), item.getName(), item.getGroupType(), line.getPlannedAmount()));
            }
        }
        categoryService.syncLinked(expenseId, specs, removed);
    }

    /**
     * Copies this cutoff's saved budget to other cutoffs. Nothing is copied unless the caller asks for it.
     * <p>
     * With a list of months, the copies are made now, in the chosen cutoffs. With repeat, a standing rule is stored
     * instead: every cutoff of the chosen kind from this month on, with no end, is made from this budget when its month
     * comes up, until the repeat is stopped. Each copy is separate, so editing one never changes another.
     */
    @Transactional
    public ApplyResponse apply(Long trackerId, String month, int slot, ApplyRequest request, AuthUser caller) {
        TrackerResponse tracker = requireWritableBudget(trackerId, caller);
        parseMonth(month);
        requireSlot(slot);
        BudgetPeriod source = periodRepository.findByTrackerIdAndBudgetMonthAndCutoffSlot(trackerId, month, slot)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "NOT_SAVED", "Save this budget before using it for other months."));
        List<BudgetLine> sourceLines = lineRepository.findAllByPeriodId(source.getId());
        Map<Long, Category> sourceItems = categoryService.byIds(sourceLines.stream().map(BudgetLine::getCategoryId).toList()).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
        if (sourceItems.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_BUDGET", "This budget has no items to copy.");
        }
        List<Integer> slots = request.slots() == null || request.slots().isEmpty() ? List.of(slot) : request.slots().stream().distinct().toList();
        slots.forEach(BudgetService::requireSlot);
        List<String> applied = new ArrayList<>();
        List<String> skipped = new ArrayList<>();

        if (request.repeat()) {
            if (request.preview()) {
                return new ApplyResponse(List.of(), existingFrom(trackerId, source, month, slots), true);
            }
            SeriesSlots mode = slots.size() == 2 ? SeriesSlots.BOTH : slots.get(0) == 1 ? SeriesSlots.FIRST : SeriesSlots.SECOND;
            BudgetSeries series = saveSeries(trackerId, mode, month, request.publish(), caller.id(), sourceLines, sourceItems);
            if (mode.covers(slot)) {
                source.setSeriesId(series.getId());
                periodRepository.save(source);
            }
            // Cutoffs that already exist are left alone, or replaced when asked. The ones that do not exist yet are made later.
            for (BudgetPeriod existing : periodRepository.findAllByTrackerId(trackerId)) {
                boolean isSource = existing.getId().equals(source.getId());
                if (isSource || existing.getBudgetMonth().compareTo(month) < 0 || !mode.covers(existing.getCutoffSlot())) {
                    continue;
                }
                String key = existing.getBudgetMonth() + "/" + existing.getCutoffSlot();
                boolean hasItems = !lineRepository.findAllByPeriodId(existing.getId()).isEmpty();
                if (hasItems && !request.overwrite()) {
                    skipped.add(key);
                    continue;
                }
                copyInto(tracker, existing, sourceLines, sourceItems, request.publish(), caller.id());
                existing.setSeriesId(series.getId());
                periodRepository.save(existing);
                applied.add(key);
            }
            return new ApplyResponse(applied, skipped, true);
        }

        if (request.months() == null || request.months().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_MONTHS", "Choose at least one month.");
        }
        for (String target : request.months().stream().distinct().toList()) {
            parseMonth(target);
            for (int targetSlot : slots) {
                if (target.equals(month) && targetSlot == slot) {
                    continue;
                }
                String key = target + "/" + targetSlot;
                BudgetPeriod existing = periodRepository.findByTrackerIdAndBudgetMonthAndCutoffSlot(trackerId, target, targetSlot).orElse(null);
                boolean hasItems = existing != null && !lineRepository.findAllByPeriodId(existing.getId()).isEmpty();
                if (request.preview()) {
                    (hasItems ? skipped : applied).add(key);
                    continue;
                }
                if (hasItems && !request.overwrite()) {
                    skipped.add(key);
                    continue;
                }
                copyInto(tracker, ensurePeriod(tracker, target, targetSlot), sourceLines, sourceItems, request.publish(), caller.id());
                applied.add(key);
            }
        }
        return new ApplyResponse(applied, skipped, false);
    }

    /** The cutoffs from the start month on, in the given slots, that already have items. */
    private List<String> existingFrom(Long trackerId, BudgetPeriod source, String month, List<Integer> slots) {
        List<String> keys = new ArrayList<>();
        for (BudgetPeriod p : periodRepository.findAllByTrackerId(trackerId)) {
            if (!p.getId().equals(source.getId()) && p.getBudgetMonth().compareTo(month) >= 0 && slots.contains(p.getCutoffSlot())
                    && !lineRepository.findAllByPeriodId(p.getId()).isEmpty()) {
                keys.add(p.getBudgetMonth() + "/" + p.getCutoffSlot());
            }
        }
        return keys;
    }

    /** Stops a repeating budget. Cutoffs it already made stay; later ones are no longer made from it. */
    @Transactional
    public void stopSeries(Long trackerId, Long seriesId, AuthUser caller) {
        requireWritableBudget(trackerId, caller);
        BudgetSeries series = seriesRepository.findById(seriesId).filter(x -> x.getTrackerId().equals(trackerId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "That repeating budget does not exist."));
        series.setStoppedAt(LocalDateTime.now(clock));
        seriesRepository.save(series);
    }

    /**
     * Makes sure the cutoff that includes today exists for every repeating budget, and has its expense tracker. Run daily,
     * so a cutoff is ready on its first day even if nobody has opened the app.
     */
    @Transactional
    public int settleToday() {
        LocalDate today = LocalDate.now(clock);
        int made = 0;
        for (Long trackerId : seriesRepository.findAllByStoppedAtIsNull().stream().map(BudgetSeries::getTrackerId).distinct().toList()) {
            TrackerResponse tracker = trackerService.byId(trackerId);
            if (tracker.archived()) {
                continue;
            }
            YearMonth ym = YearMonth.from(today);
            int slot = today.isAfter(rangeFor(tracker, ym, 1)[1]) ? 2 : 1;
            boolean existed = periodRepository.findByTrackerIdAndBudgetMonthAndCutoffSlot(trackerId, ym.toString(), slot).isPresent();
            if (settle(tracker, ym.toString(), slot) != null && !existed) {
                made++;
            }
        }
        return made;
    }

    /** The saved budget whose cutoff includes the given day, if there is one. */
    @Transactional(readOnly = true)
    public Optional<PeriodResponse> currentFor(Long trackerId, LocalDate day, AuthUser caller) {
        TrackerResponse tracker = requireBudget(trackerId);
        YearMonth ym = YearMonth.from(day);
        int slot = day.isAfter(rangeFor(tracker, ym, 1)[1]) ? 2 : 1;
        PeriodResponse p = period(trackerId, ym.toString(), slot, caller);
        return p.stored() && p.expenseTrackerId() != null ? Optional.of(p) : Optional.empty();
    }

    /** The budget an Expense tracker belongs to. */
    private Long budgetOf(Long expenseTrackerId) {
        Long budgetId = trackerService.byId(expenseTrackerId).parentTrackerId();
        if (budgetId == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_LINKED", "This tracker has no budget.");
        }
        return budgetId;
    }

    /** The saved budget whose cutoff includes this day. A cutoff of a repeating budget is made when it is first needed. */
    private BudgetPeriod savedPeriodFor(Long expenseTrackerId, LocalDate date) {
        TrackerResponse budget = trackerService.byId(budgetOf(expenseTrackerId));
        YearMonth ym = YearMonth.from(date);
        int slot = date.isAfter(rangeFor(budget, ym, 1)[1]) ? 2 : 1;
        BudgetPeriod p = settle(budget, ym.toString(), slot);
        if (p == null || p.getStatus() != BudgetStatus.SAVED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_BUDGET_FOR_DATE",
                    "There is no saved budget for " + label(ym.toString(), slot) + ". Save that cutoff's budget first.");
        }
        return p;
    }

    /** An entry has to fall in a cutoff that has a saved budget. */
    @Transactional
    public void requireDateInBudget(Long expenseTrackerId, LocalDate date) {
        savedPeriodFor(expenseTrackerId, date);
    }

    /** An entry has to use an item of the budget for the cutoff its date falls in. */
    @Transactional
    public void requireItemInCutoff(Long expenseTrackerId, LocalDate date, Long sourceItemId) {
        BudgetPeriod p = savedPeriodFor(expenseTrackerId, date);
        if (sourceItemId == null || lineRepository.findByPeriodIdAndCategoryId(p.getId(), sourceItemId).isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ITEM_NOT_IN_CUTOFF",
                    "That budget item is not in the budget for " + label(p.getBudgetMonth(), p.getCutoffSlot()) + ".");
        }
    }

    /** What the saved cutoffs of a budget set aside for savings, added up by month (2026-12), oldest month first. */
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> savingsByMonth(Long budgetId, AuthUser caller) {
        memberService.requireMember(budgetId, caller);
        Map<String, BigDecimal> out = new java.util.TreeMap<>();
        for (BudgetPeriod p : periodRepository.findAllByTrackerId(budgetId)) {
            if (p.getStatus() != BudgetStatus.SAVED) {
                continue;
            }
            Map<Long, BigDecimal> planned = lineRepository.findAllByPeriodId(p.getId()).stream()
                    .collect(Collectors.toMap(BudgetLine::getCategoryId, BudgetLine::getPlannedAmount));
            BigDecimal saved = categoryService.byIds(planned.keySet()).stream().filter(c -> c.getGroupType() == CategoryGroup.SAVINGS)
                    .map(c -> planned.get(c.getId())).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.merge(p.getBudgetMonth(), saved, BigDecimal::add);
        }
        return out;
    }

    /** What one saved cutoff planned to receive, with its days. */
    public record PlannedIncome(LocalDate startsOn, LocalDate endsOn, BigDecimal planned) {
    }

    /** The saved cutoffs of the budget that ended before this day, with the income each planned. */
    @Transactional(readOnly = true)
    public List<PlannedIncome> savedCutoffsBefore(Long expenseTrackerId, LocalDate day) {
        List<PlannedIncome> out = new ArrayList<>();
        for (BudgetPeriod p : periodRepository.findAllByTrackerId(budgetOf(expenseTrackerId))) {
            if (p.getStatus() != BudgetStatus.SAVED || !p.getEndsOn().isBefore(day)) {
                continue;
            }
            List<BudgetLine> lines = lineRepository.findAllByPeriodId(p.getId());
            Map<Long, BigDecimal> planned = lines.stream().collect(Collectors.toMap(BudgetLine::getCategoryId, BudgetLine::getPlannedAmount));
            BigDecimal income = categoryService.byIds(planned.keySet()).stream().filter(c -> c.getGroupType() == CategoryGroup.INCOME)
                    .map(c -> planned.get(c.getId())).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.add(new PlannedIncome(p.getStartsOn(), p.getEndsOn(), income));
        }
        return out;
    }

    /** The Expense tracker's categories that belong to the budget of the cutoff this day falls in. */
    @Transactional(readOnly = true)
    public java.util.Set<Long> categoryIdsAt(Long expenseTrackerId, LocalDate day) {
        BudgetPeriod p = periodRepository.findByTrackerIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(budgetOf(expenseTrackerId), day, day)
                .orElse(null);
        if (p == null) {
            return java.util.Set.of();
        }
        java.util.Set<Long> sources = lineRepository.findAllByPeriodId(p.getId()).stream().map(BudgetLine::getCategoryId)
                .collect(Collectors.toSet());
        return categoryService.activeOf(expenseTrackerId).stream().filter(c -> sources.contains(c.getSourceCategoryId()))
                .map(Category::getId).collect(Collectors.toSet());
    }

    /**
     * Money in that matches no income item adds one to the budget of the cutoff its date falls in, planned at the amount
     * received, and brings the Expense tracker up to date. Returns the Expense tracker's category for it. The caller has
     * already checked that the person may write to the Expense tracker, which has the same members as the budget.
     */
    @Transactional
    public Long addIncomeItem(Long expenseTrackerId, LocalDate date, String name, BigDecimal amount) {
        BudgetPeriod period = savedPeriodFor(expenseTrackerId, date);
        Long budgetId = period.getTrackerId();
        BudgetSection section = sections(budgetId).stream().filter(s -> s.getKind() == CategoryGroup.INCOME).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "NO_INCOME_SECTION",
                        "The budget has no Income section. Add one to the budget first."));
        Category made = categoryService.createItem(budgetId, section.getId(), name, CategoryGroup.INCOME, null);
        BudgetLine line = saveLine(period.getId(), made.getId(), amount);
        line.setAutoAdded(true);
        lineRepository.save(line);
        syncExpense(trackerService.byId(budgetId), period, List.of());
        return categoryService.linkedIdOf(expenseTrackerId, made.getId());
    }

    /**
     * Called after an entry leaves an income item (it was deleted or moved). An item that was added by logging money in
     * goes away with its last entry. One that was planned in the budget stays.
     */
    @Transactional
    public void releaseIncomeItem(Long expenseTrackerId, Long expenseCategoryId) {
        Category copy = categoryService.activeOf(expenseTrackerId).stream().filter(c -> c.getId().equals(expenseCategoryId)).findFirst().orElse(null);
        if (copy == null || copy.getGroupType() != CategoryGroup.INCOME || copy.getSourceCategoryId() == null) {
            return;
        }
        BudgetLine line = lineRepository.findByCategoryId(copy.getSourceCategoryId()).orElse(null);
        if (line == null || !line.isAutoAdded() || categoryService.entryCount(copy.getId()) > 0) {
            return;
        }
        lineRepository.delete(line);
        categoryService.archive(budgetOf(expenseTrackerId), copy.getSourceCategoryId());
        categoryService.archive(expenseTrackerId, copy.getId());
    }

    // ---- repeating budgets ----

    /** The newest active repeat that covers this cutoff, or null. */
    private BudgetSeries seriesFor(Long trackerId, String month, int slot) {
        return seriesRepository.findAllByTrackerIdAndStoppedAtIsNullOrderByIdDesc(trackerId).stream()
                .filter(x -> x.getSlotMode().covers(slot) && x.getStartMonth().compareTo(month) <= 0).findFirst().orElse(null);
    }

    /**
     * The stored cutoff, after bringing it up to date with its repeating budget: a missing cutoff is made from the repeat,
     * and a made-but-unsaved one is saved (creating its expense tracker) once its first day has come.
     */
    private BudgetPeriod settle(TrackerResponse tracker, String month, int slot) {
        BudgetPeriod stored = periodRepository.findByTrackerIdAndBudgetMonthAndCutoffSlot(tracker.id(), month, slot).orElse(null);
        LocalDate today = LocalDate.now(clock);
        if (stored == null) {
            BudgetSeries series = seriesFor(tracker.id(), month, slot);
            if (series == null) {
                return null;
            }
            BudgetPeriod made = ensurePeriod(tracker, month, slot);
            made.setSeriesId(series.getId());
            periodRepository.save(made);
            for (BudgetSeriesItem item : seriesItemRepository.findAllBySeriesIdOrderByIdAsc(series.getId())) {
                sectionRepository.findByIdAndTrackerIdAndArchivedAtIsNull(item.getSectionId(), tracker.id()).ifPresent(section -> {
                    Category copy = categoryService.createItem(tracker.id(), section.getId(), item.getName(), section.getKind(), null);
                    saveLine(made.getId(), copy.getId(), item.getPlannedAmount());
                });
            }
            if (series.isPublish() && !made.getStartsOn().isAfter(today)) {
                publishPeriod(tracker, made, series.getCreatedBy());
            }
            return made;
        }
        if (stored.getStatus() == BudgetStatus.DRAFT && stored.getSeriesId() != null && !stored.getStartsOn().isAfter(today)) {
            BudgetPeriod draft = stored;
            seriesRepository.findById(draft.getSeriesId()).filter(x -> x.getStoppedAt() == null && x.isPublish())
                    .ifPresent(series -> publishPeriod(tracker, draft, series.getCreatedBy()));
        }
        return stored;
    }

    private BudgetSeries saveSeries(Long trackerId, SeriesSlots mode, String month, boolean publish, Long userId,
            List<BudgetLine> sourceLines, Map<Long, Category> sourceItems) {
        BudgetSeries series = new BudgetSeries();
        series.setTrackerId(trackerId);
        series.setSlotMode(mode);
        series.setStartMonth(month);
        series.setPublish(publish);
        series.setCreatedBy(userId);
        series.setCreatedAt(LocalDateTime.now(clock));
        seriesRepository.save(series);
        for (BudgetLine line : sourceLines) {
            Category item = sourceItems.get(line.getCategoryId());
            if (item != null && item.getSectionId() != null) {
                BudgetSeriesItem copy = new BudgetSeriesItem();
                copy.setSeriesId(series.getId());
                copy.setSectionId(item.getSectionId());
                copy.setName(item.getName());
                copy.setPlannedAmount(line.getPlannedAmount());
                seriesItemRepository.save(copy);
            }
        }
        return series;
    }

    /** Replaces the target's items with copies of the source's, and saves it when asked. */
    private void copyInto(TrackerResponse tracker, BudgetPeriod target, List<BudgetLine> sourceLines, Map<Long, Category> sourceItems,
            boolean publish, Long actorId) {
        List<Long> removed = new ArrayList<>();
        for (BudgetLine old : lineRepository.findAllByPeriodId(target.getId())) {
            lineRepository.delete(old);
            categoryService.archive(tracker.id(), old.getCategoryId());
            removed.add(old.getCategoryId());
        }
        for (BudgetLine line : sourceLines) {
            Category item = sourceItems.get(line.getCategoryId());
            if (item != null) {
                Category made = categoryService.createItem(tracker.id(), item.getSectionId(), item.getName(), item.getGroupType(), null);
                saveLine(target.getId(), made.getId(), line.getPlannedAmount());
            }
        }
        if (publish) {
            publishPeriod(tracker, target, actorId);
        } else {
            syncExpense(tracker, target, removed);
        }
    }

    // ---- helpers ----

    private PeriodResponse build(Long trackerId, String month, int slot, LocalDate from, LocalDate to, BudgetPeriod stored) {
        List<BudgetLine> lines = stored == null ? List.of() : lineRepository.findAllByPeriodId(stored.getId());
        Map<Long, BigDecimal> planned = lines.stream().collect(Collectors.toMap(BudgetLine::getCategoryId, BudgetLine::getPlannedAmount));
        Map<Long, List<Category>> bySection = categoryService.byIds(planned.keySet()).stream()
                .filter(c -> c.getSectionId() != null)
                .sorted(java.util.Comparator.comparingInt(Category::getSortOrder).thenComparing(Category::getId))
                .collect(Collectors.groupingBy(Category::getSectionId));
        List<Section> out = new ArrayList<>();
        Map<CategoryGroup, BigDecimal> byKind = new LinkedHashMap<>();
        for (BudgetSection s : sections(trackerId)) {
            List<Line> rows = bySection.getOrDefault(s.getId(), List.of()).stream()
                    .map(c -> new Line(c.getId(), c.getName(), planned.get(c.getId()))).toList();
            BigDecimal total = rows.stream().map(Line::planned).reduce(BigDecimal.ZERO, BigDecimal::add);
            byKind.merge(s.getKind(), total, BigDecimal::add);
            out.add(new Section(s.getId(), s.getName(), s.getKind(), total, rows));
        }
        PeriodResponse.Repeat repeats = stored == null || stored.getSeriesId() == null ? null
                : seriesRepository.findById(stored.getSeriesId()).filter(x -> x.getStoppedAt() == null)
                        .map(x -> new PeriodResponse.Repeat(x.getId(), x.getStartMonth(), x.getSlotMode())).orElse(null);
        return new PeriodResponse(month, slot, from, to, stored == null ? BudgetStatus.DRAFT : stored.getStatus(),
                stored != null, trackerService.expenseIdOf(trackerId).orElse(null), out, totals(byKind), repeats);
    }

    private BudgetLine saveLine(Long periodId, Long categoryId, BigDecimal planned) {
        BudgetLine line = new BudgetLine();
        line.setPeriodId(periodId);
        line.setCategoryId(categoryId);
        line.setPlannedAmount(planned);
        return lineRepository.save(line);
    }

    /** Pure maths: excess is income minus savings, expenses, allowance and custom sections. */
    static Totals totals(Map<CategoryGroup, BigDecimal> byKind) {
        BigDecimal income = byKind.getOrDefault(CategoryGroup.INCOME, BigDecimal.ZERO);
        BigDecimal savings = byKind.getOrDefault(CategoryGroup.SAVINGS, BigDecimal.ZERO);
        BigDecimal expenses = byKind.getOrDefault(CategoryGroup.EXPENSE, BigDecimal.ZERO);
        BigDecimal allowance = byKind.getOrDefault(CategoryGroup.ALLOWANCE, BigDecimal.ZERO);
        BigDecimal custom = byKind.getOrDefault(CategoryGroup.CUSTOM, BigDecimal.ZERO);
        BigDecimal out = savings.add(expenses).add(allowance).add(custom);
        return new Totals(income, savings, expenses, allowance, custom, income.subtract(out));
    }

    /** The first cutoff runs from the 1st to the first cutoff day. The second runs on to the end of the month. */
    static LocalDate[] rangeFor(TrackerResponse tracker, YearMonth ym, int slot) {
        int cutoff1 = tracker.cutoffDay1() == null ? 15 : tracker.cutoffDay1();
        LocalDate firstEnd = ym.atDay(Math.min(cutoff1, ym.lengthOfMonth()));
        return slot == 1 ? new LocalDate[] { ym.atDay(1), firstEnd } : new LocalDate[] { firstEnd.plusDays(1), ym.atEndOfMonth() };
    }

    private BudgetPeriod ensurePeriod(TrackerResponse tracker, String month, int slot) {
        YearMonth ym = parseMonth(month);
        requireSlot(slot);
        BudgetPeriod period = periodRepository.findByTrackerIdAndBudgetMonthAndCutoffSlot(tracker.id(), month, slot).orElse(null);
        if (period == null) {
            LocalDate[] range = rangeFor(tracker, ym, slot);
            period = new BudgetPeriod();
            period.setTrackerId(tracker.id());
            period.setBudgetMonth(month);
            period.setCutoffSlot(slot);
            period.setStartsOn(range[0]);
            period.setEndsOn(range[1]);
            period.setCreatedAt(LocalDateTime.now(clock));
            period = periodRepository.save(period);
        }
        return period;
    }

    private TrackerResponse requireBudget(Long trackerId) {
        if (trackerService.typeOf(trackerId) != TrackerType.BUDGET) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_A_BUDGET", "This is not a Budget tracker.");
        }
        return trackerService.byId(trackerId);
    }

    private TrackerResponse requireWritableBudget(Long trackerId, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        return requireBudget(trackerId);
    }

    private List<BudgetSection> sections(Long trackerId) {
        return sectionRepository.findAllByTrackerIdAndArchivedAtIsNullOrderBySortOrderAscIdAsc(trackerId);
    }

    private BudgetSection loadSection(Long trackerId, Long sectionId) {
        return sectionRepository.findByIdAndTrackerIdAndArchivedAtIsNull(sectionId, trackerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Section not found."));
    }

    private void saveSection(Long trackerId, SectionRequest request) {
        BudgetSection section = new BudgetSection();
        section.setTrackerId(trackerId);
        section.setName(request.name().trim());
        section.setKind(request.kind());
        section.setSortOrder(sections(trackerId).size());
        sectionRepository.save(section);
    }

    private static YearMonth parseMonth(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MONTH", "Use a month like 2026-12.");
        }
    }

    private static void requireSlot(int slot) {
        if (slot != 1 && slot != 2) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CUTOFF", "The cutoff is 1 or 2.");
        }
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String label(String month, int slot) {
        YearMonth ym = YearMonth.parse(month);
        return ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + ym.getYear()
                + (slot == 1 ? ", 1st cutoff" : ", 2nd cutoff");
    }

    private static String expenseName(String budgetName) {
        String suffix = " Expenses";
        return (budgetName.length() + suffix.length() > 100 ? budgetName.substring(0, 100 - suffix.length()) : budgetName) + suffix;
    }
}
