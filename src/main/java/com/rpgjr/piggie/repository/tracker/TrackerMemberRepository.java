package com.rpgjr.piggie.repository.tracker;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.tracker.TrackerMember;

public interface TrackerMemberRepository extends JpaRepository<TrackerMember, Long> {

    Optional<TrackerMember> findByTrackerIdAndUserId(Long trackerId, Long userId);

    List<TrackerMember> findAllByTrackerIdOrderByCreatedAt(Long trackerId);

    List<TrackerMember> findAllByUserId(Long userId);

    long countByTrackerId(Long trackerId);
}
