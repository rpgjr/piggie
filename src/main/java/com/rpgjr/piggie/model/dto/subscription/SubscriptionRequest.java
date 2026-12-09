package com.rpgjr.piggie.model.dto.subscription;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.rpgjr.piggie.enums.BillingCycle;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SubscriptionRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull @DecimalMin(value = "0.01", message = "Enter an amount above zero") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal amount,
        @NotNull BillingCycle billingCycle,
        @NotNull LocalDate nextDueDate) {
}
