package com.rpgjr.piggie.repository.budget;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.budget.BudgetSection;

public interface BudgetSectionRepository extends JpaRepository<BudgetSection, Long> {

    List<BudgetSection> findAllByTrackerIdAndArchivedAtIsNullOrderBySortOrderAscIdAsc(Long trackerId);

    Optional<BudgetSection> findByIdAndTrackerIdAndArchivedAtIsNull(Long id, Long trackerId);
}
