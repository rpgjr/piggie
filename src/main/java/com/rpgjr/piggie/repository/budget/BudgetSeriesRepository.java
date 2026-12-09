package com.rpgjr.piggie.repository.budget;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.budget.BudgetSeries;

public interface BudgetSeriesRepository extends JpaRepository<BudgetSeries, Long> {

    /** Newest first, so a newer repeat wins over an older one for the cutoffs they share. */
    List<BudgetSeries> findAllByTrackerIdAndStoppedAtIsNullOrderByIdDesc(Long trackerId);

    List<BudgetSeries> findAllByStoppedAtIsNull();
}
