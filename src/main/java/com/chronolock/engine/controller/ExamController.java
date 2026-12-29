package com.chronolock.engine.controller;

import com.chronolock.engine.dto.ExamPaperResponse;
import com.chronolock.engine.entity.AuditLog;
import com.chronolock.engine.entity.ExamPaper;
import com.chronolock.engine.repository.AuditLogRepository;
import com.chronolock.engine.service.ExamPaperService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;

@RestController
@RequestMapping("/api/exams")
@RequiredArgsConstructor
public class ExamController {

    private static final String PAPER_CODE_PATTERN = "[a-zA-Z0-9_-]{1,64}";

    private final ExamPaperService service;
    private final AuditLogRepository auditLogRepository;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ExamPaperResponse> uploadExam(
            @RequestParam("paperCode") String paperCode,
            @RequestParam("subject") String subject,
            @RequestParam("scheduledUnlockTime") String scheduledUnlockTime,
            @RequestParam("file") MultipartFile file) {

        String actor = currentActor();
        String code = requireValidPaperCode(paperCode);

        if (subject == null || subject.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Subject is required.");
        }

        if (scheduledUnlockTime == null || scheduledUnlockTime.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Scheduled unlock time is required.");
        }

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An exam file is required.");
        }

        LocalDateTime unlockTime;
        try {
            unlockTime = LocalDateTime.parse(scheduledUnlockTime.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid unlock time format. Use YYYY-MM-DDTHH:MM.");
        }

        ExamPaper paper = new ExamPaper();
        paper.setPaperCode(code);
        paper.setSubject(subject.trim());
        paper.setScheduledUnlockTime(unlockTime);

        try {
            ExamPaper saved = service.saveExamPaperWithFile(paper, file);
            auditLogRepository.save(new AuditLog(
                    "UPLOAD", "SUCCESS", code, actor,
                    "Uploaded & encrypted for unlock at " + unlockTime));
            return ResponseEntity.status(HttpStatus.CREATED).body(ExamPaperResponse.from(saved));
        } catch (ResponseStatusException ex) {
            auditLogRepository.save(new AuditLog(
                    "UPLOAD", "FAILED", code, actor, ex.getReason()));
            throw ex;
        }
    }

    @PostMapping("/unlock/{paperCode}")
    public ResponseEntity<byte[]> unlockExam(@PathVariable String paperCode) {

        String actor = currentActor();
        String center = currentCenterId();
        String code = requireValidPaperCode(paperCode);

        byte[] pdfBytes;
        try {
            pdfBytes = service.unlockAndGetExamPaper(code, center);
            auditLogRepository.save(new AuditLog(
                    "UNLOCK", "SUCCESS", code, center,
                    "Issued watermarked PDF to " + actor));
        } catch (ExamPaperService.UnlockDeniedException ex) {
            auditLogRepository.save(new AuditLog(
                    "UNLOCK", ex.getAuditStatus(), code, center,
                    truncate(ex.getAuditDetail(), 255)));
            throw ex;
        } catch (ResponseStatusException ex) {
            String status = ex.getStatusCode().value() == 403 ? "DENIED" : "FAILED";
            auditLogRepository.save(new AuditLog(
                    "UNLOCK", status, code, center, truncate(ex.getReason(), 255)));
            throw ex;
        } catch (RuntimeException ex) {
            String detail = (ex.getMessage() != null && !ex.getMessage().isBlank())
                    ? ex.getMessage()
                    : ex.getClass().getSimpleName();
            auditLogRepository.save(new AuditLog(
                    "UNLOCK", "FAILED", code, center,
                    truncate("Unexpected error: " + detail, 255)));
            throw ex;
        }

        String safeCenter = center.replaceAll("[^a-zA-Z0-9_-]", "_");
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename("Unlocked_" + code + "_" + safeCenter + ".pdf")
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdfBytes.length)
                .body(pdfBytes);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Object> handleResponseStatus(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode())
                .body(Map.of(
                        "status", ex.getStatusCode().value(),
                        "error", ex.getReason() == null ? "Request failed." : ex.getReason()));
    }

    private String requireValidPaperCode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paper code is required.");
        }
        String code = raw.trim();
        if (!code.matches(PAPER_CODE_PATTERN)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Paper code may contain only letters, digits, '_' and '-' (max 64 characters).");
        }
        return code;
    }

    private String currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getName() != null) ? auth.getName() : "UNKNOWN";
    }

    private String currentCenterId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getDetails() instanceof String centerId && !centerId.isBlank()) {
            return centerId;
        }
        return currentActor();
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}