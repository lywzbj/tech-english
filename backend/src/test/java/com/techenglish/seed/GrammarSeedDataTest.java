package com.techenglish.seed;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the four-layer syllabus: 19 topics, 4 worlds, acyclic advisory
 * prerequisites, and enough seed material for the offline experience paper.
 */
class GrammarSeedDataTest {

    private static final List<String> EXPECTED_SLUGS = List.of(
            "sentence-basics",
            "sentence-patterns",
            "subject-verb-agreement",
            "articles",
            "plural-nouns",
            "prepositions",
            "present-simple",
            "past-simple",
            "present-perfect",
            "past-perfect",
            "future-forms",
            "comparatives",
            "relative-clauses",
            "adverbial-clauses",
            "noun-clauses",
            "passive-voice",
            "non-finite",
            "modals",
            "conditionals");

    @Test
    void syllabusHasFourLayersAndNineteenTopicsInOrder() {
        List<GrammarSeedData.TopicSeed> topics = GrammarSeedData.topics();

        assertThat(topics).hasSize(19);
        assertThat(topics.stream().map(GrammarSeedData.TopicSeed::slug).toList())
                .containsExactlyElementsOf(EXPECTED_SLUGS);

        Map<String, Long> countsByWorld = topics.stream().collect(
                java.util.stream.Collectors.groupingBy(
                        GrammarSeedData.TopicSeed::world, LinkedHashMap::new,
                        java.util.stream.Collectors.counting()));
        assertThat(countsByWorld).containsExactly(
                Map.entry("第一层 · 句子地基", 12L),
                Map.entry("第二层 · 从句结构", 3L),
                Map.entry("第三层 · 非谓语与被动", 2L),
                Map.entry("第四层 · 语气与条件", 2L));

        Map<String, Integer> expectedWorldOrder = Map.of(
                "第一层 · 句子地基", 1,
                "第二层 · 从句结构", 2,
                "第三层 · 非谓语与被动", 3,
                "第四层 · 语气与条件", 4);
        assertThat(topics).allSatisfy(topic ->
                assertThat(topic.worldOrder()).isEqualTo(expectedWorldOrder.get(topic.world())));
    }

    @Test
    void prerequisitesExistAndStayAcyclic() {
        List<GrammarSeedData.TopicSeed> topics = GrammarSeedData.topics();
        Set<String> slugs = new HashSet<>();
        topics.forEach(topic -> slugs.add(topic.slug()));

        assertThat(slugs).hasSize(topics.size());
        for (GrammarSeedData.TopicSeed topic : topics) {
            assertThat(topic.prerequisites()).doesNotContain(topic.slug());
            assertThat(slugs).containsAll(topic.prerequisites());
        }

        Map<String, List<String>> graph = new HashMap<>();
        topics.forEach(topic -> graph.put(topic.slug(), topic.prerequisites()));
        Set<String> visited = new HashSet<>();
        Set<String> stack = new HashSet<>();
        for (String slug : slugs) {
            assertNoCycle(slug, graph, visited, stack);
        }
    }

    private static void assertNoCycle(String slug, Map<String, List<String>> graph,
                                      Set<String> visited, Set<String> stack) {
        if (visited.contains(slug)) {
            return;
        }
        assertThat(stack).as("cycle at %s", slug).doesNotContain(slug);
        stack.add(slug);
        for (String prerequisite : graph.getOrDefault(slug, List.of())) {
            assertNoCycle(prerequisite, graph, visited, stack);
        }
        stack.remove(slug);
        visited.add(slug);
    }

    @Test
    void everyTopicHasTutorContentAndSeedExercises() {
        for (GrammarSeedData.TopicSeed topic : GrammarSeedData.topics()) {
            assertThat(topic.title()).isNotBlank();
            assertThat(topic.summary()).isNotBlank();
            assertThat(topic.cefrLevel()).isIn("A1", "A2", "B1", "B2");
            assertThat(topic.concept()).isNotBlank();
            assertThat(topic.howTo()).isNotBlank();
            assertThat(topic.mistake()).isNotBlank();
            assertThat(topic.examples()).hasSizeGreaterThanOrEqualTo(3);
            assertThat(topic.exercises()).hasSize(3);

            for (var exercise : topic.exercises()) {
                assertThat(exercise.type()).isEqualTo("MCQ");
                assertThat(exercise.prompt()).isNotBlank();
                assertThat(exercise.options()).hasSize(3);
                assertThat(exercise.options()).contains(exercise.answer());
                assertThat(exercise.explanation()).isNotBlank();
                assertThat(new ArrayList<>(exercise.options())).doesNotHaveDuplicates();
            }
        }
    }
}
