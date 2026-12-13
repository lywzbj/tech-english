package com.techenglish.dictionary;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WordTagRepository extends JpaRepository<WordTag, Long> {

    List<WordTag> findByDeletedOrderByIdAsc(int deleted);

    Optional<WordTag> findByNameAndDeleted(String name, int deleted);
}
