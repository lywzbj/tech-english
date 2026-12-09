package com.techenglish.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConceptTreeSeederTest {

    private static final long ROOT_ID = 1L;

    private final ConceptNodeRepository nodeRepository = mock(ConceptNodeRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ConceptTreeSeeder seeder = new ConceptTreeSeeder(nodeRepository, objectMapper);

    private ConceptNode root() {
        ConceptNode root = new ConceptNode();
        root.setId(ROOT_ID);
        root.setNodeType(ConceptNodeType.ROOT);
        root.setName("根目录");
        root.setPath("/");
        root.setDepth(0);
        root.setSortOrder(0);
        return root;
    }

    private int countNodes(List<ConceptTreeSeedData.NodeSeed> nodes) {
        return nodes.stream().mapToInt(node -> 1 + countNodes(node.children())).sum();
    }

    @Test
    void seedFileKeepsTheFiveExamStages() {
        List<ConceptTreeSeedData.NodeSeed> stages = ConceptTreeSeedData.stages(objectMapper);

        assertThat(stages).extracting(ConceptTreeSeedData.NodeSeed::name)
                .containsExactly("初中语法", "高中语法", "英语四级", "英语六级", "雅思 7 分");
        assertThat(countNodes(stages)).isEqualTo(126);
        assertThat(stages).allSatisfy(stage -> assertThat(stage.directory()).isTrue());
    }

    @Test
    void wordFormationLeavesCarrySummaryAndLectures() {
        List<ConceptTreeSeedData.NodeSeed> stages = ConceptTreeSeedData.stages(objectMapper);
        ConceptTreeSeedData.NodeSeed junior = stages.stream()
                .filter(stage -> "初中语法".equals(stage.name()))
                .findFirst()
                .orElseThrow();
        ConceptTreeSeedData.NodeSeed wordFormation = junior.children().stream()
                .filter(category -> "词法基础".equals(category.name()))
                .findFirst()
                .orElseThrow();

        assertThat(wordFormation.children()).hasSize(12).allSatisfy(leaf -> {
            assertThat(leaf.directory()).isFalse();
            assertThat(leaf.summary()).isNotBlank();
            assertThat(leaf.lecture()).isNotBlank();
            String lecture = ConceptTreeSeedData.readLecture(leaf.lecture());
            assertThat(lecture).contains("## 学习目标");
            assertThat(lecture.lines().filter(line -> line.startsWith("## ")).count())
                    .isGreaterThanOrEqualTo(6);
        });
    }

    @Test
    void seedsWholeSkeletonWithPathsDepthsAndNoLectureWhenRootIsEmpty() {
        when(nodeRepository.findFirstByNodeType(ConceptNodeType.ROOT))
                .thenReturn(Optional.of(root()));
        when(nodeRepository.countByParentId(ROOT_ID)).thenReturn(0L);
        AtomicLong nextId = new AtomicLong(100);
        when(nodeRepository.save(any(ConceptNode.class))).thenAnswer(invocation -> {
            ConceptNode saved = invocation.getArgument(0);
            saved.setId(nextId.incrementAndGet());
            return saved;
        });

        seeder.run(new DefaultApplicationArguments(new String[0]));

        int expected = countNodes(ConceptTreeSeedData.stages(objectMapper));
        ArgumentCaptor<ConceptNode> captor = ArgumentCaptor.forClass(ConceptNode.class);
        verify(nodeRepository, times(expected)).save(captor.capture());
        List<ConceptNode> saved = captor.getAllValues();

        ConceptNode stage = byName(saved, "初中语法");
        assertThat(stage.getNodeType()).isEqualTo(ConceptNodeType.DIRECTORY);
        assertThat(stage.getParentId()).isEqualTo(ROOT_ID);
        assertThat(stage.getPath()).isEqualTo("/1/");
        assertThat(stage.getDepth()).isEqualTo(1);
        assertThat(stage.getSortOrder()).isEqualTo(10);

        ConceptNode category = byName(saved, "时态与语态");
        assertThat(category.getNodeType()).isEqualTo(ConceptNodeType.DIRECTORY);
        assertThat(category.getParentId()).isEqualTo(stage.getId());
        assertThat(category.getPath()).isEqualTo("/1/" + stage.getId() + "/");
        assertThat(category.getDepth()).isEqualTo(2);

        ConceptNode leaf = byName(saved, "一般现在时");
        assertThat(leaf.getNodeType()).isEqualTo(ConceptNodeType.KNOWLEDGE);
        assertThat(leaf.getParentId()).isEqualTo(category.getId());
        assertThat(leaf.getPath()).isEqualTo("/1/" + stage.getId() + "/" + category.getId() + "/");
        assertThat(leaf.getDepth()).isEqualTo(3);
        assertThat(leaf.getContentMd()).isNull();
        assertThat(leaf.getSummary()).isNull();

        ConceptNode nouns = byName(saved, "名词：可数性、复数与所有格");
        assertThat(nouns.getSummary()).isNotBlank();
        assertThat(nouns.getContentMd()).startsWith("名词是英语里");
    }

    @Test
    void doesNotTouchAnAlreadyPopulatedTree() {
        when(nodeRepository.findFirstByNodeType(ConceptNodeType.ROOT))
                .thenReturn(Optional.of(root()));
        when(nodeRepository.countByParentId(ROOT_ID)).thenReturn(1L);

        seeder.run(new DefaultApplicationArguments(new String[0]));

        verify(nodeRepository, never()).save(any(ConceptNode.class));
    }

    private ConceptNode byName(List<ConceptNode> nodes, String name) {
        return nodes.stream()
                .filter(node -> name.equals(node.getName()))
                .findFirst()
                .orElseThrow();
    }
}
