package com.rpgjr.piggie.controller.account;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.account.AccountRequest;
import com.rpgjr.piggie.model.dto.account.AccountResponse;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.account.AccountService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The cards and wallets of a Budget tracker, each with the balance a person keeps up to date. */
@RestController
@RequestMapping("/api/trackers/{trackerId}/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    @GetMapping
    public List<AccountResponse> list(@PathVariable Long trackerId) {
        return accountService.list(trackerId, CurrentUser.get());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<AccountResponse> create(@PathVariable Long trackerId, @Valid @RequestBody AccountRequest request) {
        return accountService.create(trackerId, request, CurrentUser.get());
    }

    @PutMapping("/{id}")
    public List<AccountResponse> update(@PathVariable Long trackerId, @PathVariable Long id, @Valid @RequestBody AccountRequest request) {
        return accountService.update(trackerId, id, request, CurrentUser.get());
    }

    @DeleteMapping("/{id}")
    public List<AccountResponse> archive(@PathVariable Long trackerId, @PathVariable Long id) {
        return accountService.archive(trackerId, id, CurrentUser.get());
    }
}
