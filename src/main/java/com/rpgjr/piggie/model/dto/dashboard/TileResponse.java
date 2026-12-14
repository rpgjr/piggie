package com.rpgjr.piggie.model.dto.dashboard;

import com.rpgjr.piggie.enums.WidgetType;

public record TileResponse(Long id, WidgetType type, Long accountId, String label) {
}
