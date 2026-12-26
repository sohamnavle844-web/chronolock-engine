package com.chronolock.engine.controller;

import com.chronolock.engine.entity.AppUser;
import com.chronolock.engine.repository.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/users")
public class UserAdminController {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserAdminController(AppUserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public record CreateUserRequest(String username, String password, String role, String centerId) {}
    public record UserResponse(Long id, String username, String role, String centerId, boolean active) {}

    @PostMapping
    public ResponseEntity<?> createUser(@RequestBody CreateUserRequest req) {
        if (req.username() == null || req.username().isBlank() ||
                req.password() == null || req.password().isBlank() ||
                req.centerId() == null || req.centerId().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Username, password, and centerId are required."));
        }

        String username = req.username().trim().toLowerCase();
        if (userRepository.existsByUsername(username)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Username already exists."));
        }

        String role = "ADMIN".equalsIgnoreCase(req.role()) ? "ADMIN" : "CENTER";
        AppUser saved = userRepository.save(new AppUser(
                username,
                passwordEncoder.encode(req.password()),
                role,
                req.centerId().trim().toUpperCase()
        ));

        return ResponseEntity.status(HttpStatus.CREATED).body(
                new UserResponse(saved.getId(), saved.getUsername(), saved.getRole(), saved.getCenterId(), saved.isActive())
        );
    }

    @GetMapping
    public List<UserResponse> listUsers() {
        return userRepository.findAll().stream()
                .map(u -> new UserResponse(u.getId(), u.getUsername(), u.getRole(), u.getCenterId(), u.isActive()))
                .toList();
    }
}