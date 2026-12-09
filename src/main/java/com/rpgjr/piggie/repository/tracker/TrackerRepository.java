package com.rpgjr.piggie.repository.tracker;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rpgjr.piggie.model.entity.tracker.Tracker;

public interface TrackerRepository extends JpaRepository<Tracker, Long> {

    List<Tracker> findAllByParentTrackerId(Long parentTrackerId);

    /** Trackers the person is a member of, either the active ones or the archived ones. */
    @Query("""
            select t from Tracker t
            where t.id in (select m.trackerId from TrackerMember m where m.userId = :userId)
              and (:archived = true and t.archivedAt is not null or :archived = false and t.archivedAt is null)
            order by t.name
            """)
    List<Tracker> findForMember(@Param("userId") Long userId, @Param("archived") boolean archived);
}
