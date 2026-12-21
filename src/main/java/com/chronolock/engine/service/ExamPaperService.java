package com.chronolock.engine.service;

import com.chronolock.engine.entity.ExamPaper;
import com.chronolock.engine.repository.ExamPaperRepository;
import com.chronolock.engine.util.EncryptionUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ExamPaperService {

    private final ExamPaperRepository repository;
    private final EncryptionUtil encryptionUtil;

    private final String STORAGE_DIRECTORY = "C:\\ChronoLock\\Vault\\";

    public ExamPaper saveExamPaperWithFile(ExamPaper paper, MultipartFile file) throws Exception {
        new File(STORAGE_DIRECTORY).mkdirs();

        String fileName = UUID.randomUUID() + "_" + file.getOriginalFilename();
        File tempFile = new File(STORAGE_DIRECTORY + "temp_" + fileName);
        File encryptedFile = new File(STORAGE_DIRECTORY + "locked_" + fileName);

        file.transferTo(tempFile);
        encryptionUtil.encrypt(tempFile, encryptedFile);
        tempFile.delete();

        paper.setEncryptedFilePath(encryptedFile.getAbsolutePath());
        paper.setLocked(true);
        return repository.save(paper);
    }

    public File unlockAndGetExamPaper(String paperCode) throws Exception {
        ExamPaper paper = repository.findByPaperCode(paperCode)
                .orElseThrow(() -> new RuntimeException("Exam Paper not found!"));

        if (paper.isLocked() && LocalDateTime.now().isAfter(paper.getScheduledUnlockTime())) {
            paper.setLocked(false);
            repository.save(paper);
        }

        if (paper.isLocked()) {
            throw new RuntimeException("Access Denied: The scheduled time has not been reached.");
        }

        File encryptedFile = new File(paper.getEncryptedFilePath());
        File decryptedFile = new File(STORAGE_DIRECTORY + "unlocked_" + paperCode + ".pdf");
        encryptionUtil.decrypt(encryptedFile, decryptedFile);

        return decryptedFile;
    }
}