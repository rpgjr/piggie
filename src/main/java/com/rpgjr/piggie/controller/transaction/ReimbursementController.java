package com.rpgjr.piggie.controller.transaction;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.transaction.OwedResponse;
import com.rpgjr.piggie.model.dto.transaction.PayoutResponse;
import com.rpgjr.piggie.model.dto.transaction.ReimburseRequest;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.transaction.ReimbursementService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Paying members back for what they paid from their own pocket in a shared tracker. */
@RestController
@RequestMapping("/api/trackers/{trackerId}/reimbursements")
@RequiredArgsConstructor
public class ReimbursementController {

    private final ReimbursementService reimbursementService;

    @GetMapping("/owed")
    public List<OwedResponse> owed(@PathVariable Long trackerId) {
        return reimbursementService.owed(trackerId, CurrentUser.get());
    }

    /** Undoes what was paid back for one expense. */
    @DeleteMapping("/expense/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undo(@PathVariable Long trackerId, @PathVariable Long expenseId) {
        reimbursementService.undoFor(trackerId, expenseId, CurrentUser.get());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<PayoutResponse> reimburse(@PathVariable Long trackerId, @Valid @RequestBody ReimburseRequest request) {
        return reimbursementService.reimburse(trackerId, request, CurrentUser.get());
    }
}
