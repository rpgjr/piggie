package com.rpgjr.piggie.repository.subscription;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.subscription.Subscription;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

    List<Subscription> findAllByTrackerIdOrderByNextDueDateAsc(Long trackerId);

    Optional<Subscription> findByIdAndTrackerId(Long id, Long trackerId);
}
