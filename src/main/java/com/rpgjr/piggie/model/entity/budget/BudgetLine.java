package com.rpgjr.piggie.model.entity.budget;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The planned amount for one item in one budget. */
@Entity
@Table(name = "budget_lines")
@Getter
@Setter
@NoArgsConstructor
public class BudgetLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "period_id", nullable = false, updatable = false)
    private Long periodId;

    @Column(name = "category_id", nullable = false, updatable = false)
    private Long categoryId;

    /** Added by logging money in, rather than planned in the budget. */
    @Column(name = "auto_added", nullable = false)
    private boolean autoAdded;

    @Column(name = "planned_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal plannedAmount;
}
