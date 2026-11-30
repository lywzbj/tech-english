package com.techenglish.exam;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamPaperRepository extends JpaRepository<ExamPaper, Long> {

    List<ExamPaper> findByUserIdAndDeletedOrderByIdDesc(Long userId, Integer deleted);

    Optional<ExamPaper> findByIdAndUserIdAndDeleted(Long id, Long userId, Integer deleted);
}
