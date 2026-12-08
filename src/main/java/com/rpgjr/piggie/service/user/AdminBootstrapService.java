package com.rpgjr.piggie.service.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;

import com.rpgjr.piggie.config.AppProperties;

import lombok.RequiredArgsConstructor;

/** On start, creates the admin from ADMIN_USERNAME and ADMIN_PASSWORD_HASH if no admin exists yet. */
@Service
@RequiredArgsConstructor
public class AdminBootstrapService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapService.class);

    private final UserService userService;
    private final AppProperties props;

    @Override
    public void run(ApplicationArguments args) {
        AppProperties.Admin admin = props.admin();
        if (isBlank(admin.username()) || isBlank(admin.passwordHash())) {
            log.warn("Admin bootstrap skipped: ADMIN_USERNAME or ADMIN_PASSWORD_HASH is not set");
            return;
        }
        log.info("Admin bootstrap: {}",
                userService.ensureAdmin(admin.username(), admin.passwordHash(), admin.resetPassword()));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
