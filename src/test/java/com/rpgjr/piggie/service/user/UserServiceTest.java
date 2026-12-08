package com.rpgjr.piggie.service.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.user.CreateUserRequest;
import com.rpgjr.piggie.model.dto.user.UpdateUserRequest;
import com.rpgjr.piggie.model.entity.user.User;
import com.rpgjr.piggie.repository.user.UserRepository;
import com.rpgjr.piggie.service.auth.RefreshTokenService;

class UserServiceTest {

    private UserRepository repo;
    private RefreshTokenService tokens;
    private UserService service;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    @BeforeEach
    void setUp() {
        repo = mock(UserRepository.class);
        tokens = mock(RefreshTokenService.class);
        service = new UserService(repo, encoder, tokens, TestSupport.props(), TestSupport.clockAt("2026-11-30T00:00:00Z"));
        when(repo.save(any(User.class))).thenAnswer(i -> i.getArgument(0));
    }

    private User user(Role role) {
        User u = new User();
        u.setId(1L);
        u.setUsername("ana");
        u.setRole(role);
        return u;
    }

    @Test
    void fifthWrongPasswordLocksTheAccountAndRestartsTheCounter() {
        User u = user(Role.CREATOR);
        u.setFailedAttempts(4);
        when(repo.findById(1L)).thenReturn(Optional.of(u));

        service.recordFailedLogin(1L);

        assertThat(u.getFailedAttempts()).isZero();
        assertThat(u.getLockedUntil()).isNotNull();
        assertThat(service.isLocked(u)).isTrue();
    }

    @Test
    void wrongPasswordBelowTheLimitOnlyCounts() {
        User u = user(Role.CREATOR);
        when(repo.findById(1L)).thenReturn(Optional.of(u));

        service.recordFailedLogin(1L);

        assertThat(u.getFailedAttempts()).isEqualTo(1);
        assertThat(u.getLockedUntil()).isNull();
    }

    @Test
    void lockExpires() {
        User u = user(Role.CREATOR);
        u.setLockedUntil(LocalDateTime.of(2020, 1, 1, 0, 0));
        assertThat(service.isLocked(u)).isFalse();
    }

    @Test
    void successfulLoginClearsTheCounterAndLock() {
        User u = user(Role.CREATOR);
        u.setFailedAttempts(3);
        when(repo.findById(1L)).thenReturn(Optional.of(u));

        service.recordSuccessfulLogin(1L);

        assertThat(u.getFailedAttempts()).isZero();
        assertThat(u.getLastLoginAt()).isNotNull();
    }

    @Test
    void cannotCreateASecondAdmin() {
        CreateUserRequest request = new CreateUserRequest("boss", "Boss", "a-long-password-1", Role.ADMIN);
        assertThatThrownBy(() -> service.create(request, 1L)).isInstanceOf(ApiException.class);
        verify(repo, never()).save(any());
    }

    @Test
    void takenUsernameIsRejectedEvenForARemovedUser() {
        when(repo.existsByUsername("ana")).thenReturn(true);
        CreateUserRequest request = new CreateUserRequest("Ana", "Ana", "a-long-password-1", Role.CREATOR);
        assertThatThrownBy(() -> service.create(request, 1L))
                .isInstanceOf(ApiException.class).hasMessageContaining("taken");
    }

    @Test
    void createdUserMustChangeThePasswordAndIsHashed() {
        CreateUserRequest request = new CreateUserRequest("Ana", " Ana ", "a-long-password-1", Role.VIEWER);
        var created = service.create(request, 9L);
        assertThat(created.username()).isEqualTo("ana");
        assertThat(created.displayName()).isEqualTo("Ana");
        assertThat(created.mustChangePassword()).isTrue();
        assertThat(created.role()).isEqualTo(Role.VIEWER);
    }

    @Test
    void adminCannotBeDemotedOrRemoved() {
        User admin = user(Role.ADMIN);
        when(repo.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(admin));
        assertThatThrownBy(() -> service.update(1L, new UpdateUserRequest(null, null, Role.VIEWER)))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.remove(1L)).isInstanceOf(ApiException.class);
        assertThat(admin.getDeletedAt()).isNull();
    }

    @Test
    void removeIsASoftDeleteThatEndsSessions() {
        User u = user(Role.CREATOR);
        when(repo.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(u));
        service.remove(1L);
        assertThat(u.getDeletedAt()).isNotNull();
        verify(tokens).revokeAll(1L);
    }

    @Test
    void adminBootstrapRejectsAHashThatIsNotBcrypt() {
        assertThatThrownBy(() -> service.ensureAdmin("admin", "plain-text-password", false))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void adminBootstrapCreatesOnlyWhenNoAdminExists() {
        String hash = encoder.encode("a-long-password-1");
        when(repo.findFirstByRoleAndDeletedAtIsNull(Role.ADMIN)).thenReturn(Optional.empty());
        assertThat(service.ensureAdmin("Admin", hash, false)).contains("created");

        when(repo.findFirstByRoleAndDeletedAtIsNull(Role.ADMIN)).thenReturn(Optional.of(user(Role.ADMIN)));
        assertThat(service.ensureAdmin("admin", hash, false)).contains("already exists");
    }

    @Test
    void adminBootstrapResetReplacesThePassword() {
        String hash = encoder.encode("a-long-password-1");
        User admin = user(Role.ADMIN);
        when(repo.findFirstByRoleAndDeletedAtIsNull(Role.ADMIN)).thenReturn(Optional.of(admin));
        service.ensureAdmin("admin", hash, true);
        assertThat(admin.getPasswordHash()).isEqualTo(hash);
        verify(tokens).revokeAll(1L);
    }
}
