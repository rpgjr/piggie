package com.rpgjr.piggie.controller.installment;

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

import com.rpgjr.piggie.model.dto.installment.PayRequest;
import com.rpgjr.piggie.model.dto.installment.PlanRequest;
import com.rpgjr.piggie.model.dto.installment.PlanResponse;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.installment.InstallmentService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/trackers/{trackerId}/installments")
@RequiredArgsConstructor
public class InstallmentController {

    private final InstallmentService installmentService;

    @GetMapping
    public List<PlanResponse> list(@PathVariable Long trackerId) {
        return installmentService.list(trackerId, CurrentUser.get());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<PlanResponse> add(@PathVariable Long trackerId, @Valid @RequestBody PlanRequest request) {
        return installmentService.add(trackerId, request, CurrentUser.get());
    }

    @DeleteMapping("/{planId}")
    public List<PlanResponse> remove(@PathVariable Long trackerId, @PathVariable Long planId) {
        return installmentService.remove(trackerId, planId, CurrentUser.get());
    }

    @PostMapping("/{planId}/payments/{paymentId}/pay")
    public List<PlanResponse> pay(@PathVariable Long trackerId, @PathVariable Long planId, @PathVariable Long paymentId,
            @RequestBody(required = false) PayRequest request) {
        return installmentService.pay(trackerId, planId, paymentId, request, CurrentUser.get());
    }

    @PostMapping("/{planId}/payments/{paymentId}/unpay")
    public List<PlanResponse> unpay(@PathVariable Long trackerId, @PathVariable Long planId, @PathVariable Long paymentId) {
        return installmentService.unpay(trackerId, planId, paymentId, CurrentUser.get());
    }
}
