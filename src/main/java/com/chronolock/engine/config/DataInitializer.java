package com.chronolock.engine.config;

import com.chronolock.engine.entity.AppUser;
import com.chronolock.engine.repository.AppUserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(AppUserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (!userRepository.existsByUsername("admin")) {
            userRepository.save(new AppUser(
                    "admin",
                    passwordEncoder.encode("admin123"),
                    "ADMIN",
                    "ADMIN-HQ"
            ));
        }
        if (!userRepository.existsByUsername("pune01")) {
            userRepository.save(new AppUser(
                    "pune01",
                    passwordEncoder.encode("center123"),
                    "CENTER",
                    "PUNE-01"
            ));
        }
    }
}