package com.pod.iot.auth;

import com.pod.iot.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Creates the first admin from environment variables, so no default password lives in the code. */
@Component
class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AuthService authService;
    private final AppProperties.Auth settings;

    AdminBootstrap(AuthService authService, AppProperties properties) {
        this.authService = authService;
        this.settings = properties.auth();
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!StringUtils.hasText(settings.adminEmail()) || !StringUtils.hasText(settings.adminPassword())) {
            log.warn("ADMIN_EMAIL or ADMIN_PASSWORD is not set, so no admin was created");
            return;
        }
        if (settings.adminPassword().length() < 10) {
            throw new IllegalStateException("ADMIN_PASSWORD must be at least 10 characters");
        }
        boolean created = authService.create(settings.adminEmail(), settings.adminPassword(), Role.ADMIN).isPresent();
        log.info(created ? "Admin user created" : "Admin user already exists");
    }
}
