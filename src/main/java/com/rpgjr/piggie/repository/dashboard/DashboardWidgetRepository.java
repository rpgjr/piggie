package com.rpgjr.piggie.repository.dashboard;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.dashboard.DashboardWidget;

public interface DashboardWidgetRepository extends JpaRepository<DashboardWidget, Long> {

    List<DashboardWidget> findAllByTrackerIdAndUserIdOrderBySortOrderAscIdAsc(Long trackerId, Long userId);

    Optional<DashboardWidget> findByIdAndTrackerIdAndUserId(Long id, Long trackerId, Long userId);
}
