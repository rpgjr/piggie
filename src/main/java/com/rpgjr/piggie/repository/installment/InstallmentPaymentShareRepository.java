package com.rpgjr.piggie.repository.installment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.installment.InstallmentPaymentShare;

public interface InstallmentPaymentShareRepository extends JpaRepository<InstallmentPaymentShare, Long> {

    List<InstallmentPaymentShare> findAllByPaymentIdInOrderByIdAsc(Collection<Long> paymentIds);

    List<InstallmentPaymentShare> findAllByPaymentIdOrderByIdAsc(Long paymentId);

    Optional<InstallmentPaymentShare> findByPaymentIdAndUserId(Long paymentId, Long userId);
}
