package com.techenglish.wordform;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WordFormItemRepository extends JpaRepository<WordFormItem, Long> {

    List<WordFormItem> findByDeletedOrderByIdAsc(Integer deleted);
}
