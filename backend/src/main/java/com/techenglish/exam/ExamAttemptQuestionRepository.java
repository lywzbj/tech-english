package com.techenglish.exam;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExamAttemptQuestionRepository extends JpaRepository<ExamAttemptQuestion, Long> {

    List<ExamAttemptQuestion> findByAttemptIdAndDeletedOrderByIdAsc(Long attemptId, Integer deleted);
}
