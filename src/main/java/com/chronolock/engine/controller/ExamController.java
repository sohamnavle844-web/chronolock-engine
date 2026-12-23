package com.chronolock.engine.controller;

import com.chronolock.engine.entity.ExamPaper;
import com.chronolock.engine.service.ExamPaperService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ExamPaper> uploadExam(
            @RequestParam("paperCode") String paperCode,
            @RequestParam("subject") String subject,
            @RequestParam("scheduledUnlockTime") String scheduledUnlockTime,
            @RequestParam("file") MultipartFile file) {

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

        ExamPaper saved = service.saveExamPaperWithFile(paper, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PostMapping("/unlock/{paperCode}")
    public ResponseEntity<byte[]> unlockExam(@PathVariable String paperCode) {
        String code = requireValidPaperCode(paperCode);

        byte[] pdfBytes = service.unlockAndGetExamPaper(code);

        ContentDisposition disposition = ContentDisposition.attachment()
                .filename("Unlocked_" + code + ".pdf")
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
}