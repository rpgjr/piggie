package com.rpgjr.piggie.model.entity.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.ReimbursementStatus;
import com.rpgjr.piggie.enums.SpendType;
import com.rpgjr.piggie.enums.TransactionType;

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

/** The ledger: every peso in or out is one row. Deleting sets deleted_at, so a mistake can be recovered. */
@Entity
@Table(name = "transactions")
@Getter
@Setter
@NoArgsConstructor
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tracker_id", nullable = false, updatable = false)
    private Long trackerId;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(name = "category_id")
    private Long categoryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "txn_date", nullable = false)
    private LocalDate txnDate;

    @Column(length = 255)
    private String description;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "is_bad_choice", nullable = false)
    private boolean badChoice;

    @Enumerated(EnumType.STRING)
    @Column(name = "spend_type")
    private SpendType spendType;

    /** The card the expense was paid with, from the budget's cards. Null is cash. */
    @Column(name = "paid_with_account_id")
    private Long paidWithAccountId;

    /** Null for money paid from the shared pool. Set when a member paid for it from their own pocket. */
    @Column(name = "paid_by")
    private Long paidBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "reimbursement_status", nullable = false)
    private ReimbursementStatus reimbursementStatus = ReimbursementStatus.NOT_NEEDED;

    @Column(name = "reimbursed_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal reimbursedAmount = BigDecimal.ZERO;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;
}
