package com.rpgjr.piggie.repository.budget;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.budget.BudgetLine;

public interface BudgetLineRepository extends JpaRepository<BudgetLine, Long> {

    List<BudgetLine> findAllByPeriodId(Long periodId);

    Optional<BudgetLine> findByCategoryId(Long categoryId);

    Optional<BudgetLine> findByPeriodIdAndCategoryId(Long periodId, Long categoryId);
}
