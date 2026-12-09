package com.rpgjr.piggie.model.entity.budget;

import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.CategoryGroup;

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

/** A named block of a budget, such as Savings or Allowance. The kind decides how it counts in the totals. */
@Entity
@Table(name = "budget_sections")
@Getter
@Setter
@NoArgsConstructor
public class BudgetSection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tracker_id", nullable = false, updatable = false)
    private Long trackerId;

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CategoryGroup kind;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "archived_at")
    private LocalDateTime archivedAt;
}
