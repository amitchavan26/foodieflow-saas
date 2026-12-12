package com.fooddelivery.user.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {

    private static final int MIN_PASSWORD_LENGTH = 12;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin-bootstrap.email:}")
    private String bootstrapEmail = "";

    @Value("${app.admin-bootstrap.password:}")
    private String bootstrapPassword = "";

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        bootstrap(bootstrapEmail, bootstrapPassword);
    }

    @Transactional
    public void bootstrap(String email, String password) {
        boolean emailMissing = (email == null || email.isBlank());
        boolean passwordMissing = (password == null || password.isBlank());

        if (emailMissing && passwordMissing) {
            return;
        }
        if (emailMissing || passwordMissing) {
            throw new IllegalStateException(
                    "Both APP_ADMIN_BOOTSTRAP_EMAIL and APP_ADMIN_BOOTSTRAP_PASSWORD must be provided together"
            );
        }

        String trimmedEmail = email.trim();
        if (!trimmedEmail.contains("@") || trimmedEmail.length() > 320) {
            throw new IllegalStateException("APP_ADMIN_BOOTSTRAP_EMAIL must be a valid email address");
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "APP_ADMIN_BOOTSTRAP_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters"
            );
        }

        if (userRepository.findByEmail(trimmedEmail).isPresent()) {
            log.info("Admin bootstrap skipped: account already exists for configured email");
            return;
        }

        User admin = new User();
        admin.setEmail(trimmedEmail);
        admin.setFullName("Platform Admin");
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setRole(User.UserRole.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        User saved = userRepository.save(admin);
        log.info("Bootstrapped initial ADMIN account id={}", saved.getId());
    }
}
