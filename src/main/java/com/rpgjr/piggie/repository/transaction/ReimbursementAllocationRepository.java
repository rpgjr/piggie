package com.rpgjr.piggie.repository.transaction;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.transaction.ReimbursementAllocation;

public interface ReimbursementAllocationRepository extends JpaRepository<ReimbursementAllocation, Long> {

    List<ReimbursementAllocation> findAllByPayoutTxnId(Long payoutTxnId);

    List<ReimbursementAllocation> findAllByExpenseTxnIdIn(Collection<Long> expenseTxnIds);
}
