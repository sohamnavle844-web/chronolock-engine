package com.chronolock.engine.controller;

import com.chronolock.engine.entity.AppUser;
import com.chronolock.engine.repository.AppUserRepository;
import com.chronolock.engine.security.JwtUtil;
import com.chronolock.engine.security.LoginAttemptService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final LoginAttemptService loginAttemptService;

    public AuthController(AppUserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          JwtUtil jwtUtil,
                          LoginAttemptService loginAttemptService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.loginAttemptService = loginAttemptService;
    }

    public record LoginRequest(String username, String password) {}

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        if (request == null || request.username() == null || request.username().isBlank()
                || request.password() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid username or password"));
        }

        String normalizedUsername = request.username().trim().toLowerCase(Locale.ROOT);
        if (loginAttemptService.isBlocked(normalizedUsername)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "Too many failed login attempts. Please try again later."));
        }

        Optional<AppUser> userOpt = userRepository.findByUsernameIgnoreCaseAndActiveTrue(normalizedUsername);
        if (userOpt.isEmpty() || !passwordEncoder.matches(request.password(), userOpt.get().getPassword())) {
            loginAttemptService.recordFailure(normalizedUsername);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid username or password"));
        }

        loginAttemptService.recordSuccess(normalizedUsername);
        AppUser user = userOpt.get();
        String role = user.getRole();
        String centerId = user.getCenterId();

        String token = jwtUtil.generateToken(user.getUsername(), role, centerId);
        return ResponseEntity.ok(Map.of(
                "token", token,
                "username", user.getUsername(),
                "role", role,
                "centerId", centerId
        ));
    }
}