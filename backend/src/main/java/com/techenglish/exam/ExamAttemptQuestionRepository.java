package com.techenglish.exam;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ExamAttemptQuestionRepository extends JpaRepository<ExamAttemptQuestion, Long> {

    List<ExamAttemptQuestion> findByAttemptIdAndDeletedOrderByIdAsc(Long attemptId, Integer deleted);

    /** 同步下发本人全部作答历史（含软删墓碑行），按 attempt 内顺序。 */
    List<ExamAttemptQuestion> findByAttemptIdInOrderByIdAsc(Collection<Long> attemptIds);
}
