package com.techenglish.dictionary;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface WordTagLinkRepository extends JpaRepository<WordTagLink, Long> {

    List<WordTagLink> findByWordIdAndDeletedOrderByIdAsc(Long wordId, int deleted);

    long countByTagIdAndDeleted(Long tagId, int deleted);

    /** 含软删行：整组覆盖时需要找到可复活的旧关联。 */
    @Query("select l from WordTagLink l where l.wordId = ?1 and l.tagId = ?2")
    List<WordTagLink> findAnyByWordIdAndTagId(Long wordId, Long tagId);

    /** 含软删墓碑行，按 id 升序：同步增量下发删除标记时用（无 @SQLRestriction，JPQL 也能全查）。 */
    @Query("select l from WordTagLink l order by l.id")
    List<WordTagLink> findAllByOrderByIdAscIncludingDeleted();
}
