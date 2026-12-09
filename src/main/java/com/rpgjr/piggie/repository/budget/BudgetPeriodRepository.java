package com.rpgjr.piggie.repository.budget;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.budget.BudgetPeriod;

public interface BudgetPeriodRepository extends JpaRepository<BudgetPeriod, Long> {

    Optional<BudgetPeriod> findByTrackerIdAndBudgetMonthAndCutoffSlot(Long trackerId, String budgetMonth, int cutoffSlot);

    List<BudgetPeriod> findAllByTrackerId(Long trackerId);

    Optional<BudgetPeriod> findByTrackerIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(Long trackerId, java.time.LocalDate from, java.time.LocalDate to);

    List<BudgetPeriod> findAllByTrackerIdOrderByBudgetMonthDescCutoffSlotDesc(Long trackerId);
}
