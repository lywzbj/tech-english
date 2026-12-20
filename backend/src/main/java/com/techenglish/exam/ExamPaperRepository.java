package com.techenglish.exam;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamPaperRepository extends JpaRepository<ExamPaper, Long> {

    List<ExamPaper> findByUserIdAndDeletedOrderByIdDesc(Long userId, Integer deleted);

    /** 含软删墓碑行：离线内容同步下发全站试卷（按 id 升序稳定增量）。 */
    List<ExamPaper> findAllByOrderByIdAsc();

    Optional<ExamPaper> findByIdAndUserIdAndDeleted(Long id, Long userId, Integer deleted);
}
