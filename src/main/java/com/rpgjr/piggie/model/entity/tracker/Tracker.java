package com.rpgjr.piggie.model.entity.tracker;

import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.DebtDirection;
import com.rpgjr.piggie.enums.TrackerScope;
import com.rpgjr.piggie.enums.TrackerType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "trackers")
@Getter
@Setter
@NoArgsConstructor
public class Tracker {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private Long ownerId;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TrackerType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TrackerScope scope = TrackerScope.PERSONAL;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private com.rpgjr.piggie.enums.BudgetCadence cadence = com.rpgjr.piggie.enums.BudgetCadence.CUTOFF;

    @Column(name = "cutoff_day_1")
    private Integer cutoffDay1;

    @Column(name = "cutoff_day_2")
    private Integer cutoffDay2;

    @Enumerated(EnumType.STRING)
    @Column(name = "debt_direction")
    private DebtDirection debtDirection;

    @Column(name = "counterparty_name", length = 80)
    private String counterpartyName;

    /** An Expense tracker points at the Budget tracker it was created from. */
    @Column(name = "parent_tracker_id", updatable = false)
    private Long parentTrackerId;

    @Column(length = 255)
    private String description;

    @Column(name = "archived_at")
    private LocalDateTime archivedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
