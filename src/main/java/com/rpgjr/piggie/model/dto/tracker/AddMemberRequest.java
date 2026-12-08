package com.rpgjr.piggie.model.dto.tracker;

import com.rpgjr.piggie.enums.TrackerRole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Role must be CONTRIBUTOR or VIEWER; there is one owner. */
public record AddMemberRequest(@NotBlank String username, @NotNull TrackerRole role) {
}
