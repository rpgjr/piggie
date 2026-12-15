package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.ReimbursementStatus;
import com.rpgjr.piggie.enums.SpendType;
import com.rpgjr.piggie.enums.TransactionType;

public record TransactionResponse(
        Long id,
        TransactionType type,
        BigDecimal amount,
        LocalDate txnDate,
        String description,
        Long categoryId,
        String categoryName,
        SpendType spendType,
        boolean badChoice,
        String note,
        Long createdBy,
        String createdByName,
        LocalDateTime createdAt,
        Long paidBy,
        String paidByName,
        ReimbursementStatus reimbursementStatus,
        BigDecimal reimbursedAmount,
        LocalDate reimbursedOn,
        Long paidWithId,
        String paidWithName) {
}
