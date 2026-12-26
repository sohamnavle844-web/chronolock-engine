package com.chronolock.engine.dto;

import com.chronolock.engine.entity.ExamPaper;
import java.time.LocalDateTime;

public record ExamPaperResponse(
        Long id,
        String paperCode,
        String subject,
        LocalDateTime scheduledUnlockTime,
        boolean locked
) {
    public static ExamPaperResponse from(ExamPaper paper) {
        return new ExamPaperResponse(
                paper.getId(),
                paper.getPaperCode(),
                paper.getSubject(),
                paper.getScheduledUnlockTime(),
                paper.isLocked()
        );
    }
}