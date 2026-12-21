package com.chronolock.engine.repository;

import com.chronolock.engine.entity.ExamPaper;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ExamPaperRepository extends JpaRepository<ExamPaper, Long>{
    Optional<ExamPaper> findByPaperCode(String paperCode);
}