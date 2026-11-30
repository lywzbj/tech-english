package com.techenglish.exam;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamAttemptRepository extends JpaRepository<ExamAttempt, Long> {

    List<ExamAttempt> findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(Long examPaperId, Long userId,
                                                                               Integer deleted);

    List<ExamAttempt> findByUserIdAndDeletedOrderByIdDesc(Long userId, Integer deleted);

    Optional<ExamAttempt> findByIdAndUserIdAndDeleted(Long id, Long userId, Integer deleted);
}
