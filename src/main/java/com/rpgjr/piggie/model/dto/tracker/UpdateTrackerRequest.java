package com.rpgjr.piggie.model.dto.tracker;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** Only the fields that are present change. Type, direction and owner never change. */
public record UpdateTrackerRequest(
        @Size(min = 1, max = 100) String name,
        @Size(max = 255) String description,
        @Min(1) @Max(31) Integer cutoffDay1,
        @Min(1) @Max(31) Integer cutoffDay2,
        @Size(max = 80) String counterpartyName) {
}
