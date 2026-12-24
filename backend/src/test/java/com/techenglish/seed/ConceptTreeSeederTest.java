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
        assertThat(countNodes(stages)).isEqualTo(211);
        assertThat(stages).allSatisfy(stage -> assertThat(stage.directory()).isTrue());
    }

    @Test
    void juniorLecturesCarrySummaryFullLectureAndChapterChildren() {
        List<ConceptTreeSeedData.NodeSeed> stages = ConceptTreeSeedData.stages(objectMapper);
        ConceptTreeSeedData.NodeSeed junior = stages.stream()
                .filter(stage -> "初中语法".equals(stage.name()))
                .findFirst()
                .orElseThrow();
        ConceptTreeSeedData.NodeSeed wordFormation = junior.children().stream()
                .filter(category -> "词法基础".equals(category.name()))
                .findFirst()
                .orElseThrow();

        assertThat(wordFormation.children()).hasSize(13);
        List<ConceptTreeSeedData.NodeSeed> lectureTopics = wordFormation.children().stream()
                .filter(node -> node.lecture() != null)
                .toList();
        assertThat(lectureTopics).hasSize(12).allSatisfy(knowledge -> {
            assertThat(knowledge.directory()).isFalse();
            assertThat(knowledge.summary()).isNotBlank();
            assertThat(knowledge.lecture()).isNotBlank();
            String lecture = ConceptTreeSeedData.readLecture(knowledge.lecture());
            assertThat(lecture).contains("## 学习目标");
            assertThat(lecture.lines().filter(line -> line.startsWith("## ")).count())
                    .isGreaterThanOrEqualTo(6);
            assertThat(knowledge.children()).isNotEmpty().allSatisfy(chapter -> {
                assertThat(chapter.directory()).isFalse();
                assertThat(chapter.summary()).isNotBlank();
            });
            assertThat(knowledge.children().stream().filter(chapter -> chapter.lecture() != null).toList())
                    .isNotEmpty().allSatisfy(chapter -> {
                        String chapterLecture = ConceptTreeSeedData.readLecture(chapter.lecture());
                        assertThat(chapterLecture).isNotBlank().doesNotContain("## 学习目标");
                    });
        });
        ConceptTreeSeedData.NodeSeed interrogatives =
                child(wordFormation, "代词：疑问代词与疑问副词");
        assertThat(interrogatives.summary()).isNotBlank();
        assertThat(interrogatives.lecture()).isNull();

        ConceptTreeSeedData.NodeSeed nouns =
                child(wordFormation, "名词：可数性、复数与所有格");
        ConceptTreeSeedData.NodeSeed nounModifiers =
                child(nouns, "可数名词与不可数名词的修饰语");
        assertThat(nounModifiers.summary()).isNotBlank();
        assertThat(nounModifiers.lecture()).isNotBlank();
        assertThat(ConceptTreeSeedData.readLecture(nounModifiers.lecture()))
                .contains("## 1. 先看名词类型，再选修饰语", "many", "much", "a little");

        ConceptTreeSeedData.NodeSeed modalVerbs =
                child(wordFormation, "情态动词：can/may/must/should");
        ConceptTreeSeedData.NodeSeed canCould = child(modalVerbs, "can 与 could");
        assertThat(canCould.summary()).isNotBlank();
        assertThat(canCould.lecture()).isNotBlank();
        assertThat(ConceptTreeSeedData.readLecture(canCould.lecture()))
                .contains("was/were able to", "理论上的可能", "答语用 **can**", "给予许可常用 **can**");

        ConceptTreeSeedData.NodeSeed mayMight = child(modalVerbs, "may 与 might");
        assertThat(mayMight.summary()).isNotBlank();
        assertThat(mayMight.lecture()).isNotBlank();
        assertThat(ConceptTreeSeedData.readLecture(mayMight.lecture()))
                .contains("不表示过去时", "否定回答用 **mustn't**", "疑问句用 can / could",
                        "may not（可能不）", "may/might have done", "may/might as well",
                        "maybe（副词）", "may be（情态动词 + be）");
    }

    @Test
    void juniorSupplementaryPointsAreNestedUnderExpectedParents() {
        List<ConceptTreeSeedData.NodeSeed> stages = ConceptTreeSeedData.stages(objectMapper);
        ConceptTreeSeedData.NodeSeed junior = stages.stream()
                .filter(stage -> "初中语法".equals(stage.name()))
                .findFirst()
                .orElseThrow();
        ConceptTreeSeedData.NodeSeed wordFormation = child(junior, "词法基础");

        assertThat(child(wordFormation, "代词：疑问代词与疑问副词").directory()).isFalse();
        assertThat(child(wordFormation, "动词分类：系动词、助动词与实义动词").children())
                .extracting(ConceptTreeSeedData.NodeSeed::name)
                .contains("动词的基本形式与不规则动词", "短语动词",
                        "及物/不及物、双宾语与宾补", "感官动词与使役动词");

        assertThat(child(junior, "时态与语态").children())
                .extracting(ConceptTreeSeedData.NodeSeed::name)
                .contains("时态综合与时间状语", "被动语态：常见时态与情态动词");

        ConceptTreeSeedData.NodeSeed sentences = child(junior, "句子与从句");
        ConceptTreeSeedData.NodeSeed objectClause = child(sentences, "宾语从句");
        assertThat(objectClause.directory()).isFalse();
        assertThat(objectClause.children())
                .extracting(ConceptTreeSeedData.NodeSeed::name)
                .containsExactly("连接词、语序、时态");
        assertThat(child(sentences, "定语从句入门").children())
                .extracting(ConceptTreeSeedData.NodeSeed::name)
                .containsExactly("关系代词");
        assertThat(child(sentences, "状语从句：时间、条件与原因").children())
                .extracting(ConceptTreeSeedData.NodeSeed::name)
                .containsExactly("结果、目的、让步、比较/方式状语从句");
        assertThat(sentences.children())
                .extracting(ConceptTreeSeedData.NodeSeed::name)
                .contains("特殊疑问句与选择疑问句", "反意疑问句", "直接引语与间接引语",
                        "it 的用法", "主谓一致：语法一致、意义一致、就近一致");

        assertThat(child(junior, "非谓语与特殊结构").children())
                .extracting(ConceptTreeSeedData.NodeSeed::name)
                .contains("现在分词/过去分词初步", "不定式与动名词作宾语辨析",
                        "used to / be used to",
                        "too...to / enough to / so...that / such...that",
                        "prefer / would rather");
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
        assertThat(nouns.getNodeType()).isEqualTo(ConceptNodeType.KNOWLEDGE);
        assertThat(nouns.getSummary()).isNotBlank();
        assertThat(nouns.getContentMd()).startsWith("名词是英语里");

        ConceptNode wordFormation = byName(saved, "词法基础");
        ConceptNode firstChapter = byName(saved, "先给名词分个类");
        assertThat(firstChapter.getNodeType()).isEqualTo(ConceptNodeType.KNOWLEDGE);
        assertThat(firstChapter.getParentId()).isEqualTo(nouns.getId());
        assertThat(firstChapter.getPath())
                .isEqualTo("/1/" + stage.getId() + "/" + wordFormation.getId() + "/" + nouns.getId() + "/");
        assertThat(firstChapter.getDepth()).isEqualTo(4);
        assertThat(firstChapter.getSortOrder()).isEqualTo(10);
        assertThat(firstChapter.getSummary()).isNotBlank();
        assertThat(firstChapter.getContentMd()).startsWith("名词表示人");

        ConceptNode nounModifiers = byName(saved, "可数名词与不可数名词的修饰语");
        assertThat(nounModifiers.getNodeType()).isEqualTo(ConceptNodeType.KNOWLEDGE);
        assertThat(nounModifiers.getParentId()).isEqualTo(nouns.getId());
        assertThat(nounModifiers.getPath())
                .isEqualTo("/1/" + stage.getId() + "/" + wordFormation.getId() + "/" + nouns.getId() + "/");
        assertThat(nounModifiers.getDepth()).isEqualTo(4);
        assertThat(nounModifiers.getSortOrder()).isEqualTo(50);
        assertThat(nounModifiers.getSummary()).isNotBlank();
        assertThat(nounModifiers.getContentMd()).startsWith("## 1. 先看名词类型");

        ConceptNode sentenceCategory = byName(saved, "句子与从句");
        ConceptNode objectClause = byName(saved, "宾语从句");
        assertThat(objectClause.getNodeType()).isEqualTo(ConceptNodeType.KNOWLEDGE);
        assertThat(objectClause.getSummary()).isNotBlank();
        ConceptNode objectClausePoint = byName(saved, "连接词、语序、时态");
        assertThat(objectClausePoint.getNodeType()).isEqualTo(ConceptNodeType.KNOWLEDGE);
        assertThat(objectClausePoint.getParentId()).isEqualTo(objectClause.getId());
        assertThat(objectClausePoint.getPath())
                .isEqualTo("/1/" + stage.getId() + "/" + sentenceCategory.getId() + "/"
                        + objectClause.getId() + "/");
        assertThat(objectClausePoint.getDepth()).isEqualTo(4);
        assertThat(objectClausePoint.getSortOrder()).isEqualTo(10);
        assertThat(objectClausePoint.getContentMd()).isNull();
    }

    @Test
    void doesNotTouchAnAlreadyPopulatedTree() {
        when(nodeRepository.findFirstByNodeType(ConceptNodeType.ROOT))
                .thenReturn(Optional.of(root()));
        when(nodeRepository.countByParentId(ROOT_ID)).thenReturn(1L);

        seeder.run(new DefaultApplicationArguments(new String[0]));

        verify(nodeRepository, never()).save(any(ConceptNode.class));
    }

    private ConceptTreeSeedData.NodeSeed child(ConceptTreeSeedData.NodeSeed parent, String name) {
        return parent.children().stream()
                .filter(node -> name.equals(node.name()))
                .findFirst()
                .orElseThrow();
    }

    private ConceptNode byName(List<ConceptNode> nodes, String name) {
        return nodes.stream()
                .filter(node -> name.equals(node.getName()))
                .findFirst()
                .orElseThrow();
    }
}
