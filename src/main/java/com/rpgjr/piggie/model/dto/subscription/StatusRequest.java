package com.rpgjr.piggie.model.dto.subscription;

import com.rpgjr.piggie.enums.SubscriptionStatus;

import jakarta.validation.constraints.NotNull;

public record StatusRequest(@NotNull SubscriptionStatus status) {
}
