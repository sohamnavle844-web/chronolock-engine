package com.chronolock.engine.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "exam_papers")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExamPaper{

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String paperCode;

    @Column(nullable = false)
    private String subject;

    @Column(nullable = false)
    private LocalDateTime scheduledUnlockTime;

    @Column(nullable = false)
    private boolean isLocked = true;

    @Column(nullable = false)
    private String encryptedFilePath;
}
