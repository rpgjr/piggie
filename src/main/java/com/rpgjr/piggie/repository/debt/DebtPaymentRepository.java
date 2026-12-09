package com.rpgjr.piggie.repository.debt;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.debt.DebtPayment;

public interface DebtPaymentRepository extends JpaRepository<DebtPayment, Long> {

    List<DebtPayment> findAllByEntryIdInAndVoidedAtIsNullOrderByPaidOnDescIdDesc(Collection<Long> entryIds);

    List<DebtPayment> findAllByEntryIdAndVoidedAtIsNull(Long entryId);

    Optional<DebtPayment> findByIdAndEntryId(Long id, Long entryId);
}
