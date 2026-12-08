package com.rpgjr.piggie.service.user;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.config.AppProperties;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.UserStatus;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.user.CreateUserRequest;
import com.rpgjr.piggie.model.dto.user.ResetPasswordRequest;
import com.rpgjr.piggie.model.dto.user.UpdateUserRequest;
import com.rpgjr.piggie.model.dto.user.UserResponse;
import com.rpgjr.piggie.model.entity.user.User;
import com.rpgjr.piggie.repository.user.UserRepository;
import com.rpgjr.piggie.service.auth.RefreshTokenService;

import lombok.RequiredArgsConstructor;

/**
 * Accounts: lookups for login, lockout counters and the admin's create, edit, reset and remove.
 * Methods that return a User are for other services only; controllers get DTOs.
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private static final Pattern BCRYPT = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final AppProperties props;
    private final Clock clock;

    // ---- lookups ----

    public Optional<User> findActiveByUsername(String username) {
        return userRepository.findByUsernameAndDeletedAtIsNull(normalize(username)).filter(UserService::isActive);
    }

    public Optional<User> findActiveById(Long id) {
        return userRepository.findByIdAndDeletedAtIsNull(id).filter(UserService::isActive);
    }

    public Optional<AuthUser> findActiveAuthUser(Long id) {
        return findActiveById(id).map(UserService::toAuthUser);
    }

    public UserResponse getResponse(Long id) {
        return toResponse(findActiveById(id).orElseThrow(UserService::notFound));
    }

    public static AuthUser toAuthUser(User u) {
        return new AuthUser(u.getId(), u.getUsername(), u.getRole(), u.isMustChangePassword());
    }

    public static UserResponse toResponse(User u) {
        return new UserResponse(u.getId(), u.getUsername(), u.getDisplayName(), u.getRole(), u.getStatus(),
                u.isMustChangePassword(), u.getLastLoginAt(), u.getCreatedAt());
    }

    // ---- login bookkeeping ----

    public boolean isLocked(User user) {
        return user.getLockedUntil() != null && user.getLockedUntil().isAfter(LocalDateTime.now(clock));
    }

    /** Counts a wrong password. At the limit the account locks and the counter restarts. */
    @Transactional
    public void recordFailedLogin(Long userId) {
        userRepository.findById(userId).ifPresent(user -> {
            int attempts = user.getFailedAttempts() + 1;
            if (attempts >= props.login().maxFailedAttempts()) {
                user.setLockedUntil(LocalDateTime.now(clock).plusMinutes(props.login().lockMinutes()));
                attempts = 0;
            }
            user.setFailedAttempts(attempts);
        });
    }

    @Transactional
    public User recordSuccessfulLogin(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(UserService::notFound);
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(LocalDateTime.now(clock));
        return user;
    }

    @Transactional
    public User changeOwnPassword(Long userId, String newPassword) {
        User user = userRepository.findById(userId).orElseThrow(UserService::notFound);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        refreshTokenService.revokeAll(userId);
        return user;
    }

    // ---- admin ----

    public List<UserResponse> list() {
        return userRepository.findAllByDeletedAtIsNullOrderByUsername().stream().map(UserService::toResponse).toList();
    }

    @Transactional
    public UserResponse create(CreateUserRequest request, Long actorId) {
        if (request.role() == Role.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ADMIN_NOT_ALLOWED", "There is only one admin.");
        }
        String username = normalize(request.username());
        if (userRepository.existsByUsername(username)) {
            throw usernameTaken();
        }
        User user = new User();
        user.setUsername(username);
        user.setDisplayName(request.displayName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(request.role());
        user.setMustChangePassword(true);
        user.setCreatedBy(actorId);
        user.setCreatedAt(LocalDateTime.now(clock));
        return toResponse(userRepository.save(user));
    }

    @Transactional
    public UserResponse update(Long id, UpdateUserRequest request) {
        User user = userRepository.findByIdAndDeletedAtIsNull(id).orElseThrow(UserService::notFound);
        if (request.role() != null && request.role() != user.getRole()) {
            if (user.getRole() == Role.ADMIN) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ADMIN_FIXED", "The admin cannot be demoted.");
            }
            if (request.role() == Role.ADMIN) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ADMIN_NOT_ALLOWED", "There is only one admin.");
            }
            user.setRole(request.role());
        }
        if (request.username() != null) {
            String username = normalize(request.username());
            if (!username.equals(user.getUsername())) {
                if (userRepository.existsByUsername(username)) {
                    throw usernameTaken();
                }
                user.setUsername(username);
            }
        }
        if (request.displayName() != null) {
            user.setDisplayName(request.displayName().trim());
        }
        return toResponse(user);
    }

    /** Sets a new starting password. The person must change it at the next login. Also clears a lockout. */
    @Transactional
    public void resetPassword(Long id, ResetPasswordRequest request) {
        User user = userRepository.findByIdAndDeletedAtIsNull(id).orElseThrow(UserService::notFound);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setMustChangePassword(true);
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        refreshTokenService.revokeAll(id);
    }

    /** Soft delete. The row stays, so history keeps the name and the username stays reserved. */
    @Transactional
    public void remove(Long id) {
        User user = userRepository.findByIdAndDeletedAtIsNull(id).orElseThrow(UserService::notFound);
        if (user.getRole() == Role.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ADMIN_FIXED", "The admin cannot be removed.");
        }
        user.setDeletedAt(LocalDateTime.now(clock));
        user.setStatus(UserStatus.DISABLED);
        refreshTokenService.revokeAll(id);
        // TODO when trackers exist: a removed owner of a shared tracker needs a new owner first (question 36).
    }

    // ---- first admin ----

    /**
     * Creates the admin from the environment when none exists. With reset set, replaces the admin's password
     * instead. Returns what happened, for the log.
     */
    @Transactional
    public String ensureAdmin(String username, String passwordHash, boolean reset) {
        if (!BCRYPT.matcher(passwordHash).matches()) {
            throw new IllegalStateException("ADMIN_PASSWORD_HASH is not a BCrypt hash");
        }
        Optional<User> existing = userRepository.findFirstByRoleAndDeletedAtIsNull(Role.ADMIN);
        if (existing.isPresent()) {
            if (!reset) {
                return "Admin already exists";
            }
            User admin = existing.get();
            admin.setPasswordHash(passwordHash);
            admin.setMustChangePassword(false);
            admin.setFailedAttempts(0);
            admin.setLockedUntil(null);
            refreshTokenService.revokeAll(admin.getId());
            return "Admin password reset. Unset ADMIN_RESET_PASSWORD now";
        }
        String name = normalize(username);
        if (userRepository.existsByUsername(name)) {
            throw new IllegalStateException("ADMIN_USERNAME '" + name + "' is already used by another account");
        }
        User admin = new User();
        admin.setUsername(name);
        admin.setDisplayName(name);
        admin.setPasswordHash(passwordHash);
        admin.setRole(Role.ADMIN);
        admin.setMustChangePassword(false);
        admin.setCreatedAt(LocalDateTime.now(clock));
        userRepository.save(admin);
        return "Admin '" + name + "' created";
    }

    // ---- helpers ----

    private static boolean isActive(User u) {
        return u.getStatus() == UserStatus.ACTIVE && u.getDeletedAt() == null;
    }

    private static String normalize(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found.");
    }

    private static ApiException usernameTaken() {
        return new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "That username is taken.");
    }
}
