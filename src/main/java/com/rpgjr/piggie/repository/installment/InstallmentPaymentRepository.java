package com.rpgjr.piggie.repository.installment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.installment.InstallmentPayment;

public interface InstallmentPaymentRepository extends JpaRepository<InstallmentPayment, Long> {

    List<InstallmentPayment> findAllByPlanIdInOrderByPlanIdAscSeqNoAsc(Collection<Long> planIds);

    List<InstallmentPayment> findAllByPlanIdOrderBySeqNoAsc(Long planId);

    Optional<InstallmentPayment> findByIdAndPlanId(Long id, Long planId);
}
