package com.chronolock.engine.repository;

import com.chronolock.engine.entity.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByUsernameAndActiveTrue(String username);
    Optional<AppUser> findByUsernameIgnoreCaseAndActiveTrue(String username);
    boolean existsByUsername(String username);
}