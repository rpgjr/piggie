package com.rpgjr.piggie.repository.transaction;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.transaction.Transaction;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    List<Transaction> findByTrackerIdAndDeletedAtIsNullAndTxnDateBetweenOrderByTxnDateDescIdDesc(
            Long trackerId, LocalDate from, LocalDate to);

    Optional<Transaction> findByIdAndTrackerIdAndDeletedAtIsNull(Long id, Long trackerId);

    /** Expenses a member paid that the pool still owes them for, oldest first. */
    List<Transaction> findByTrackerIdAndDeletedAtIsNullAndPaidByIsNotNullAndReimbursementStatusInOrderByTxnDateAscIdAsc(
            Long trackerId, java.util.Collection<com.rpgjr.piggie.enums.ReimbursementStatus> statuses);
}
