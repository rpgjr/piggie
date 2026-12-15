package com.rpgjr.piggie.model.dto.installment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * startDate is the first month's due date. dueDay defaults to the day of startDate. Give termMonths, or monthlyAmount and the months follow from
 * it (the last month takes what is left). splitWith lists the members (two or more) who share every month equally.
 * paidMonths is how many months of an older plan are already paid, counted from the first.
 */
public record PlanRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 100) String merchant,
        @NotNull @DecimalMin(value = "0.01", message = "Enter an amount above zero") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal totalAmount,
        @DecimalMin("0") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal downPayment,
        @Min(1) @Max(120) Integer termMonths,
        @DecimalMin(value = "0.01", message = "Enter an amount above zero") @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal monthlyAmount,
        @NotNull LocalDate startDate,
        @Min(1) @Max(31) Integer dueDay,
        LocalDate purchasedOn,
        @Min(0) @Max(120) Integer paidMonths,
        List<Long> splitWith) {
}
