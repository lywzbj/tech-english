package com.techenglish.sync;

import com.techenglish.exam.ExamApiDtos;
import com.techenglish.identity.IdentityDtos;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Wire DTOs for the Android offline-sync module. The Android client mirrors the
 * database rows verbatim (including answer / explanation columns) so that
 * offline grading matches the server, and pulls only what the app needs:
 * concept tree, exam papers with their bank questions, word tags, and the
 * learner's own attempt history.
 */
public final class SyncDtos {

    private SyncDtos() {
    }

    /** Version snapshot the client compares against its last pull. */
    public record StatusResponse(
            Instant serverTime,
            Instant dataVersion,
            YoudaoDbInfo youdaoDb
    ) {
    }

    /** Size + mtime fingerprint of the offline dictionary file; a change means re-download. */
    public record YoudaoDbInfo(
            String version,
            long size,
            boolean available
    ) {
    }

    /** One full pull (first sync, {@code since == null}) or delta since a client timestamp. */
    public record PullResponse(
            Instant serverTime,
            boolean full,
            IdentityDtos.ProfileDto profile,
            List<ConceptNodeRow> conceptNodes,
            List<PaperRow> papers,
            List<PaperQuestionRow> paperQuestions,
            List<QuestionRow> questions,
            List<WordTagRow> wordTags,
            List<WordTagLinkRow> wordTagLinks,
            List<DictionaryWordRow> dictionaryWords,
            List<AttemptRow> attempts,
            List<AttemptQuestionRow> attemptQuestions,
            List<ReadingTagRow> readingTags,
            List<ReadingArticleRow> readingArticles,
            List<ReadingQuestionRow> readingQuestions,
            List<ReadingNoteRow> readingNotes,
            List<ReadingProgressRow> readingProgress,
            List<ReadingSessionRow> readingSessions
    ) {
    }

    /** concept_node row; {@code deleted} rides along as a tombstone. */
    public record ConceptNodeRow(
            Long id,
            Long parentId,
            String nodeType,
            String name,
            String summary,
            String contentMd,
            String path,
            int depth,
            int sortOrder,
            Instant updatedAt,
            int deleted
    ) {
    }

    /** exam_paper row (owner-scoped). */
    public record PaperRow(
            Long id,
            String name,
            String tag,
            Long conceptNodeId,
            Integer durationMinutes,
            BigDecimal totalScore,
            Instant updatedAt,
            int deleted
    ) {
    }

    /** exam_paper_question membership row. */
    public record PaperQuestionRow(
            Long id,
            Long examPaperId,
            Long questionId,
            BigDecimal score,
            Integer sortOrder,
            Instant updatedAt,
            int deleted
    ) {
    }

    /**
     * question bank row — answers and explanations included: the client grades
     * objective items locally while offline and the server re-grades on push.
     */
    public record QuestionRow(
            Long id,
            String questionKey,
            String domain,
            String type,
            String prompt,
            String optionsJson,
            String answer,
            String explanation,
            String material,
            String subQuestionsJson,
            String wordBankJson,
            Integer sortOrder,
            Instant updatedAt,
            int deleted
    ) {
    }

    /** word_tag row (global). */
    public record WordTagRow(
            Long id,
            String name,
            Instant updatedAt,
            int deleted
    ) {
    }

    /** word_tag_link row (global). */
    public record WordTagLinkRow(
            Long id,
            Long wordId,
            String wordHead,
            Long tagId,
            Instant updatedAt,
            int deleted
    ) {
    }

    /**
     * dictionary_word row（全局单词缓存）：App 查词在线查询后写入本地，再上传到这里；
     * 服务端也会把主库已有的缓存行下发给 App，实现两端单词数据互相同步。
     */
    public record DictionaryWordRow(
            Long id,
            Long entryId,
            String word,
            String wordLower,
            String dictionaryType,
            String definitionSource,
            String language,
            String direction,
            String phoneticUk,
            String phoneticUs,
            String phoneticsJson,
            String sensesJson,
            String examTypesJson,
            String wordFormsJson,
            String phrasesJson,
            String synonymsJson,
            Instant updatedAt,
            int deleted
    ) {
    }

    /** App 上传本地查询得到的单词（服务端按 word_lower + dictionary_type 去重，缺失才插入）。 */
    public record PushWordsRequest(List<DictionaryWordRow> words) {
    }

    /** inserted 为本次新插入的条数；words 为服务端现有/新插入的规范行，供 App 回写对齐。 */
    public record PushWordsResponse(int received, int inserted, List<DictionaryWordRow> words) {
    }

    /** exam_attempt row (learner's own history). */
    public record AttemptRow(
            Long id,
            Long examPaperId,
            String status,
            String mode,
            Instant startedAt,
            Instant submittedAt,
            Integer elapsedSeconds,
            int overtime,
            BigDecimal score,
            BigDecimal totalScore,
            Instant updatedAt,
            int deleted,
            PracticeProgressRow progress
    ) {
    }

    /**
     * 未提交练习的进度备份（对应 exam_attempt.progress_json）：答案（含 skipped 标记）
     * 与当前题序。只在 mode=PRACTICE 且 status=IN_PROGRESS 时下发，供 App 续做；
     * 练习提交后 progress 为空，App 收到后清掉本地练习备份。
     */
    public record PracticeProgressRow(
            List<ExamApiDtos.AnswerItem> answers,
            int lastQuestionIndex
    ) {
    }

    /** exam_attempt_question row (per-question grading record). */
    public record AttemptQuestionRow(
            Long id,
            Long attemptId,
            Long questionId,
            String questionKey,
            String answer,
            BigDecimal maxScore,
            BigDecimal score,
            Boolean correct,
            String judgedBy,
            String feedback,
            Instant updatedAt,
            int deleted
    ) {
    }

    /** App 上传练习备份：服务端复用/创建进行中的练习 attempt 并保存进度。 */
    public record PushPracticeRequest(
            Long paperId,
            List<ExamApiDtos.AnswerItem> answers,
            Integer lastQuestionIndex
    ) {
    }

    /** 练习备份写入后的服务端规范行，供 App 回写本地并标记已同步。 */
    public record PushPracticeResponse(
            Long attemptId,
            Long paperId,
            Instant updatedAt,
            PracticeProgressRow progress
    ) {
    }

    /** Push of one offline sitting: the server re-runs grading from the raw answers. */
    public record PushAttemptRequest(
            Long paperId,
            Integer elapsedSeconds,
            List<ExamApiDtos.AnswerItem> answers,
            String mode
    ) {
        public PushAttemptRequest(Long paperId, Integer elapsedSeconds,
                                  List<ExamApiDtos.AnswerItem> answers) {
            this(paperId, elapsedSeconds, answers, null);
        }
    }

    /** Echoes the head of the re-graded SubmitResponse; per-item detail arrives with the pull. */
    public record PushAttemptResponse(
            Long attemptId,
            Long paperId,
            String paperName,
            String tagLabel,
            String status,
            BigDecimal score,
            BigDecimal totalScore,
            boolean overtime,
            Integer elapsedSeconds,
            Instant submittedAt
    ) {
    }

// ---- Reading Lab sync rows ------------------------------------------------

/** reading_tag row (global document types, enabled flag included). */
public record ReadingTagRow(
        Long id,
        String name,
        String sourceType,
        int sortOrder,
        boolean enabled,
        Instant updatedAt,
        int deleted
) {
}

/** reading_article row: full Markdown body lets the app read offline. */
public record ReadingArticleRow(
        Long id,
        String title,
        String subtitle,
        String sourceType,
        Long tagId,
        String sourceUrl,
        String summary,
        String contentMd,
        int wordCount,
        String cefrLevel,
        String topicsJson,
        int estimatedMinutes,
        Instant updatedAt,
        int deleted
) {
}

/** Static reading-comprehension question; answer included for local grading. */
public record ReadingQuestionRow(
        Long id,
        Long articleId,
        String type,
        String prompt,
        String optionsJson,
        String answer,
        String explanation,
        Integer sortOrder,
        Instant updatedAt,
        int deleted
) {
}

/** reading_note row (owner-scoped); aiJson is the stored structured explanation document. */
public record ReadingNoteRow(
        Long id,
        Long articleId,
        String noteType,
        String selectedText,
        String contextText,
        String headingId,
        String headingText,
        String memo,
        String aiJson,
        String promptVersion,
        String provider,
        String model,
        Long grammarTopicId,
        Instant createdAt,
        Instant updatedAt,
        int deleted
) {
}

/** reading_progress row: last scroll percentage for one article. */
public record ReadingProgressRow(
        Long articleId,
        int scrollPercent,
        Instant updatedAt,
        int deleted
) {
}

/** reading_session row: one completed-reading record (used for read state/history). */
public record ReadingSessionRow(
        Long id,
        Long articleId,
        Instant startedAt,
        Instant finishedAt,
        int minutes,
        int questionsCorrect,
        int questionsTotal,
        Instant updatedAt,
        int deleted
) {
}

/**
 * App 上传的阅读笔记：localId 为客户本地行 id（负数为离线新建），serverId 仅在
 * 删除/更新已同步笔记时存在；deleted=1 表示删除。
 */
public record ReadingNotePushRow(
        Long localId,
        Long serverId,
        Long articleId,
        String noteType,
        String selectedText,
        String contextText,
        String headingId,
        String headingText,
        String memo,
        int deleted
) {
}

public record PushReadingNotesRequest(List<ReadingNotePushRow> notes) {
}

/** removed=true 表示该笔记在服务端已删除/不存在，客户端应删除本地行。 */
public record ReadingNotePushResult(
        Long localId,
        boolean removed,
        ReadingNoteRow note
) {
}

public record PushReadingNotesResponse(List<ReadingNotePushResult> results) {
}

public record ReadingProgressPushRow(Long articleId, Integer scrollPercent) {
}

public record PushReadingProgressRequest(List<ReadingProgressPushRow> progress) {
}

/** 服务端回写的规范进度行（仅包含成功写入的文章）。 */
public record PushReadingProgressResponse(List<ReadingProgressRow> progress) {
}

public record ReadingAnswerItem(Long questionId, String answer) {
}

public record PushReadingSessionRequest(
        Long localId,
        Long articleId,
        Integer minutes,
        List<ReadingAnswerItem> answers
) {
}

public record PushReadingSessionsRequest(List<PushReadingSessionRequest> sessions) {
}

public record PushReadingSessionResult(
        Long localId,
        ReadingSessionRow session,
        int total,
        int correct,
        double score,
        String message
) {
}

public record PushReadingSessionsResponse(List<PushReadingSessionResult> results) {
}
}
