package com.rpgjr.piggie.model.entity.transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** How much of one expense a payout paid back, so a payback can be partial or cover several expenses. */
@Entity
@Table(name = "reimbursement_allocations")
@Getter
@Setter
@NoArgsConstructor
public class ReimbursementAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payout_txn_id", nullable = false, updatable = false)
    private Long payoutTxnId;

    @Column(name = "expense_txn_id", nullable = false, updatable = false)
    private Long expenseTxnId;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
