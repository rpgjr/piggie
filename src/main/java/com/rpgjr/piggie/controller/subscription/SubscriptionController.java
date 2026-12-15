package com.rpgjr.piggie.controller.subscription;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.subscription.StatusRequest;
import com.rpgjr.piggie.model.dto.subscription.SubscriptionRequest;
import com.rpgjr.piggie.model.dto.subscription.SubscriptionsResponse;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.subscription.SubscriptionService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/trackers/{trackerId}/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    @GetMapping
    public SubscriptionsResponse list(@PathVariable Long trackerId) {
        return subscriptionService.list(trackerId, CurrentUser.get());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SubscriptionsResponse add(@PathVariable Long trackerId, @Valid @RequestBody SubscriptionRequest request) {
        return subscriptionService.add(trackerId, request, CurrentUser.get());
    }

    @PutMapping("/{id}")
    public SubscriptionsResponse update(@PathVariable Long trackerId, @PathVariable Long id,
            @Valid @RequestBody SubscriptionRequest request) {
        return subscriptionService.update(trackerId, id, request, CurrentUser.get());
    }

    @PostMapping("/{id}/paid")
    public SubscriptionsResponse paid(@PathVariable Long trackerId, @PathVariable Long id) {
        return subscriptionService.markPaid(trackerId, id, CurrentUser.get());
    }

    @PostMapping("/{id}/payments/{paymentId}/undo")
    public SubscriptionsResponse undo(@PathVariable Long trackerId, @PathVariable Long id, @PathVariable Long paymentId) {
        return subscriptionService.undoPayment(trackerId, id, paymentId, CurrentUser.get());
    }

    @PostMapping("/{id}/status")
    public SubscriptionsResponse status(@PathVariable Long trackerId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return subscriptionService.setStatus(trackerId, id, request, CurrentUser.get());
    }
}
