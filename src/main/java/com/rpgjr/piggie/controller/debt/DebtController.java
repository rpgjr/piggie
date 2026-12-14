package com.rpgjr.piggie.controller.debt;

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

import com.rpgjr.piggie.model.dto.debt.DebtEntryRequest;
import com.rpgjr.piggie.model.dto.debt.DebtPaymentRequest;
import com.rpgjr.piggie.model.dto.debt.DebtResponse;
import com.rpgjr.piggie.model.dto.debt.DebtSettleRequest;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.debt.DebtService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/trackers/{trackerId}/debts")
@RequiredArgsConstructor
public class DebtController {

    private final DebtService debtService;

    @GetMapping
    public DebtResponse list(@PathVariable Long trackerId) {
        return debtService.list(trackerId, CurrentUser.get());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DebtResponse add(@PathVariable Long trackerId, @Valid @RequestBody DebtEntryRequest request) {
        return debtService.addEntry(trackerId, request, CurrentUser.get());
    }

    @PutMapping("/{entryId}")
    public DebtResponse update(@PathVariable Long trackerId, @PathVariable Long entryId, @Valid @RequestBody DebtEntryRequest request) {
        return debtService.updateEntry(trackerId, entryId, request, CurrentUser.get());
    }

    @DeleteMapping("/{entryId}")
    public DebtResponse delete(@PathVariable Long trackerId, @PathVariable Long entryId) {
        return debtService.deleteEntry(trackerId, entryId, CurrentUser.get());
    }

    @PostMapping("/{entryId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public DebtResponse pay(@PathVariable Long trackerId, @PathVariable Long entryId,
            @Valid @RequestBody DebtPaymentRequest request) {
        return debtService.addPayment(trackerId, entryId, request, CurrentUser.get());
    }

    /** One payment over several debts, oldest first. */
    @PostMapping("/settle")
    public DebtResponse settle(@PathVariable Long trackerId, @Valid @RequestBody DebtSettleRequest request) {
        return debtService.settle(trackerId, request, CurrentUser.get());
    }

    /** Cancels debts that go both ways between two people against each other. */
    @PostMapping("/offset")
    public DebtResponse offset(@PathVariable Long trackerId, @Valid @RequestBody DebtSettleRequest request) {
        return debtService.offset(trackerId, request, CurrentUser.get());
    }

    @PostMapping("/{entryId}/pay-remaining")
    public DebtResponse payRemaining(@PathVariable Long trackerId, @PathVariable Long entryId) {
        return debtService.payRemaining(trackerId, entryId, CurrentUser.get());
    }

    @DeleteMapping("/{entryId}/payments/{paymentId}")
    public DebtResponse voidPayment(@PathVariable Long trackerId, @PathVariable Long entryId, @PathVariable Long paymentId) {
        return debtService.voidPayment(trackerId, entryId, paymentId, CurrentUser.get());
    }
}
