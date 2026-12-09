package com.rpgjr.piggie.service.account;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.AccountType;
import com.rpgjr.piggie.model.entity.account.Account;
import com.rpgjr.piggie.repository.account.AccountRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;

    /** The account new transactions go to. A tracker gets a Cash account the first time it needs one. */
    @Transactional
    public Long defaultAccountId(Long trackerId) {
        return accountRepository.findFirstByTrackerIdAndArchivedAtIsNullOrderById(trackerId)
                .orElseGet(() -> {
                    Account account = new Account();
                    account.setTrackerId(trackerId);
                    account.setName("Cash");
                    account.setType(AccountType.CASH);
                    return accountRepository.save(account);
                })
                .getId();
    }
}
