package com.rpgjr.piggie.model.dto.tracker;

import com.rpgjr.piggie.enums.TrackerRole;

public record MemberResponse(Long userId, String username, String displayName, TrackerRole role) {
}
