package com.techenglish.dictionary;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface DictionaryWordRepository extends JpaRepository<DictionaryWord, Long> {

    Optional<DictionaryWord> findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(
            String wordLower, DictionaryType dictionaryType, int deleted);

    Optional<DictionaryWord> findFirstByWordLowerAndDictionaryTypeOrderByIdDesc(
            String wordLower, DictionaryType dictionaryType);

    Optional<DictionaryWord> findFirstByEntryIdAndDeletedOrderByIdDesc(long entryId, int deleted);

    List<DictionaryWord> findAllByOrderByIdAsc();

    @Query("SELECT MAX(w.updatedAt) FROM DictionaryWord w")
    Instant maxUpdatedAt();
}
