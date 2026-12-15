package com.rpgjr.piggie.model.dto.tracker;

import com.rpgjr.piggie.enums.BudgetCadence;
import com.rpgjr.piggie.enums.DebtDirection;
import com.rpgjr.piggie.enums.TrackerType;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Budget uses the cutoff days (default 15 and 30) and is made per cutoff unless cadence says MONTHLY. Debt takes an optional counterparty name; the direction defaults to OWED_TO_ME. */
public record CreateTrackerRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull TrackerType type,
        @Size(max = 255) String description,
        @Min(1) @Max(31) Integer cutoffDay1,
        @Min(1) @Max(31) Integer cutoffDay2,
        DebtDirection debtDirection,
        @Size(max = 80) String counterpartyName,
        BudgetCadence cadence) {
}
