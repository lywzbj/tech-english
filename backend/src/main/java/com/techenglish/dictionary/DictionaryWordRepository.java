package com.techenglish.dictionary;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DictionaryWordRepository extends JpaRepository<DictionaryWord, Long> {

    Optional<DictionaryWord> findFirstByWordLowerAndDictionaryTypeAndDeletedOrderByIdDesc(
            String wordLower, DictionaryType dictionaryType, int deleted);

    Optional<DictionaryWord> findFirstByEntryIdAndDeletedOrderByIdDesc(long entryId, int deleted);
}
