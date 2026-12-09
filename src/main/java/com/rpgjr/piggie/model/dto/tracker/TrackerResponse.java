package com.rpgjr.piggie.model.dto.tracker;

import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.BudgetCadence;
import com.rpgjr.piggie.enums.DebtDirection;
import com.rpgjr.piggie.enums.TrackerRole;
import com.rpgjr.piggie.enums.TrackerScope;
import com.rpgjr.piggie.enums.TrackerType;

/** myRole is the caller's role in this tracker; canEdit also accounts for a read-only account. */
public record TrackerResponse(
        Long id,
        String name,
        TrackerType type,
        TrackerScope scope,
        String description,
        Integer cutoffDay1,
        Integer cutoffDay2,
        DebtDirection debtDirection,
        String counterpartyName,
        Long ownerId,
        Long parentTrackerId,
        TrackerRole myRole,
        boolean canEdit,
        boolean archived,
        LocalDateTime createdAt,
        BudgetCadence cadence) {
}
