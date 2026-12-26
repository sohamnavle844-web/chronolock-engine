package com.chronolock.engine.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    @Column(nullable = false)
    private String password; // BCrypt hashed

    @Column(nullable = false, length = 20)
    private String role; // "ADMIN" or "CENTER"

    @Column(nullable = false, length = 40)
    private String centerId; // e.g., "PUNE-01", "ADMIN-HQ"

    @Column(nullable = false)
    private boolean active = true;

    public AppUser(String username, String password, String role, String centerId) {
        this.username = username;
        this.password = password;
        this.role = role;
        this.centerId = centerId;
        this.active = true;
    }
}