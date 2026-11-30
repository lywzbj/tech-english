package com.techenglish.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.techenglish.plan.LearningEventService;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionAttemptRepository;
import com.techenglish.question.QuestionRepository;
import com.techenglish.vector.ArticleDeletedEvent;
import com.techenglish.vector.ArticleImportedEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Article management contract: editing recomputes word count / summary and only
 * re-triggers vector indexing when the body actually changed; deleting soft-deletes
 * the article plus its dedicated reading questions and publishes the cleanup event.
 */
class ReadingServiceTest {

    private static final long USER_ID = 1L;
    private static final long ARTICLE_ID = 7L;
    private static final String OLD_BODY = """
            The old reading passage talks about how cities plan green corridors for \
            birds and pollinators, and why small patches of habitat still matter.""";
    private static final String NEW_BODY = """
            A rewritten passage now explains urban heat islands, the cooling effect of \
            tree canopies, and how engineers model street-level airflow to place them.""";

    private final ReadingDtos.UpdateArticleRequest updateRequest =
            new ReadingDtos.UpdateArticleRequest("New title", "New subtitle", NEW_BODY, null, null);

    private final ReadingArticleRepository articleRepository = mock(ReadingArticleRepository.class);
    private final ReadingTagRepository tagRepository = mock(ReadingTagRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final QuestionAttemptRepository attemptRepository = mock(QuestionAttemptRepository.class);
    private final ReadingSessionRepository sessionRepository = mock(ReadingSessionRepository.class);
    private final ReadingProgressRepository progressRepository = mock(ReadingProgressRepository.class);
    private final UrlArticleImporter urlArticleImporter = mock(UrlArticleImporter.class);
    private final LearningEventService learningEventService = mock(LearningEventService.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final ReadingService service = new ReadingService(articleRepository, tagRepository,
            questionRepository, attemptRepository, sessionRepository, progressRepository,
            urlArticleImporter, learningEventService, eventPublisher, objectMapper);

    private ReadingArticle storedArticle(String normalizedContent) {
        ReadingArticle article = new ReadingArticle();
        article.setId(ARTICLE_ID);
        article.setTitle("Old title");
        article.setSubtitle("Old subtitle");
        article.setSourceType(ReadingSourceType.CUSTOM);
        article.setContentMd(normalizedContent);
        article.setSummary("old summary");
        article.setWordCount(42);
        article.setCefrLevel("CUSTOM");
        article.setTopicsJson("[]");
        article.setEstimatedMinutes(1);
        return article;
    }

    /** detail() is called at the end of updateArticle; keep every read it performs stubbed. */
    private void stubDetailReads(ReadingArticle article) {
        when(articleRepository.findById(ARTICLE_ID)).thenReturn(Optional.of(article));
        when(sessionRepository.existsByUserIdAndArticleId(USER_ID, ARTICLE_ID)).thenReturn(false);
        when(progressRepository.findByUserIdAndArticleId(USER_ID, ARTICLE_ID)).thenReturn(Optional.empty());
        when(questionRepository.findByDomainAndArticleIdAndDeletedOrderBySortOrderAsc(
                Question.DOMAIN_READING, ARTICLE_ID, 0)).thenReturn(List.of());
    }

    @Test
    void updateWithChangedBodyRecomputesMetadataAndReindexes() {
        stubDetailReads(storedArticle(MarkdownNormalizer.normalize(OLD_BODY)));

        service.updateArticle(USER_ID, ARTICLE_ID, updateRequest);

        ArgumentCaptor<ReadingArticle> saved = ArgumentCaptor.forClass(ReadingArticle.class);
        verify(articleRepository).save(saved.capture());
        ReadingArticle article = saved.getValue();
        String expectedContent = MarkdownNormalizer.normalize(NEW_BODY);
        assertThat(article.getContentMd()).isEqualTo(expectedContent);
        assertThat(article.getTitle()).isEqualTo("New title");
        assertThat(article.getSummary()).isNotBlank().isNotEqualTo("old summary")
                .startsWith("A rewritten passage");
        assertThat(article.getWordCount()).isGreaterThan(0);
        assertThat(article.getWordCount()).isNotEqualTo(42);
        assertThat(article.getEstimatedMinutes()).isGreaterThanOrEqualTo(1);
        verify(eventPublisher).publishEvent(new ArticleImportedEvent(ARTICLE_ID));
    }

    @Test
    void updateWithoutBodyChangeKeepsIndexingQuiet() {
        String unchanged = MarkdownNormalizer.normalize(OLD_BODY);
        stubDetailReads(storedArticle(unchanged));

        service.updateArticle(USER_ID, ARTICLE_ID, new ReadingDtos.UpdateArticleRequest(
                "Metadata only", "", OLD_BODY, "https://example.com", null));

        ArgumentCaptor<ReadingArticle> saved = ArgumentCaptor.forClass(ReadingArticle.class);
        verify(articleRepository).save(saved.capture());
        assertThat(saved.getValue().getContentMd()).isEqualTo(unchanged);
        assertThat(saved.getValue().getSummary()).isEqualTo("old summary");
        verify(eventPublisher, never()).publishEvent(any(Object.class));
        verify(eventPublisher, never()).publishEvent(any(ArticleImportedEvent.class));
    }

    @Test
    void updateRejectsTooShortBody() {
        when(articleRepository.findById(ARTICLE_ID))
                .thenReturn(Optional.of(storedArticle(MarkdownNormalizer.normalize(OLD_BODY))));

        ApiException error = catchThrowableOfType(ApiException.class, () -> service.updateArticle(
                USER_ID, ARTICLE_ID,
                new ReadingDtos.UpdateArticleRequest("T", null, "way too short", null, null)));

        assertThat(error.getCode()).isEqualTo("CONTENT_TOO_SHORT");
        verify(articleRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(ArticleImportedEvent.class));
    }

    @Test
    void deleteSoftDeletesArticleAndItsQuestionsAndPublishesCleanup() {
        ReadingArticle article = storedArticle(MarkdownNormalizer.normalize(OLD_BODY));
        when(articleRepository.findById(ARTICLE_ID)).thenReturn(Optional.of(article));
        Question staticQuestion = new Question();
        staticQuestion.setId(900L);
        Question quizQuestion = new Question();
        quizQuestion.setId(901L);
        when(questionRepository.findByDomainAndArticleIdAndDeletedOrderBySortOrderAsc(
                Question.DOMAIN_READING, ARTICLE_ID, 0)).thenReturn(List.of(staticQuestion, quizQuestion));

        service.deleteArticle(ARTICLE_ID);

        assertThat(staticQuestion.getDeleted()).isEqualTo(1);
        assertThat(quizQuestion.getDeleted()).isEqualTo(1);
        verify(questionRepository).saveAll(List.of(staticQuestion, quizQuestion));
        verify(articleRepository).delete(article);
        verify(eventPublisher).publishEvent(new ArticleDeletedEvent(ARTICLE_ID));
    }
}
