package com.rpgjr.piggie.service.auth;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.config.AppProperties;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.entity.auth.RefreshToken;
import com.rpgjr.piggie.repository.auth.RefreshTokenRepository;
import com.rpgjr.piggie.utils.TokenHasher;

import lombok.RequiredArgsConstructor;

/** Refresh tokens: random, stored hashed, rotated on every use. */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    public record Rotated(Long userId, String newToken) {
    }

    private final RefreshTokenRepository repository;
    private final AppProperties props;
    private final Clock clock;

    @Transactional
    public String issue(Long userId, String userAgent, String ip) {
        String raw = TokenHasher.newToken();
        LocalDateTime now = LocalDateTime.now(clock);
        RefreshToken token = new RefreshToken();
        token.setUserId(userId);
        token.setTokenHash(TokenHasher.sha256(raw));
        token.setUserAgent(userAgent == null ? null : userAgent.substring(0, Math.min(userAgent.length(), 255)));
        token.setIp(ip);
        token.setCreatedAt(now);
        token.setExpiresAt(now.plusDays(props.refresh().ttlDays()));
        repository.save(token);
        return raw;
    }

    /**
     * Swaps a valid token for a new one. A token that was already used means it may have been stolen,
     * so every session of that user is revoked. The revoke must survive the exception, hence noRollbackFor.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public Rotated rotate(String raw, String userAgent, String ip) {
        RefreshToken token = repository.findByTokenHash(TokenHasher.sha256(raw))
                .orElseThrow(RefreshTokenService::unauthorized);
        LocalDateTime now = LocalDateTime.now(clock);
        if (token.getRevokedAt() != null) {
            repository.revokeAllForUser(token.getUserId(), now);
            throw unauthorized();
        }
        if (!token.getExpiresAt().isAfter(now)) {
            throw unauthorized();
        }
        token.setRevokedAt(now);
        return new Rotated(token.getUserId(), issue(token.getUserId(), userAgent, ip));
    }

    @Transactional
    public void revoke(String raw) {
        repository.findByTokenHash(TokenHasher.sha256(raw)).ifPresent(t -> {
            if (t.getRevokedAt() == null) {
                t.setRevokedAt(LocalDateTime.now(clock));
            }
        });
    }

    @Transactional
    public void revokeAll(Long userId) {
        repository.revokeAllForUser(userId, LocalDateTime.now(clock));
    }

    private static ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Log in to continue.");
    }
}
