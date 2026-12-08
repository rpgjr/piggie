package com.rpgjr.piggie.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import com.rpgjr.piggie.model.dto.auth.AuthUser;

public final class CurrentUser {

    private CurrentUser() {
    }

    /** The logged-in person. Only call from endpoints that require authentication. */
    public static AuthUser get() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthUser user)) {
            throw new IllegalStateException("No logged-in user");
        }
        return user;
    }
}
