package com.rpgjr.piggie.repository.debt;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.debt.DebtEntry;

public interface DebtEntryRepository extends JpaRepository<DebtEntry, Long> {

    List<DebtEntry> findAllByTrackerIdAndDeletedAtIsNullOrderByEntryDateDescIdDesc(Long trackerId);

    Optional<DebtEntry> findByIdAndTrackerIdAndDeletedAtIsNull(Long id, Long trackerId);
}
