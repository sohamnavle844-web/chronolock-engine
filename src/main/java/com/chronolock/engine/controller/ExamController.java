package com.chronolock.engine.controller;

import com.chronolock.engine.entity.ExamPaper;
import com.chronolock.engine.service.ExamPaperService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/exams")
@RequiredArgsConstructor
public class ExamController {

    private final ExamPaperService service;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ExamPaper> uploadExam(
            @RequestParam("paperCode") String paperCode,
            @RequestParam("subject") String subject,
            @RequestParam("scheduledUnlockTime") String scheduledUnlockTime,
            @RequestParam("file") MultipartFile file) {
        try {
            ExamPaper paper = new ExamPaper();
            paper.setPaperCode(paperCode);
            paper.setSubject(subject);
            paper.setScheduledUnlockTime(LocalDateTime.parse(scheduledUnlockTime));

            return ResponseEntity.ok(service.saveExamPaperWithFile(paper, file));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/download/{paperCode}")
    public ResponseEntity<FileSystemResource> downloadExam(@PathVariable String paperCode) {
        try {
            File decryptedFile = service.unlockAndGetExamPaper(paperCode);
            FileSystemResource resource = new FileSystemResource(decryptedFile);

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + decryptedFile.getName())
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(resource);
        } catch (RuntimeException e) {
            return ResponseEntity.status(403).build();
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }
}