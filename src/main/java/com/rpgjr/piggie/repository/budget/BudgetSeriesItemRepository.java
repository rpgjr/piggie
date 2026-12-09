package com.rpgjr.piggie.repository.budget;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.budget.BudgetSeriesItem;

public interface BudgetSeriesItemRepository extends JpaRepository<BudgetSeriesItem, Long> {

    List<BudgetSeriesItem> findAllBySeriesIdOrderByIdAsc(Long seriesId);
}
