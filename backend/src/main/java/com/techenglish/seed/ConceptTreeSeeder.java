package com.techenglish.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds the grammar-concept skeleton once, when the tree still has no top-level
 * nodes. The guard is intentional: after the learner edits or deletes anything,
 * later boots must never add or resurrect seed nodes. A leaf that references a
 * Markdown lecture in the seed JSON gets its summary and {@code content_md};
 * other leaves stay empty so lectures are authored per node later. A
 * lecture-bearing seed node that also lists children is still created as a
 * KNOWLEDGE node: the parent keeps the full lecture and children hold the
 * split chapters.
 */
@Component
@Order(11)
@RequiredArgsConstructor
public class ConceptTreeSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ConceptTreeSeeder.class);
    private static final int SORT_STEP = 10;

    private final ConceptNodeRepository nodeRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        ConceptNode root = nodeRepository.findFirstByNodeType(ConceptNodeType.ROOT).orElse(null);
        if (root == null) {
            log.warn("Concept tree seed skipped: root node is missing");
            return;
        }
        if (nodeRepository.countByParentId(root.getId()) > 0) {
            return;
        }
        int created = 0;
        int sortOrder = SORT_STEP;
        for (ConceptTreeSeedData.NodeSeed stage : ConceptTreeSeedData.stages(objectMapper)) {
            created += createSubtree(root, stage, sortOrder);
            sortOrder += SORT_STEP;
        }
        log.info("Seeded concept tree skeleton: {} nodes under root {}", created, root.getId());
    }

    private int createSubtree(ConceptNode parent, ConceptTreeSeedData.NodeSeed seed, int sortOrder) {
        ConceptNode node = new ConceptNode();
        node.setParentId(parent.getId());
        node.setNodeType(seed.directory() ? ConceptNodeType.DIRECTORY : ConceptNodeType.KNOWLEDGE);
        node.setName(ConceptTreeSeedData.normalizeName(seed.name()));
        node.setSummary(seed.summary() == null ? null : seed.summary().strip());
        node.setContentMd(ConceptTreeSeedData.readLecture(seed.lecture()));
        node.setPath(parent.getPath() + parent.getId() + "/");
        node.setDepth(parent.getDepth() + 1);
        node.setSortOrder(sortOrder);
        ConceptNode saved = nodeRepository.save(node);

        int created = 1;
        int childSortOrder = SORT_STEP;
        for (ConceptTreeSeedData.NodeSeed child : seed.children()) {
            created += createSubtree(saved, child, childSortOrder);
            childSortOrder += SORT_STEP;
        }
        return created;
    }
}
