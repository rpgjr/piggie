package com.rpgjr.piggie.model.dto.dashboard;

import jakarta.validation.constraints.Size;

public record LabelRequest(@Size(max = 60) String label) {
}
