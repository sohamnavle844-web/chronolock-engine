package com.chronolock.engine.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "audit_logs")
@Getter
@Setter
@NoArgsConstructor
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String action;      // UPLOAD, UNLOCK

    @Column(nullable = false)
    private String status;      // SUCCESS, DENIED, FAILED

    @Column(nullable = false)
    private String paperCode;

    @Column(nullable = false)
    private String actor;       // username or centerId from JWT

    @Column(length = 255)
    private String details;

    @Column(nullable = false)
    private LocalDateTime timestamp = LocalDateTime.now();

    public AuditLog(String action, String status, String paperCode, String actor, String details) {
        this.action = action;
        this.status = status;
        this.paperCode = paperCode;
        this.actor = actor;
        this.details = details;
    }
}