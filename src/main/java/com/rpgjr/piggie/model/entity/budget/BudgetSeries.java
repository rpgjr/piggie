package com.rpgjr.piggie.model.entity.budget;

import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.SeriesSlots;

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

/** A budget that repeats from a month on, with no end, until someone stops it. */
@Entity
@Table(name = "budget_series")
@Getter
@Setter
@NoArgsConstructor
public class BudgetSeries {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tracker_id", nullable = false, updatable = false)
    private Long trackerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "slot_mode", nullable = false)
    private SeriesSlots slotMode;

    @Column(name = "start_month", nullable = false, updatable = false, length = 7)
    private String startMonth;

    @Column(nullable = false)
    private boolean publish = true;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "stopped_at")
    private LocalDateTime stoppedAt;
}
