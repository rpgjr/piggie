package com.rpgjr.piggie.model.entity.debt;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.DebtStatus;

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

/** One IOU line in a Debt tracker: something borrowed or lent. */
@Entity
@Table(name = "debt_entries")
@Getter
@Setter
@NoArgsConstructor
public class DebtEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tracker_id", nullable = false, updatable = false)
    private Long trackerId;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    /** The whole bill this debt was split from. Null when it was not split. */
    @Column(name = "total_amount", precision = 14, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "amount_paid", nullable = false, precision = 14, scale = 2)
    private BigDecimal amountPaid = BigDecimal.ZERO;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DebtStatus status = DebtStatus.UNPAID;

    @Column(name = "paid_on")
    private LocalDate paidOn;

    @Column(columnDefinition = "TEXT")
    private String note;

    /** Who lent the money and who owes it back. Both are members of the tracker; null on debts made before this. */
    @Column(name = "lender_id")
    private Long lenderId;

    @Column(name = "borrower_id")
    private Long borrowerId;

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
