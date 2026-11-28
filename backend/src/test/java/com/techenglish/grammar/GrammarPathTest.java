package com.techenglish.grammar;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiGateway;
import com.techenglish.identity.LearnerProfileRepository;
import com.techenglish.paper.PaperItemRepository;
import com.techenglish.paper.PaperRepository;
import com.techenglish.question.QuestionAttemptRepository;
import com.techenglish.question.QuestionRepository;
import com.techenglish.reading.ReadingTagRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GrammarPathTest {

    private static final long USER = 1L;

    private final GrammarTopicRepository topicRepository = mock(GrammarTopicRepository.class);
    private final GrammarTopicEdgeRepository edgeRepository = mock(GrammarTopicEdgeRepository.class);
    private final GrammarProgressRepository progressRepository = mock(GrammarProgressRepository.class);

    private final GrammarService service = new GrammarService(
            topicRepository,
            edgeRepository,
            mock(GrammarLessonRepository.class),
            progressRepository,
            mock(QuestionAttemptRepository.class),
            mock(QuestionRepository.class),
            mock(PaperRepository.class),
            mock(PaperItemRepository.class),
            mock(ReadingTagRepository.class),
            mock(LearnerProfileRepository.class),
            mock(AiGateway.class),
            new ObjectMapper(),
            mock(TransactionTemplate.class));

    @Test
    void prerequisitesAreAdvisoryByDefault() {
        GrammarTopic basics = topic(1L, "sentence-basics", "第一层 · 句子地基", 1, 1);
        GrammarTopic patterns = topic(2L, "sentence-patterns", "第一层 · 句子地基", 1, 2);
        stubPath(basics, patterns, edge(patterns, basics));

        GrammarDtos.TopicDto patternsDto = topicBySlug("sentence-patterns");

        assertThat(patternsDto.status()).isEqualTo(GrammarStatus.AVAILABLE.name());
        assertThat(patternsDto.locked()).isFalse();
        assertThat(patternsDto.prerequisites()).containsExactly("sentence-basics");
    }

    @Test
    void strictModeStillLocksUnmetPrerequisites() {
        ReflectionTestUtils.setField(service, "enforcePrerequisites", true);

        GrammarTopic basics = topic(1L, "sentence-basics", "第一层 · 句子地基", 1, 1);
        GrammarTopic patterns = topic(2L, "sentence-patterns", "第一层 · 句子地基", 1, 2);
        stubPath(basics, patterns, edge(patterns, basics));

        GrammarDtos.TopicDto patternsDto = topicBySlug("sentence-patterns");

        assertThat(patternsDto.status()).isEqualTo(GrammarStatus.LOCKED.name());
        assertThat(patternsDto.locked()).isTrue();
    }

    @Test
    void strictModeUnlocksOnceThePrerequisiteIsMastered() {
        ReflectionTestUtils.setField(service, "enforcePrerequisites", true);

        GrammarTopic basics = topic(1L, "sentence-basics", "第一层 · 句子地基", 1, 1);
        GrammarTopic patterns = topic(2L, "sentence-patterns", "第一层 · 句子地基", 1, 2);
        stubPath(basics, patterns, edge(patterns, basics));
        GrammarProgress mastered = new GrammarProgress();
        mastered.setUserId(USER);
        mastered.setTopicId(basics.getId());
        mastered.setStatus(GrammarStatus.MASTERED);
        when(progressRepository.findByUserId(USER)).thenReturn(List.of(mastered));

        GrammarDtos.TopicDto patternsDto = topicBySlug("sentence-patterns");

        assertThat(patternsDto.status()).isEqualTo(GrammarStatus.AVAILABLE.name());
        assertThat(patternsDto.locked()).isFalse();
    }

    private void stubPath(GrammarTopic first, GrammarTopic second, GrammarTopicEdge edge) {
        when(topicRepository.findByPublishedTrueOrderByWorldOrderAscSortOrderAsc())
                .thenReturn(List.of(first, second));
        when(progressRepository.findByUserId(USER)).thenReturn(List.of());
        when(edgeRepository.findByDeleted(0)).thenReturn(List.of(edge));
    }

    private GrammarDtos.TopicDto topicBySlug(String slug) {
        return service.path(USER).worlds().stream()
                .flatMap(world -> world.topics().stream())
                .filter(topic -> topic.slug().equals(slug))
                .findFirst()
                .orElseThrow();
    }

    private static GrammarTopic topic(long id, String slug, String world, int worldOrder, int sortOrder) {
        GrammarTopic topic = new GrammarTopic();
        topic.setId(id);
        topic.setSlug(slug);
        topic.setTitle(slug);
        topic.setWorld(world);
        topic.setWorldOrder(worldOrder);
        topic.setSortOrder(sortOrder);
        topic.setCefrLevel("A2");
        topic.setSummary(slug);
        topic.setPublished(true);
        return topic;
    }

    private static GrammarTopicEdge edge(GrammarTopic up, GrammarTopic down) {
        return GrammarTopicEdge.prerequisite(up.getId(), down.getId());
    }
}
