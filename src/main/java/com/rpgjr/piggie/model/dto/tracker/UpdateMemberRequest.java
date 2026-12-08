package com.rpgjr.piggie.model.dto.tracker;

import com.rpgjr.piggie.enums.TrackerRole;

import jakarta.validation.constraints.NotNull;

public record UpdateMemberRequest(@NotNull TrackerRole role) {
}
