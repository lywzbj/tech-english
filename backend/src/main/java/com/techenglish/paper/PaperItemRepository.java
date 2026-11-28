package com.techenglish.paper;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaperItemRepository extends JpaRepository<PaperItem, Long> {

    List<PaperItem> findByPaperIdAndDeletedOrderBySeqNoAsc(Long paperId, int deleted);

    /** Guards the "reset AI bank" action: a question already baked into a paper must survive. */
    boolean existsByQuestionIdAndDeleted(Long questionId, int deleted);
}
