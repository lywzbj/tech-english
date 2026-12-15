package com.techenglish.exam;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExamPaperQuestionRepository extends JpaRepository<ExamPaperQuestion, Long> {

    List<ExamPaperQuestion> findByExamPaperIdInAndDeleted(Collection<Long> examPaperIds, Integer deleted);

    List<ExamPaperQuestion> findByExamPaperIdAndDeletedOrderBySortOrderAsc(Long examPaperId, Integer deleted);

    List<ExamPaperQuestion> findByExamPaperIdAndDeleted(Long examPaperId, Integer deleted);

    Optional<ExamPaperQuestion> findByExamPaperIdAndQuestionIdAndDeleted(Long examPaperId, Long questionId,
                                                                         Integer deleted);

    long countByExamPaperIdAndDeleted(Long examPaperId, Integer deleted);

    /** 含软删墓碑行：试卷删除时 membership 只软删不更新 updated_at，同步靠墓碑下发。 */
    List<ExamPaperQuestion> findByExamPaperIdIn(Collection<Long> examPaperIds);
}
