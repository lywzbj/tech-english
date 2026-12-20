package com.techenglish.sync;

import com.techenglish.identity.AuthService;
import com.techenglish.identity.IdentityDtos;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ReadingSyncIntegrationTest {

    @Autowired
    private SyncService syncService;

    @Autowired
    private AuthService authService;

    @Test
    void contentPullReadsSeededReadingArticlesTagsAndQuestionsFromSqlite() {
        SyncDtos.PullResponse content = syncService.content(null);

        assertThat(content.readingTags()).isNotEmpty();
        assertThat(content.readingArticles()).hasSizeGreaterThanOrEqualTo(4);
        assertThat(content.readingArticles()).allSatisfy(article -> {
            assertThat(article.title()).isNotBlank();
            assertThat(article.contentMd()).isNotBlank();
        });
        assertThat(content.readingQuestions()).isNotEmpty();
        assertThat(content.readingQuestions()).allSatisfy(q -> {
            assertThat(q.articleId()).isNotNull();
            assertThat(q.answer()).isNotBlank();
        });
        assertThat(content.readingNotes()).isEmpty();
    }

    @Test
    void personalReadingDataSyncsBothWaysThroughSqlite() {
        IdentityDtos.AuthResponse auth = authService.register(
                new IdentityDtos.SetupRequest("reading-sync-it@test.dev", "password123", "Reader"),
                new MockHttpServletResponse());
        long userId = auth.user().id();

        SyncDtos.PullResponse content = syncService.content(null);
        SyncDtos.ReadingArticleRow article = content.readingArticles().stream()
                .filter(row -> row.deleted() == 0).findFirst().orElseThrow();
        SyncDtos.ReadingQuestionRow question = content.readingQuestions().stream()
                .filter(row -> row.deleted() == 0 && row.articleId().equals(article.id()))
                .findFirst().orElseThrow();

        // Note create + pull
        SyncDtos.PushReadingNotesResponse saved = syncService.pushReadingNotes(userId,
                new SyncDtos.PushReadingNotesRequest(List.of(new SyncDtos.ReadingNotePushRow(
                        -101L, null, article.id(), "SENTENCE", "A test sentence.", null,
                        null, null, "memo", 0))));
        SyncDtos.ReadingNoteRow note = saved.results().get(0).note();
        assertThat(note.id()).isPositive();
        assertThat(saved.results().get(0).localId()).isEqualTo(-101L);

        SyncDtos.PullResponse afterNote = syncService.pull(userId, null);
        assertThat(afterNote.readingNotes()).singleElement()
                .satisfies(row -> {
                    assertThat(row.id()).isEqualTo(note.id());
                    assertThat(row.selectedText()).isEqualTo("A test sentence.");
                    assertThat(row.memo()).isEqualTo("memo");
                });

        // Progress push + pull
        SyncDtos.PushReadingProgressResponse progress = syncService.pushReadingProgress(userId,
                new SyncDtos.PushReadingProgressRequest(List.of(
                        new SyncDtos.ReadingProgressPushRow(article.id(), 66))));
        assertThat(progress.progress()).singleElement()
                .satisfies(row -> assertThat(row.scrollPercent()).isEqualTo(66));
        assertThat(syncService.pull(userId, null).readingProgress()).singleElement()
                .satisfies(row -> assertThat(row.scrollPercent()).isEqualTo(66));

        // Completion push + pull
        SyncDtos.PushReadingSessionsResponse sessions = syncService.pushReadingSessions(userId,
                new SyncDtos.PushReadingSessionsRequest(List.of(
                        new SyncDtos.PushReadingSessionRequest(-201L, article.id(), 7,
                                List.of(new SyncDtos.ReadingAnswerItem(question.id(), question.answer()))))));
        SyncDtos.PushReadingSessionResult completed = sessions.results().get(0);
        assertThat(completed.localId()).isEqualTo(-201L);
        assertThat(completed.session().id()).isPositive();
        assertThat(completed.total()).isEqualTo((int) content.readingQuestions().stream()
                .filter(row -> row.deleted() == 0 && row.articleId().equals(article.id())).count());
        assertThat(completed.correct()).isGreaterThanOrEqualTo(1);
        SyncDtos.PullResponse afterComplete = syncService.pull(userId, null);
        assertThat(afterComplete.readingSessions()).singleElement()
                .satisfies(row -> assertThat(row.id()).isEqualTo(completed.session().id()));
        assertThat(afterComplete.readingProgress()).singleElement()
                .satisfies(row -> assertThat(row.scrollPercent()).isZero());

        // Note delete tombstone
        SyncDtos.PushReadingNotesResponse deleted = syncService.pushReadingNotes(userId,
                new SyncDtos.PushReadingNotesRequest(List.of(new SyncDtos.ReadingNotePushRow(
                        note.id(), note.id(), article.id(), "SENTENCE", "A test sentence.",
                        null, null, null, null, 1))));
        assertThat(deleted.results().get(0).removed()).isTrue();
        assertThat(syncService.pull(userId, null).readingNotes())
                .anyMatch(row -> row.id().equals(note.id()) && row.deleted() == 1);
    }
}
