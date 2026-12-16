package com.techenglish.dictionary;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WordTagRepository extends JpaRepository<WordTag, Long> {

    List<WordTag> findByDeletedOrderByIdAsc(int deleted);

    Optional<WordTag> findByNameAndDeleted(String name, int deleted);

    /**
     * 含软删墓碑行，按 id 升序。WordTag 带 @SQLRestriction("deleted = 0")，
     * JPQL 查不出墓碑，同步下发删除标记必须绕开它走原生 SQL。
     */
    @org.springframework.data.jpa.repository.Query(value = "select * from word_tag order by id",
            nativeQuery = true)
    List<WordTag> findAllByOrderByIdAscIncludingDeleted();
}
