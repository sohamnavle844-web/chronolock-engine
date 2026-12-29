package com.chronolock.engine.service;

import com.chronolock.engine.entity.ExamPaper;
import com.chronolock.engine.repository.ExamPaperRepository;
import com.chronolock.engine.util.EncryptionUtil;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExamPaperServiceTest {

    private static final ZoneId ZONE = ZoneId.of("UTC");
    private static final LocalDateTime SCHEDULED_TIME = LocalDateTime.of(2026, 6, 15, 9, 0);

    @TempDir
    Path tempVaultDir;

    private ExamPaperRepository repository;
    private EncryptionUtil encryptionUtil;

    @BeforeEach
    void setUp() {
        repository = mock(ExamPaperRepository.class);
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        encryptionUtil = new EncryptionUtil(Base64.getEncoder().encodeToString(key));
    }

    private ExamPaperService createServiceAt(LocalDateTime now) {
        Instant instant = now.atZone(ZONE).toInstant();
        Clock fixedClock = Clock.fixed(instant, ZONE);
        ExamPaperService service = new ExamPaperService(repository, encryptionUtil, fixedClock);
        ReflectionTestUtils.setField(service, "storageDirectory", tempVaultDir.toString());
        return service;
    }

    private byte[] createMinimalPdfBytes() throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.addPage(new PDPage());
            doc.save(out);
            return out.toByteArray();
        }
    }

    private List<Path> listEncryptedFiles() throws IOException {
        try (Stream<Path> files = Files.list(tempVaultDir)) {
            return files.filter(p -> p.getFileName().toString().endsWith(".enc")).toList();
        }
    }

    @Test
    void unlockRefusedBeforeScheduledTime() throws IOException {
        ExamPaperService service = createServiceAt(SCHEDULED_TIME.minusSeconds(1));
        ExamPaper paper = new ExamPaper(1L, "CS-101", "Algorithms", SCHEDULED_TIME, true,
                tempVaultDir.resolve("locked_test.enc").toString());
        when(repository.findByPaperCode("CS-101")).thenReturn(Optional.of(paper));

        ExamPaperService.UnlockDeniedException ex = assertThrows(
                ExamPaperService.UnlockDeniedException.class,
                () -> service.unlockAndGetExamPaper("CS-101", "PUNE-01")
        );

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        assertEquals(ExamPaperService.UNAVAILABLE_MESSAGE, ex.getReason());
        assertEquals("DENIED", ex.getAuditStatus());
        verify(repository, never()).save(any());
    }

    @Test
    void unlockAllowedAfterScheduledTime() throws IOException {
        ExamPaperService service = createServiceAt(SCHEDULED_TIME.plusMinutes(1));
        byte[] encryptedPdf = encryptionUtil.encrypt(createMinimalPdfBytes());
        Path encPath = tempVaultDir.resolve("locked_ready.enc");
        Files.write(encPath, encryptedPdf);

        ExamPaper paper = new ExamPaper(1L, "CS-101", "Algorithms", SCHEDULED_TIME, true, encPath.toString());
        when(repository.findByPaperCode("CS-101")).thenReturn(Optional.of(paper));
        when(repository.save(any(ExamPaper.class))).thenAnswer(inv -> inv.getArgument(0));

        byte[] result = service.unlockAndGetExamPaper("CS-101", "PUNE-01");

        String header = new String(result, 0, 5, StandardCharsets.US_ASCII);
        assertEquals("%PDF-", header);
        assertFalse(paper.isLocked());
        verify(repository).save(paper);
    }

    @Test
    void missingPaperReturnsSameResponseAsLockedPaper() {
        ExamPaperService service = createServiceAt(SCHEDULED_TIME.minusHours(1));
        ExamPaper lockedPaper = new ExamPaper(1L, "LOCKED-1", "Math", SCHEDULED_TIME, true,
                tempVaultDir.resolve("locked_1.enc").toString());

        when(repository.findByPaperCode("LOCKED-1")).thenReturn(Optional.of(lockedPaper));
        when(repository.findByPaperCode("MISSING-1")).thenReturn(Optional.empty());

        ExamPaperService.UnlockDeniedException lockedEx = assertThrows(
                ExamPaperService.UnlockDeniedException.class,
                () -> service.unlockAndGetExamPaper("LOCKED-1", "PUNE-01")
        );
        ExamPaperService.UnlockDeniedException missingEx = assertThrows(
                ExamPaperService.UnlockDeniedException.class,
                () -> service.unlockAndGetExamPaper("MISSING-1", "PUNE-01")
        );

        assertEquals(lockedEx.getStatusCode(), missingEx.getStatusCode());
        assertEquals(lockedEx.getReason(), missingEx.getReason());
        assertEquals("DENIED", lockedEx.getAuditStatus());
        assertEquals("FAILED", missingEx.getAuditStatus());
    }

    @Test
    void duplicatePaperCodeReturnsConflictAndLeavesNoOrphanedFile() throws IOException {
        ExamPaperService service = createServiceAt(SCHEDULED_TIME);
        MockMultipartFile pdfFile = new MockMultipartFile(
                "file", "exam.pdf", "application/pdf", createMinimalPdfBytes());

        ExamPaper existing = new ExamPaper(1L, "DUP-01", "Physics", SCHEDULED_TIME, true, "existing.enc");
        when(repository.findByPaperCode("DUP-01")).thenReturn(Optional.of(existing));

        ExamPaper incoming = new ExamPaper();
        incoming.setPaperCode("DUP-01");
        incoming.setSubject("Physics");
        incoming.setScheduledUnlockTime(SCHEDULED_TIME);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.saveExamPaperWithFile(incoming, pdfFile)
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertTrue(listEncryptedFiles().isEmpty());

        // Also cover concurrent insert failing with DataIntegrityViolationException after writing .enc
        ExamPaper raceIncoming = new ExamPaper();
        raceIncoming.setPaperCode("DUP-RACE");
        raceIncoming.setSubject("Physics");
        raceIncoming.setScheduledUnlockTime(SCHEDULED_TIME);
        when(repository.findByPaperCode("DUP-RACE")).thenReturn(Optional.empty());
        when(repository.save(any(ExamPaper.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        ResponseStatusException raceEx = assertThrows(
                ResponseStatusException.class,
                () -> service.saveExamPaperWithFile(raceIncoming, pdfFile)
        );
        assertEquals(HttpStatus.CONFLICT, raceEx.getStatusCode());
        assertTrue(listEncryptedFiles().isEmpty());
    }

    @Test
    void nonPdfUploadReturnsBadRequestAndWritesNoFile() throws IOException {
        ExamPaperService service = createServiceAt(SCHEDULED_TIME);
        MockMultipartFile fakePdf = new MockMultipartFile(
                "file", "not-a-pdf.pdf", "application/pdf",
                "This is plain text, not a PDF".getBytes(StandardCharsets.UTF_8));

        ExamPaper paper = new ExamPaper();
        paper.setPaperCode("TEXT-01");
        paper.setSubject("History");
        paper.setScheduledUnlockTime(SCHEDULED_TIME);
        when(repository.findByPaperCode("TEXT-01")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.saveExamPaperWithFile(paper, fakePdf)
        );

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(listEncryptedFiles().isEmpty());
        verify(repository, never()).save(any());
    }
}
