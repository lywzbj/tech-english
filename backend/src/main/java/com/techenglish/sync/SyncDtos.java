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
            List<AttemptQuestionRow> attemptQuestions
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
            Instant startedAt,
            Instant submittedAt,
            Integer elapsedSeconds,
            int overtime,
            BigDecimal score,
            BigDecimal totalScore,
            Instant updatedAt,
            int deleted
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

    /** Push of one offline sitting: the server re-runs grading from the raw answers. */
    public record PushAttemptRequest(
            Long paperId,
            Integer elapsedSeconds,
            List<ExamApiDtos.AnswerItem> answers
    ) {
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
}
