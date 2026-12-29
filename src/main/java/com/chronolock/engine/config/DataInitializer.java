package com.chronolock.engine.config;

import com.chronolock.engine.entity.AppUser;
import com.chronolock.engine.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "chronolock.seed.enabled", havingValue = "true")
public class DataInitializer implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String adminPassword;
    private final String centerPassword;

    public DataInitializer(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${chronolock.seed.admin-password}") String adminPassword,
            @Value("${chronolock.seed.center-password}") String centerPassword) {
        if (adminPassword == null || adminPassword.isBlank()) {
            throw new IllegalStateException(
                    "chronolock.seed.admin-password must be set and non-blank when chronolock.seed.enabled=true");
        }
        if (centerPassword == null || centerPassword.isBlank()) {
            throw new IllegalStateException(
                    "chronolock.seed.center-password must be set and non-blank when chronolock.seed.enabled=true");
        }
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminPassword = adminPassword;
        this.centerPassword = centerPassword;
    }

    @Override
    public void run(String... args) {
        if (!userRepository.existsByUsername("admin")) {
            userRepository.save(new AppUser(
                    "admin",
                    passwordEncoder.encode(adminPassword),
                    "ADMIN",
                    "ADMIN-HQ"
            ));
        }
        if (!userRepository.existsByUsername("pune01")) {
            userRepository.save(new AppUser(
                    "pune01",
                    passwordEncoder.encode(centerPassword),
                    "CENTER",
                    "PUNE-01"
            ));
        }
    }
}