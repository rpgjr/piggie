package com.rpgjr.piggie.model.dto.installment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What can change on a plan after its schedule is made. */
public record PlanUpdateRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 100) String merchant) {
}
