package com.rpgjr.piggie.security;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.service.user.UserService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Reads the Bearer token, loads the user from the database on every request (so a removed user or a changed
 * role takes effect at once) and blocks everything except the password change while a new password is due.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final Set<String> ALLOWED_WHEN_PASSWORD_DUE =
            Set.of("/api/auth/me", "/api/auth/change-password", "/api/auth/logout");

    private final JwtService jwtService;
    private final UserService userService;

    public JwtAuthFilter(JwtService jwtService, UserService userService) {
        this.jwtService = jwtService;
        this.userService = userService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            Optional<AuthUser> user = jwtService.parseUserId(header.substring(7))
                    .flatMap(userService::findActiveAuthUser);
            if (user.isPresent()) {
                AuthUser authUser = user.get();
                if (authUser.mustChangePassword() && !ALLOWED_WHEN_PASSWORD_DUE.contains(request.getRequestURI())) {
                    ErrorWriter.write(response, 403, "PASSWORD_CHANGE_REQUIRED", "Change your password to continue.");
                    return;
                }
                var authentication = new UsernamePasswordAuthenticationToken(authUser, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + authUser.role().name())));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        chain.doFilter(request, response);
    }
}
