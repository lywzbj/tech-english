package com.techenglish.concept;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConceptNodeRepository extends JpaRepository<ConceptNode, Long> {

    List<ConceptNode> findAllByOrderByPathAscSortOrderAscIdAsc();

    Optional<ConceptNode> findFirstByNodeType(ConceptNodeType nodeType);

    boolean existsByParentIdAndNameIgnoreCase(Long parentId, String name);

    boolean existsByParentIdAndNameIgnoreCaseAndIdNot(Long parentId, String name, Long id);

    long countByParentId(Long parentId);

    Optional<ConceptNode> findFirstByParentIdOrderBySortOrderDescIdDesc(Long parentId);

    List<ConceptNode> findByPathStartingWithOrderByPathAsc(String prefix);
}
