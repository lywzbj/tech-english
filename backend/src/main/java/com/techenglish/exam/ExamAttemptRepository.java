package com.techenglish.exam;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamAttemptRepository extends JpaRepository<ExamAttempt, Long> {

    List<ExamAttempt> findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(Long examPaperId, Long userId,
                                                                               Integer deleted);

    List<ExamAttempt> findByExamPaperIdAndDeleted(Long examPaperId, Integer deleted);

    List<ExamAttempt> findByUserIdAndDeletedOrderByIdDesc(Long userId, Integer deleted);

    Optional<ExamAttempt> findByIdAndUserIdAndDeleted(Long id, Long userId, Integer deleted);

    /** 同步下发本人全部作答历史（含软删墓碑行），id 升序稳定同步。 */
    List<ExamAttempt> findByUserIdOrderByIdAsc(Long userId);
}
