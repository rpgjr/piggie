package com.rpgjr.piggie.model.dto.tracker;

/** A person who has an account and is not on the tracker yet, so they can be invited. */
public record InvitableResponse(Long userId, String username, String displayName) {
}
