package com.rpgjr.piggie.controller.budget;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.budget.ApplyRequest;
import com.rpgjr.piggie.model.dto.budget.ApplyResponse;
import com.rpgjr.piggie.model.dto.budget.PeriodRequest;
import com.rpgjr.piggie.model.dto.budget.PeriodResponse;
import com.rpgjr.piggie.model.dto.budget.SectionRequest;
import com.rpgjr.piggie.model.dto.budget.SectionUpdateRequest;
import com.rpgjr.piggie.model.dto.budget.SetupSection;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.budget.BudgetService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** A Budget tracker: its sections and items, and one budget per month and cutoff. Month is 2026-12, cutoff is 1 or 2. */
@RestController
@RequestMapping("/api/trackers/{trackerId}/budget")
@RequiredArgsConstructor
public class BudgetController {

    private final BudgetService budgetService;

    @GetMapping("/setup")
    public List<SetupSection> setup(@PathVariable Long trackerId) {
        return budgetService.setup(trackerId, CurrentUser.get());
    }

    @PostMapping("/setup/defaults")
    @ResponseStatus(HttpStatus.CREATED)
    public List<SetupSection> defaults(@PathVariable Long trackerId) {
        return budgetService.addDefaultSections(trackerId, CurrentUser.get());
    }

    @PostMapping("/sections")
    @ResponseStatus(HttpStatus.CREATED)
    public List<SetupSection> addSection(@PathVariable Long trackerId, @Valid @RequestBody SectionRequest request) {
        return budgetService.addSection(trackerId, request, CurrentUser.get());
    }

    @PatchMapping("/sections/{sectionId}")
    public List<SetupSection> renameSection(@PathVariable Long trackerId, @PathVariable Long sectionId,
            @Valid @RequestBody SectionUpdateRequest request) {
        return budgetService.renameSection(trackerId, sectionId, request, CurrentUser.get());
    }

    @DeleteMapping("/sections/{sectionId}")
    public List<SetupSection> removeSection(@PathVariable Long trackerId, @PathVariable Long sectionId) {
        return budgetService.removeSection(trackerId, sectionId, CurrentUser.get());
    }

    @GetMapping("/periods/{month}/{slot}")
    public PeriodResponse period(@PathVariable Long trackerId, @PathVariable String month, @PathVariable int slot) {
        return budgetService.period(trackerId, month, slot, CurrentUser.get());
    }

    @PutMapping("/periods/{month}/{slot}")
    public PeriodResponse saveBudget(@PathVariable Long trackerId, @PathVariable String month, @PathVariable int slot,
            @Valid @RequestBody PeriodRequest request) {
        return budgetService.saveBudget(trackerId, month, slot, request, CurrentUser.get());
    }

    @PostMapping("/periods/{month}/{slot}/apply")
    public ApplyResponse apply(@PathVariable Long trackerId, @PathVariable String month, @PathVariable int slot,
            @Valid @RequestBody ApplyRequest request) {
        return budgetService.apply(trackerId, month, slot, request, CurrentUser.get());
    }

    /** Stops a repeating budget. The cutoffs it already made are kept. */
    @PostMapping("/series/{seriesId}/stop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stopSeries(@PathVariable Long trackerId, @PathVariable Long seriesId) {
        budgetService.stopSeries(trackerId, seriesId, CurrentUser.get());
    }

    /** Creates this cutoff's expense tracker. There is only ever one per budget. */
    @PostMapping("/periods/{month}/{slot}/expense")
    public PeriodResponse createExpense(@PathVariable Long trackerId, @PathVariable String month, @PathVariable int slot) {
        return budgetService.createExpense(trackerId, month, slot, CurrentUser.get());
    }
}
