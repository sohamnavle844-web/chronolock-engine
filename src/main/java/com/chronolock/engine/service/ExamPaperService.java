package com.chronolock.engine.service;

import com.chronolock.engine.entity.ExamPaper;
import com.chronolock.engine.repository.ExamPaperRepository;
import com.chronolock.engine.util.EncryptionUtil;
import com.chronolock.engine.util.PdfWatermarkUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ExamPaperService {

    public static final String UNAVAILABLE_MESSAGE =
            "Access denied: exam paper is not available for unlock.";
    private static final byte[] PDF_MAGIC_BYTES = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final ExamPaperRepository repository;
    private final EncryptionUtil encryptionUtil;
    private final Clock clock;

    @Value("${chronolock.storage.dir:C:/ChronoLock/Vault}")
    private String storageDirectory;

    public ExamPaper saveExamPaperWithFile(ExamPaper paper, MultipartFile file) {
        if (paper.getPaperCode() == null || paper.getPaperCode().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paper code is required.");
        }
        String paperCode = paper.getPaperCode().trim();
        paper.setPaperCode(paperCode);

        if (paper.getScheduledUnlockTime() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Scheduled unlock time is required.");
        }

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Exam PDF file is required.");
        }

        // 1. Block duplicate paper codes BEFORE encrypting or touching disk
        if (repository.findByPaperCode(paperCode).isPresent()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Paper code already exists: " + paperCode
            );
        }

        // 2. Read file bytes in RAM and verify it is a real PDF
        byte[] plainBytes;
        try {
            plainBytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read uploaded file.", e);
        }

        if (!isValidPdf(plainBytes)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid file: please upload a real PDF document."
            );
        }

        // 3. Encrypt strictly in RAM (no temp plaintext file on disk)
        byte[] encryptedBytes = encryptionUtil.encrypt(plainBytes);

        // 4. Save only the locked bytes using a safe UUID filename
        Path vaultDir = Paths.get(storageDirectory);
        Path encryptedPath = vaultDir.resolve("locked_" + UUID.randomUUID() + ".enc");

        try {
            Files.createDirectories(vaultDir);
            Files.write(encryptedPath, encryptedBytes);

            paper.setEncryptedFilePath(encryptedPath.toAbsolutePath().toString());
            paper.setLocked(true);
            return repository.save(paper);
        } catch (DataIntegrityViolationException e) {
            deleteQuietly(encryptedPath);
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Paper code already exists: " + paperCode,
                    e
            );
        } catch (IOException e) {
            deleteQuietly(encryptedPath);
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to save encrypted exam file.",
                    e
            );
        } catch (RuntimeException e) {
            deleteQuietly(encryptedPath);
            throw e;
        }
    }

    public byte[] unlockAndGetExamPaper(String paperCode, String centerId) {
        if (paperCode == null || paperCode.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paper code is required.");
        }
        String normalizedCode = paperCode.trim();
        String normalizedCenter = (centerId == null || centerId.isBlank())
                ? "UNASSIGNED"
                : centerId.trim();

        ExamPaper paper = repository.findByPaperCode(normalizedCode)
                .orElseThrow(() -> new UnlockDeniedException(
                        "FAILED",
                        "Exam paper not found: " + normalizedCode
                ));

        // 1. Check time-lock
        boolean shouldUnlock = paper.isLocked();
        if (shouldUnlock && LocalDateTime.now(clock).isBefore(paper.getScheduledUnlockTime())) {
            throw new UnlockDeniedException(
                    "DENIED",
                    "Access Denied: The scheduled unlock time has not been reached."
            );
        }

        // 2. Read encrypted bytes from vault
        Path encryptedPath = Paths.get(paper.getEncryptedFilePath());
        if (!Files.exists(encryptedPath)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Encrypted file is missing from vault storage."
            );
        }

        byte[] encryptedBytes;
        try {
            encryptedBytes = Files.readAllBytes(encryptedPath);
        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to read encrypted exam file.",
                    e
            );
        }

        // 3. Decrypt strictly in RAM (unlocked PDF never hits disk)
        byte[] plainPdf;
        try {
            plainPdf = encryptionUtil.decrypt(encryptedBytes);
        } catch (SecurityException e) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Integrity check failed: file was tampered with or key mismatch.",
                    e
            );
        }

        // 4. Stamp dynamic forensic watermark and flatten pages strictly in RAM
        byte[] watermarkedPdf;
        try {
            watermarkedPdf = PdfWatermarkUtil.applyForensicWatermarkAndFlatten(
                    plainPdf, normalizedCode, normalizedCenter);
        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to apply forensic watermark to exam PDF.",
                    e
            );
        }

        // 5. Mark unlocked only after decryption and watermarking succeed
        if (shouldUnlock) {
            paper.setLocked(false);
            repository.save(paper);
        }

        return watermarkedPdf;
    }

    private boolean isValidPdf(byte[] bytes) {
        return bytes.length >= PDF_MAGIC_BYTES.length
                && Arrays.equals(bytes, 0, PDF_MAGIC_BYTES.length, PDF_MAGIC_BYTES, 0, PDF_MAGIC_BYTES.length);
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Best-effort cleanup so failed DB saves do not leave orphan files
        }
    }

    /**
     * Externally identical 403 response for missing and time-locked papers so callers
     * cannot probe paper codes, while preserving accurate internal audit details.
     */
    public static class UnlockDeniedException extends ResponseStatusException {
        private final String auditStatus;
        private final String auditDetail;

        public UnlockDeniedException(String auditStatus, String auditDetail) {
            super(HttpStatus.FORBIDDEN, UNAVAILABLE_MESSAGE);
            this.auditStatus = auditStatus;
            this.auditDetail = auditDetail;
        }

        public String getAuditStatus() {
            return auditStatus;
        }

        public String getAuditDetail() {
            return auditDetail;
        }
    }
}