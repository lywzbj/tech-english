package com.techenglish.paper;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaperRepository extends JpaRepository<Paper, Long> {

    List<Paper> findByPaperTypeAndOwnerTypeAndOwnerIdAndDeletedOrderByTierAsc(
            String paperType, String ownerType, Long ownerId, int deleted);

    Optional<Paper> findByPaperTypeAndOwnerTypeAndOwnerIdAndTierAndDeleted(
            String paperType, String ownerType, Long ownerId, int tier, int deleted);

    long countByDifficultyTagIdAndDeleted(Long difficultyTagId, int deleted);
}
