package com.rpgjr.piggie.model.entity.account;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.AccountType;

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

/** Where money sits: a cash, bank, e-wallet or card account. opening_balance is the balance a person keeps up to date. */
@Entity
@Table(name = "accounts")
@Getter
@Setter
@NoArgsConstructor
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tracker_id", nullable = false, updatable = false)
    private Long trackerId;

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountType type;

    @Column(name = "opening_balance", nullable = false, precision = 14, scale = 2)
    private BigDecimal openingBalance = BigDecimal.ZERO;

    /** Counted in the Balance of the budget's expense tracker. The column keeps its first name. */
    @Column(name = "include_in_income", nullable = false)
    private boolean includeInBalance;

    /** Also shown in the budget's summary. Only set when includeInBalance is. */
    @Column(name = "include_in_budget", nullable = false)
    private boolean includeInBudget;

    /** Credit cards only: how much can be spent on it. */
    @Column(name = "credit_limit", precision = 14, scale = 2)
    private BigDecimal creditLimit;

    /** Credit cards only: the share of the limit to stay under, such as 30. */
    @Column(name = "credit_target_percent")
    private BigDecimal creditTargetPercent;

    @Column(name = "archived_at")
    private LocalDateTime archivedAt;
}
