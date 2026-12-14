package com.rpgjr.piggie.service.account;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.AccountType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.account.AccountRequest;
import com.rpgjr.piggie.model.dto.account.AccountResponse;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.entity.account.Account;
import com.rpgjr.piggie.repository.account.AccountRepository;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;
    private final TrackerMemberService memberService;
    private final Clock clock;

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

    // ---- cards and wallets of a Budget tracker ----

    @Transactional(readOnly = true)
    public List<AccountResponse> list(Long trackerId, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        return accountRepository.findAllByTrackerIdAndArchivedAtIsNullOrderById(trackerId).stream().map(AccountService::toResponse).toList();
    }

    @Transactional
    public List<AccountResponse> create(Long trackerId, AccountRequest request, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        Account account = new Account();
        account.setTrackerId(trackerId);
        apply(account, request);
        accountRepository.save(account);
        return list(trackerId, caller);
    }

    @Transactional
    public List<AccountResponse> update(Long trackerId, Long id, AccountRequest request, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        Account account = require(trackerId, id);
        apply(account, request);
        accountRepository.save(account);
        return list(trackerId, caller);
    }

    @Transactional
    public List<AccountResponse> archive(Long trackerId, Long id, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        Account account = require(trackerId, id);
        account.setArchivedAt(LocalDateTime.now(clock));
        accountRepository.save(account);
        return list(trackerId, caller);
    }

    /** The cards marked "count in balance", for the balance breakdown. */
    @Transactional(readOnly = true)
    public List<AccountResponse> countedCards(Long trackerId) {
        return accountRepository.findAllByTrackerIdAndArchivedAtIsNullOrderById(trackerId).stream().filter(Account::isIncludeInBalance)
                .map(AccountService::toResponse).toList();
    }

    /** Every card's balance together. */
    @Transactional(readOnly = true)
    public BigDecimal totalBalance(Long trackerId) {
        return accountRepository.findAllByTrackerIdAndArchivedAtIsNullOrderById(trackerId).stream().map(Account::getOpeningBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Transactional(readOnly = true)
    public AccountResponse get(Long trackerId, Long id) {
        return toResponse(require(trackerId, id));
    }

    private Account require(Long trackerId, Long id) {
        return accountRepository.findByIdAndTrackerIdAndArchivedAtIsNull(id, trackerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "That card does not exist."));
    }

    private static void apply(Account account, AccountRequest request) {
        account.setName(request.name().trim());
        account.setType(request.type());
        account.setOpeningBalance(request.balance());
        account.setIncludeInBalance(request.includeInBalance());
        account.setIncludeInBudget(request.includeInBalance() && request.includeInBudget());
    }

    private static AccountResponse toResponse(Account a) {
        return new AccountResponse(a.getId(), a.getName(), a.getType(), a.getOpeningBalance(), a.isIncludeInBalance(), a.isIncludeInBudget());
    }
}
