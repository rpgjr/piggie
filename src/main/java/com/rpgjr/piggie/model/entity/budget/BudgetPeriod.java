package com.rpgjr.piggie.model.entity.budget;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.BudgetStatus;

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

/** One budget: a month and a cutoff. Saving it creates the linked Expense tracker. */
@Entity
@Table(name = "budget_periods")
@Getter
@Setter
@NoArgsConstructor
public class BudgetPeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tracker_id", nullable = false, updatable = false)
    private Long trackerId;

    @Column(name = "budget_month", nullable = false, updatable = false, length = 7)
    private String budgetMonth;

    @Column(name = "cutoff_slot", nullable = false, updatable = false)
    private int cutoffSlot;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BudgetStatus status = BudgetStatus.DRAFT;

    /** Set when this cutoff came from a repeating budget. */
    @Column(name = "series_id")
    private Long seriesId;

    @Column(name = "saved_at")
    private LocalDateTime savedAt;

    @Column(name = "saved_by")
    private Long savedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
