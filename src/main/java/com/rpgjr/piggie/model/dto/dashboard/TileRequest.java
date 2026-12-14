package com.rpgjr.piggie.model.dto.dashboard;

import com.rpgjr.piggie.enums.WidgetType;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** accountId is only used by CARD_BALANCE. label is optional: the tile has a default name. */
public record TileRequest(@NotNull WidgetType type, Long accountId, @Size(max = 60) String label) {
}
