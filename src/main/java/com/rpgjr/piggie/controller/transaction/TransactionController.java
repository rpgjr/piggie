package com.rpgjr.piggie.controller.transaction;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.transaction.SummaryResponse;
import com.rpgjr.piggie.model.dto.transaction.TransactionRequest;
import com.rpgjr.piggie.model.dto.transaction.TransactionResponse;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.transaction.TransactionService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The money log of one tracker. Dates are ISO (2026-12-08). */
@RestController
@RequestMapping("/api/trackers/{trackerId}")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;

    @GetMapping("/transactions")
    public List<TransactionResponse> list(@PathVariable Long trackerId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return transactionService.list(trackerId, from, to, CurrentUser.get());
    }

    @GetMapping("/summary")
    public SummaryResponse summary(@PathVariable Long trackerId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return transactionService.summary(trackerId, from, to, CurrentUser.get());
    }

    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse create(@PathVariable Long trackerId, @Valid @RequestBody TransactionRequest request) {
        return transactionService.create(trackerId, request, CurrentUser.get());
    }

    @PutMapping("/transactions/{id}")
    public TransactionResponse update(@PathVariable Long trackerId, @PathVariable Long id,
            @Valid @RequestBody TransactionRequest request) {
        return transactionService.update(trackerId, id, request, CurrentUser.get());
    }

    @DeleteMapping("/transactions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long trackerId, @PathVariable Long id) {
        transactionService.delete(trackerId, id, CurrentUser.get());
    }
}
