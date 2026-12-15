package com.rpgjr.piggie.repository.subscription;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.subscription.SubscriptionPayment;

public interface SubscriptionPaymentRepository extends JpaRepository<SubscriptionPayment, Long> {

    List<SubscriptionPayment> findAllBySubscriptionIdInOrderByDueDateDescIdDesc(Collection<Long> subscriptionIds);

    Optional<SubscriptionPayment> findByIdAndSubscriptionId(Long id, Long subscriptionId);

    Optional<SubscriptionPayment> findFirstBySubscriptionIdOrderByDueDateDescIdDesc(Long subscriptionId);
}
