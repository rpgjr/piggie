package com.rpgjr.piggie.repository.account;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.account.Account;

public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findFirstByTrackerIdAndArchivedAtIsNullOrderById(Long trackerId);

    List<Account> findAllByTrackerIdAndArchivedAtIsNullOrderById(Long trackerId);

    Optional<Account> findByIdAndTrackerIdAndArchivedAtIsNull(Long id, Long trackerId);
}
