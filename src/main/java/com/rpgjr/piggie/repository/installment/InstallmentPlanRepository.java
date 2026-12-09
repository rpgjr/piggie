package com.rpgjr.piggie.repository.installment;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.enums.InstallmentStatus;
import com.rpgjr.piggie.model.entity.installment.InstallmentPlan;

public interface InstallmentPlanRepository extends JpaRepository<InstallmentPlan, Long> {

    List<InstallmentPlan> findAllByTrackerIdAndStatusNotOrderByIdDesc(Long trackerId, InstallmentStatus status);

    Optional<InstallmentPlan> findByIdAndTrackerId(Long id, Long trackerId);
}
