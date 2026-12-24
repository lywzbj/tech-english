package com.techenglish.sync;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.dictionary.DictionaryProperties;
import com.techenglish.dictionary.DictionaryType;
import com.techenglish.dictionary.DictionaryWord;
import com.techenglish.dictionary.DictionaryWordRepository;
import com.techenglish.dictionary.WordTag;
import com.techenglish.dictionary.YoudaoOnlineDictionaryProvider;
import com.techenglish.dictionary.WordTagLink;
import com.techenglish.dictionary.WordTagLinkRepository;
import com.techenglish.dictionary.WordTagRepository;
import com.techenglish.exam.ExamApiDtos;
import com.techenglish.exam.ExamAttempt;
import com.techenglish.exam.ExamAttemptQuestion;
import com.techenglish.exam.ExamAttemptQuestionRepository;
import com.techenglish.exam.ExamAttemptRepository;
import com.techenglish.exam.ExamGradingService;
import com.techenglish.exam.ExamPaper;
import com.techenglish.exam.ExamPaperQuestion;
import com.techenglish.exam.ExamPaperQuestionRepository;
import com.techenglish.exam.ExamPaperRepository;
import com.techenglish.exam.ExamPaperService;
import com.techenglish.identity.AuthService;
import com.techenglish.identity.IdentityDtos;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionRepository;
import com.techenglish.reading.ReadingArticle;
import com.techenglish.reading.ReadingArticleRepository;
import com.techenglish.reading.ReadingDtos;
import com.techenglish.reading.ReadingNote;
import com.techenglish.reading.ReadingNoteRepository;
import com.techenglish.reading.ReadingNoteType;
import com.techenglish.reading.ReadingProgress;
import com.techenglish.reading.ReadingProgressRepository;
import com.techenglish.reading.ReadingService;
import com.techenglish.reading.ReadingSession;
import com.techenglish.reading.ReadingSessionRepository;
import com.techenglish.reading.ReadingTag;
import com.techenglish.reading.ReadingTagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Offline-sync assembly for the Android client: a full or delta pull of every
 * row the app mirrors, plus re-grading of offline sittings pushed from the
 * phone. Pull scopes mirror ownership rules — concept tree and word tags are
 * global, papers / questions / attempts are the learner's own.
 */
@Service
@RequiredArgsConstructor
public class SyncService {

    private static final int MAX_ELAPSED_SECONDS = 30 * 24 * 3600;
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00a0\\u200b]+");
    private static final int MAX_WORD_CHARS = 120;

    private final ConceptNodeRepository conceptNodeRepository;
    private final ExamPaperRepository paperRepository;
    private final ExamPaperQuestionRepository paperQuestionRepository;
    private final QuestionRepository questionRepository;
    private final ExamAttemptRepository attemptRepository;
    private final ExamAttemptQuestionRepository attemptQuestionRepository;
    private final WordTagRepository wordTagRepository;
    private final WordTagLinkRepository wordTagLinkRepository;
    private final DictionaryWordRepository dictionaryWordRepository;
    private final ExamGradingService gradingService;
    private final ExamPaperService paperService;
    private final AuthService authService;
    private final DictionaryProperties dictionaryProperties;
    private final ObjectMapper objectMapper;
    private final ReadingTagRepository readingTagRepository;
    private final ReadingArticleRepository readingArticleRepository;
    private final ReadingNoteRepository readingNoteRepository;
    private final ReadingProgressRepository readingProgressRepository;
    private final ReadingSessionRepository readingSessionRepository;
    private final ReadingService readingService;

    public SyncDtos.StatusResponse status() {
        return new SyncDtos.StatusResponse(Instant.now(), dataVersion(), youdaoDbInfo());
    }

    /**
     * Public content pull used before login: the global concept tree, every
     * exam paper with its bank questions, and the global word tags. Profile and
     * attempt history stay empty — those require an authenticated pull.
     * Soft-deleted papers/links/questions ride along as tombstones so the
     * client can drop rows that disappeared.
     */
    @Transactional(readOnly = true)
    public SyncDtos.PullResponse content(Instant since) {
        Instant serverTime = Instant.now();

        List<SyncDtos.ConceptNodeRow> conceptNodes = conceptNodeRepository
                .findAllByOrderByPathAscSortOrderAscIdAsc().stream()
                .filter(row -> changed(row.getUpdatedAt(), row.getDeleted(), since))
                .map(SyncService::toConceptRow).toList();

        List<ExamPaper> papers = paperRepository.findAllByOrderByIdAsc();
        List<SyncDtos.PaperRow> paperRows = papers.stream()
                .filter(paper -> changed(paper.getUpdatedAt(), paper.getDeleted(), since))
                .map(paper -> new SyncDtos.PaperRow(paper.getId(), paper.getName(), paper.getTag(),
                        paper.getConceptNodeId(), paper.getDurationMinutes(), paper.getTotalScore(),
                        paper.getUpdatedAt(), paper.getDeleted()))
                .toList();

        List<ExamPaperQuestion> links = papers.isEmpty() ? List.of()
                : paperQuestionRepository.findByExamPaperIdIn(
                        papers.stream().map(ExamPaper::getId).toList());
        List<SyncDtos.PaperQuestionRow> paperQuestions = links.stream()
                .filter(row -> changed(row.getUpdatedAt(), row.getDeleted(), since))
                .map(row -> new SyncDtos.PaperQuestionRow(row.getId(), row.getExamPaperId(),
                        row.getQuestionId(), row.getScore(), row.getSortOrder(),
                        row.getUpdatedAt(), row.getDeleted()))
                .toList();

        Set<Long> questionIds = links.stream()
                .map(ExamPaperQuestion::getQuestionId).collect(Collectors.toSet());
        List<SyncDtos.QuestionRow> questions = questionIds.isEmpty() ? List.of()
                : questionRepository.findAllById(questionIds).stream()
                .filter(question -> changed(question.getUpdatedAt(), question.getDeleted(), since))
                .map(SyncService::toQuestionRow).toList();

        List<SyncDtos.WordTagRow> wordTags = wordTagRepository
                .findAllByOrderByIdAscIncludingDeleted().stream()
                .filter(tag -> changed(tag.getUpdatedAt(), tag.getDeleted(), since))
                .map(tag -> new SyncDtos.WordTagRow(tag.getId(), tag.getName(),
                        tag.getUpdatedAt(), tag.getDeleted()))
                .toList();

        List<SyncDtos.WordTagLinkRow> wordTagLinks = wordTagLinkRepository
                .findAllByOrderByIdAscIncludingDeleted().stream()
                .filter(link -> changed(link.getUpdatedAt(), link.getDeleted(), since))
                .map(link -> new SyncDtos.WordTagLinkRow(link.getId(), link.getWordId(),
                        link.getWordHead(), link.getTagId(), link.getUpdatedAt(), link.getDeleted()))
                .toList();

        List<SyncDtos.DictionaryWordRow> dictionaryWords = dictionaryWords(since);
        ReadingContent reading = readingContent(since);

        return new SyncDtos.PullResponse(serverTime, since == null, null, conceptNodes,
                paperRows, paperQuestions, questions, wordTags, wordTagLinks,
                dictionaryWords, List.of(), List.of(),
                reading.tags(), reading.articles(), reading.questions(),
                List.of(), List.of(), List.of());
    }

    /**
     * Pull rows changed since {@code since} (null = full pull). Tombstones
     * (deleted rows) are always included so the client can mirror soft deletes.
     * The delta cursor is the response {@code serverTime}, captured before
     * reading, so no row updated mid-pull is skipped by a later delta.
     */
    @Transactional(readOnly = true)
    public SyncDtos.PullResponse pull(Long userId, Instant since) {
        Instant serverTime = Instant.now();
        // me() 复用 AuthService 的 profile 映射（techStack/interests JSON 列表解析）。
        IdentityDtos.ProfileDto profile = authService.me(userId).profile();

        List<SyncDtos.ConceptNodeRow> conceptNodes = conceptNodeRepository
                .findAllByOrderByPathAscSortOrderAscIdAsc().stream()
                .filter(row -> changed(row.getUpdatedAt(), row.getDeleted(), since))
                .map(SyncService::toConceptRow).toList();

        // 试卷列表只查在册行；软删试卷的墓碑经由 paperQuestions→questions 的墓碑链下发，
        // 客户端按 question.deleted/paperQuestion.deleted 联动清缓存。
        List<ExamPaper> papers = paperRepository.findByUserIdAndDeletedOrderByIdDesc(userId, 0);
        // 试卷软删时只软删 membership 行；增量拉取也要能拿到墓碑，所以这里含软删行一起查。
        List<SyncDtos.PaperQuestionRow> paperQuestions = paperQuestionRepository
                .findByExamPaperIdIn(papers.stream().map(ExamPaper::getId).toList()).stream()
                .filter(row -> changed(row.getUpdatedAt(), row.getDeleted(), since))
                .map(row -> new SyncDtos.PaperQuestionRow(row.getId(), row.getExamPaperId(),
                        row.getQuestionId(), row.getScore(), row.getSortOrder(),
                        row.getUpdatedAt(), row.getDeleted()))
                .toList();

        // 题库行按链接反查（含软删题，保墓碑）；同一题被多份试卷引用只下发一次。
        Set<Long> questionIds = paperQuestions.stream()
                .map(SyncDtos.PaperQuestionRow::questionId).collect(Collectors.toSet());
        List<SyncDtos.QuestionRow> questions = questionIds.isEmpty() ? List.of()
                : questionRepository.findAllById(questionIds).stream()
                .filter(question -> changed(question.getUpdatedAt(), question.getDeleted(), since))
                .map(SyncService::toQuestionRow).toList();

        List<SyncDtos.PaperRow> paperRows = papers.stream()
                .filter(paper -> changed(paper.getUpdatedAt(), paper.getDeleted(), since))
                .map(paper -> new SyncDtos.PaperRow(paper.getId(), paper.getName(), paper.getTag(),
                        paper.getConceptNodeId(), paper.getDurationMinutes(), paper.getTotalScore(),
                        paper.getUpdatedAt(), paper.getDeleted()))
                .toList();

        List<SyncDtos.WordTagRow> wordTags = wordTagRepository
                .findAllByOrderByIdAscIncludingDeleted().stream()
                .filter(tag -> changed(tag.getUpdatedAt(), tag.getDeleted(), since))
                .map(tag -> new SyncDtos.WordTagRow(tag.getId(), tag.getName(),
                        tag.getUpdatedAt(), tag.getDeleted()))
                .toList();

        List<SyncDtos.WordTagLinkRow> wordTagLinks = wordTagLinkRepository
                .findAllByOrderByIdAscIncludingDeleted().stream()
                .filter(link -> changed(link.getUpdatedAt(), link.getDeleted(), since))
                .map(link -> new SyncDtos.WordTagLinkRow(link.getId(), link.getWordId(),
                        link.getWordHead(), link.getTagId(), link.getUpdatedAt(), link.getDeleted()))
                .toList();

        List<ExamAttempt> attempts = attemptRepository.findByUserIdOrderByIdAsc(userId);
        Set<Long> attemptIds = attempts.stream().map(ExamAttempt::getId).collect(Collectors.toSet());
        List<SyncDtos.AttemptRow> attemptRows = attempts.stream()
                .filter(attempt -> changed(attempt.getUpdatedAt(), attempt.getDeleted(), since))
                .map(attempt -> new SyncDtos.AttemptRow(
                        attempt.getId(), attempt.getExamPaperId(), attempt.getStatus(),
                        modeOf(attempt),
                        attempt.getStartedAt(), attempt.getSubmittedAt(), attempt.getElapsedSeconds(),
                        attempt.getOvertime(), attempt.getScore(), attempt.getTotalScore(),
                        attempt.getUpdatedAt(), attempt.getDeleted(),
                        practiceProgress(attempt)))
                .toList();

        List<SyncDtos.AttemptQuestionRow> attemptQuestions = attemptIds.isEmpty() ? List.of()
                : attemptQuestionRepository.findByAttemptIdInOrderByIdAsc(attemptIds).stream()
                .filter(row -> changed(row.getUpdatedAt(), row.getDeleted(), since))
                .map(row -> new SyncDtos.AttemptQuestionRow(
                        row.getId(), row.getAttemptId(), row.getQuestionId(), row.getQuestionKey(),
                        row.getAnswer(), row.getMaxScore(), row.getScore(), row.getCorrect(),
                        row.getJudgedBy(), row.getFeedback(), row.getUpdatedAt(), row.getDeleted()))
                .toList();

        ReadingContent reading = readingContent(since);

        List<SyncDtos.ReadingNoteRow> readingNotes = readingNoteRepository
                .findByUserIdOrderByIdAsc(userId).stream()
                .filter(note -> changed(note.getUpdatedAt(), valueOrZero(note.getDeleted()), since))
                .map(SyncService::toReadingNoteRow)
                .toList();

        List<SyncDtos.ReadingProgressRow> readingProgress = readingProgressRepository
                .findByUserId(userId).stream()
                .filter(row -> changed(row.getUpdatedAt(), valueOrZero(row.getDeleted()), since))
                .map(row -> new SyncDtos.ReadingProgressRow(
                        row.getArticleId(), row.getScrollPercent(), row.getUpdatedAt(),
                        valueOrZero(row.getDeleted())))
                .toList();

        List<SyncDtos.ReadingSessionRow> readingSessions = readingSessionRepository
                .findByUserIdOrderByStartedAtDesc(userId).stream()
                .filter(row -> changed(row.getUpdatedAt(), valueOrZero(row.getDeleted()), since))
                .map(SyncService::toReadingSessionRow)
                .toList();

        return new SyncDtos.PullResponse(serverTime, since == null, profile, conceptNodes,
                paperRows, paperQuestions, questions, wordTags, wordTagLinks,
                List.of(), attemptRows, attemptQuestions,
                reading.tags(), reading.articles(), reading.questions(),
                readingNotes, readingProgress, readingSessions);
    }

    // ---- Reading Lab content and personal sync ---------------------------

    private record ReadingContent(
            List<SyncDtos.ReadingTagRow> tags,
            List<SyncDtos.ReadingArticleRow> articles,
            List<SyncDtos.ReadingQuestionRow> questions
    ) {
    }

    /** Public reading content: document tags, full article bodies, static comprehension questions. */
    private ReadingContent readingContent(Instant since) {
        List<SyncDtos.ReadingTagRow> tags = readingTagRepository
                .findAllByOrderBySortOrderAscIdAsc().stream()
                .filter(tag -> changed(tag.getUpdatedAt(), valueOrZero(tag.getDeleted()), since))
                .map(SyncService::toReadingTagRow)
                .toList();

        List<SyncDtos.ReadingArticleRow> articles = readingArticleRepository
                .findAllIncludingDeleted().stream()
                .filter(article -> changed(article.getUpdatedAt(), valueOrZero(article.getDeleted()), since))
                .map(SyncService::toReadingArticleRow)
                .toList();

        List<SyncDtos.ReadingQuestionRow> questions = questionRepository
                .findStaticReading(Question.DOMAIN_READING).stream()
                .filter(question -> changed(question.getUpdatedAt(), valueOrZero(question.getDeleted()), since))
                .map(SyncService::toReadingQuestionRow)
                .toList();

        return new ReadingContent(tags, articles, questions);
    }

    private static SyncDtos.ReadingTagRow toReadingTagRow(ReadingTag tag) {
        return new SyncDtos.ReadingTagRow(tag.getId(), tag.getName(),
                tag.getSourceType() == null ? null : tag.getSourceType().name(),
                tag.getSortOrder(), valueOrZero(tag.getEnableStatus()) == 0,
                tag.getUpdatedAt(), valueOrZero(tag.getDeleted()));
    }

    private static SyncDtos.ReadingArticleRow toReadingArticleRow(ReadingArticle article) {
        return new SyncDtos.ReadingArticleRow(article.getId(), article.getTitle(),
                article.getSubtitle(),
                article.getSourceType() == null ? null : article.getSourceType().name(),
                article.getTagId(), article.getSourceUrl(), article.getSummary(),
                article.getContentMd(), article.getWordCount(), article.getCefrLevel(),
                article.getTopicsJson(), article.getEstimatedMinutes(),
                article.getUpdatedAt(), valueOrZero(article.getDeleted()));
    }

    private static SyncDtos.ReadingQuestionRow toReadingQuestionRow(Question question) {
        return new SyncDtos.ReadingQuestionRow(question.getId(), question.getArticleId(),
                question.getType(), question.getPrompt(), question.getOptionsJson(),
                question.getAnswer(), question.getExplanation(), question.getSortOrder(),
                question.getUpdatedAt(), valueOrZero(question.getDeleted()));
    }

    private static SyncDtos.ReadingNoteRow toReadingNoteRow(ReadingNote note) {
        return new SyncDtos.ReadingNoteRow(note.getId(), note.getArticleId(), note.getNoteType(),
                note.getSelectedText(), note.getContextText(), note.getHeadingId(),
                note.getHeadingText(), note.getMemo(), note.getAiJson(),
                note.getPromptVersion(), note.getProvider(), note.getModel(),
                note.getGrammarTopicId(), note.getCreatedAt(), note.getUpdatedAt(),
                valueOrZero(note.getDeleted()));
    }

    private static SyncDtos.ReadingSessionRow toReadingSessionRow(ReadingSession session) {
        return new SyncDtos.ReadingSessionRow(session.getId(), session.getArticleId(),
                session.getStartedAt(), session.getFinishedAt(), session.getMinutes(),
                session.getQuestionsCorrect(), session.getQuestionsTotal(),
                session.getUpdatedAt(), valueOrZero(session.getDeleted()));
    }

    /**
     * 阅读笔记同步：本地新建笔记落库（同文章/类型/文本去重，复用软删行），
     * 已同步笔记按 serverId 删除；返回服务端规范行供 App 替换负数临时 id。
     */
    @Transactional
    public SyncDtos.PushReadingNotesResponse pushReadingNotes(Long userId,
                                                               SyncDtos.PushReadingNotesRequest request) {
        List<SyncDtos.ReadingNotePushRow> incoming = request == null || request.notes() == null
                ? List.of() : request.notes();
        List<SyncDtos.ReadingNotePushResult> results = new ArrayList<>();
        for (SyncDtos.ReadingNotePushRow row : incoming) {
            if (row == null) {
                continue;
            }
            long localId = row.localId() == null ? 0L : row.localId();
            Long serverId = row.serverId() != null && row.serverId() > 0
                    ? row.serverId() : (localId > 0 ? localId : null);

            if (row.deleted() == 1) {
                if (serverId != null) {
                    readingNoteRepository.findById(serverId)
                            .filter(note -> note.getUserId().equals(userId))
                            .filter(note -> valueOrZero(note.getDeleted()) == 0)
                            .ifPresent(note -> {
                                note.setDeleted(1);
                                readingNoteRepository.saveAndFlush(note);
                            });
                }
                results.add(new SyncDtos.ReadingNotePushResult(localId, true, null));
                continue;
            }

            Long articleId = row.articleId();
            if (articleId == null || readingArticleRepository.findById(articleId).isEmpty()) {
                results.add(new SyncDtos.ReadingNotePushResult(localId, true, null));
                continue;
            }
            ReadingNoteType type = ReadingNoteType.parse(row.noteType());
            String selectedText = truncate(normalizeNoteText(row.selectedText()), 800);
            if (type == null || selectedText.isBlank()) {
                results.add(new SyncDtos.ReadingNotePushResult(localId, true, null));
                continue;
            }

            ReadingNote note = null;
            if (serverId != null) {
                note = readingNoteRepository.findById(serverId)
                        .filter(existing -> existing.getUserId().equals(userId))
                        .orElse(null);
                if (note == null || valueOrZero(note.getDeleted()) == 1) {
                    // 服务端已删除或不存在：让客户端清掉本地已同步行。
                    results.add(new SyncDtos.ReadingNotePushResult(localId, true, null));
                    continue;
                }
            }

            if (note == null) {
                String textHash = sha256(selectedText);
                Optional<ReadingNote> existing = readingNoteRepository
                        .findAnyIncludingDeleted(userId, articleId, type.name(), textHash);
                if (existing.isPresent()) {
                    note = existing.get();
                    boolean revived = valueOrZero(note.getDeleted()) == 1;
                    note.setDeleted(0);
                    if (revived || note.getSelectedText() == null) {
                        note.setSelectedText(selectedText);
                    }
                    if (revived || note.getHeadingId() == null) {
                        note.setHeadingId(trimToNull(row.headingId(), 200));
                    }
                    if (revived || note.getHeadingText() == null) {
                        note.setHeadingText(trimToNull(row.headingText(), 240));
                    }
                    if (revived || note.getContextText() == null) {
                        note.setContextText(trimToNull(row.contextText(), 1200));
                    }
                    if (row.memo() != null && !row.memo().isBlank()
                            && (revived || note.getMemo() == null || note.getMemo().isBlank())) {
                        note.setMemo(trimToNull(row.memo(), 1000));
                    }
                } else {
                    note = new ReadingNote();
                    note.setUserId(userId);
                    note.setArticleId(articleId);
                    note.setNoteType(type.name());
                    note.setTextHash(textHash);
                    note.setSelectedText(selectedText);
                    note.setContextText(trimToNull(row.contextText(), 1200));
                    note.setHeadingId(trimToNull(row.headingId(), 200));
                    note.setHeadingText(trimToNull(row.headingText(), 240));
                    note.setMemo(trimToNull(row.memo(), 1000));
                    note.setDeleted(0);
                }
            } else {
                // 已同步行只接受备注/上下文更新，保留服务端生成的 AI 解析。
                if (row.memo() != null) {
                    note.setMemo(trimToNull(row.memo(), 1000));
                }
                if (row.contextText() != null) {
                    note.setContextText(trimToNull(row.contextText(), 1200));
                }
                if (row.headingId() != null) {
                    note.setHeadingId(trimToNull(row.headingId(), 200));
                }
                if (row.headingText() != null) {
                    note.setHeadingText(trimToNull(row.headingText(), 240));
                }
            }
            note = readingNoteRepository.saveAndFlush(note);
            results.add(new SyncDtos.ReadingNotePushResult(localId, false, toReadingNoteRow(note)));
        }
        return new SyncDtos.PushReadingNotesResponse(results);
    }

    /** 阅读进度同步：按文章 upsert 最后滚动百分比，返回服务端规范行。 */
    @Transactional
    public SyncDtos.PushReadingProgressResponse pushReadingProgress(Long userId,
                                                                     SyncDtos.PushReadingProgressRequest request) {
        List<SyncDtos.ReadingProgressPushRow> incoming = request == null || request.progress() == null
                ? List.of() : request.progress();
        List<SyncDtos.ReadingProgressRow> out = new ArrayList<>();
        for (SyncDtos.ReadingProgressPushRow row : incoming) {
            if (row == null || row.articleId() == null) {
                continue;
            }
            if (readingArticleRepository.findById(row.articleId()).isEmpty()) {
                continue;
            }
            int percent = row.scrollPercent() == null ? 0
                    : Math.max(0, Math.min(100, row.scrollPercent()));
            ReadingProgress progress = readingProgressRepository
                    .findByUserIdAndArticleId(userId, row.articleId())
                    .orElseGet(() -> {
                        ReadingProgress created = new ReadingProgress();
                        created.setUserId(userId);
                        created.setArticleId(row.articleId());
                        return created;
                    });
            progress.setScrollPercent(percent);
            progress = readingProgressRepository.saveAndFlush(progress);
            out.add(new SyncDtos.ReadingProgressRow(progress.getArticleId(),
                    progress.getScrollPercent(), progress.getUpdatedAt(),
                    valueOrZero(progress.getDeleted())));
        }
        return new SyncDtos.PushReadingProgressResponse(out);
    }

    /**
     * 阅读完成同步：复用网页端 complete 的判分、阅读流水与进度重置逻辑，
     * 并把服务端会话行回写给 App 替换本地临时记录。
     */
    @Transactional
    public SyncDtos.PushReadingSessionsResponse pushReadingSessions(Long userId,
                                                                     SyncDtos.PushReadingSessionsRequest request) {
        List<SyncDtos.PushReadingSessionRequest> incoming = request == null || request.sessions() == null
                ? List.of() : request.sessions();
        List<SyncDtos.PushReadingSessionResult> results = new ArrayList<>();
        for (SyncDtos.PushReadingSessionRequest item : incoming) {
            if (item == null || item.articleId() == null) {
                continue;
            }
            int minutes = item.minutes() == null ? 1 : Math.max(1, Math.min(240, item.minutes()));
            List<ReadingDtos.AnswerDto> answers = item.answers() == null ? List.of()
                    : item.answers().stream()
                    .filter(answer -> answer != null && answer.questionId() != null)
                    .map(answer -> new ReadingDtos.AnswerDto(answer.questionId(),
                            truncate(answer.answer() == null ? "" : answer.answer(), 2000)))
                    .toList();
            if (answers.isEmpty()) {
                // App 端不提供阅读理解作答：仅记录阅读完成，不产生 0 分答题流水。
                ReadingSession session = readingService.recordReadingOnly(
                        userId, item.articleId(), minutes);
                results.add(new SyncDtos.PushReadingSessionResult(
                        item.localId(), toReadingSessionRow(session),
                        0, 0, 100.0, "阅读已记录。"));
                continue;
            }
            ReadingService.CompleteOutcome outcome = readingService.completeWithOutcome(
                    userId, item.articleId(),
                    new ReadingDtos.CompleteRequest(minutes, answers));
            ReadingSession session = outcome.session();
            ReadingDtos.CompleteResponse response = outcome.response();
            results.add(new SyncDtos.PushReadingSessionResult(
                    item.localId(), toReadingSessionRow(session),
                    response.total(), response.correct(), response.score(), response.message()));
        }
        return new SyncDtos.PushReadingSessionsResponse(results);
    }

    private static String normalizeNoteText(String value) {
        if (value == null) {
            return "";
        }
        return WHITESPACE.matcher(value.trim()).replaceAll(" ");
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm missing", ex);
        }
    }

    /**
     * App 上传本地在线查询得到的单词：按 (word_lower, dictionary_type) 查重，
     * 服务端没有则插入，已有则保持原数据不动；返回服务端规范行供 App 回写。
     */
    public SyncDtos.PushWordsResponse pushWords(SyncDtos.PushWordsRequest request) {
        List<SyncDtos.DictionaryWordRow> incoming = request == null || request.words() == null
                ? List.of() : request.words();
        int received = incoming.size();
        int inserted = 0;
        List<SyncDtos.DictionaryWordRow> accepted = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        for (SyncDtos.DictionaryWordRow row : incoming) {
            if (row == null) {
                continue;
            }
            String word = cleanWord(row.word());
            if (word.isEmpty()) {
                continue;
            }
            String wordLower = word.toLowerCase(Locale.ROOT);
            DictionaryType type = parseDictionaryType(row.dictionaryType(), row.direction());
            String key = wordLower + "\u0000" + type.name();
            if (!seenKeys.add(key)) {
                continue;
            }
            Optional<DictionaryWord> existing = dictionaryWordRepository
                    .findFirstByWordLowerAndDictionaryTypeOrderByIdDesc(wordLower, type);
            if (existing.isPresent()) {
                // 已有（含软删墓碑）：按“没有该单词才插入”的语义不再写入。
                if (!isDeleted(existing.get())) {
                    accepted.add(toDictionaryWordRow(existing.get()));
                }
                continue;
            }
            DictionaryWord entity = fromDictionaryWordRow(row, word, wordLower, type);
            try {
                dictionaryWordRepository.saveAndFlush(entity);
                inserted++;
                accepted.add(toDictionaryWordRow(entity));
            } catch (DataIntegrityViolationException ex) {
                // 并发上传同一单词时唯一索引兜底：改回读已存在的规范行。
                dictionaryWordRepository
                        .findFirstByWordLowerAndDictionaryTypeOrderByIdDesc(wordLower, type)
                        .filter(rowEntity -> !isDeleted(rowEntity))
                        .map(SyncService::toDictionaryWordRow)
                        .ifPresent(accepted::add);
            }
        }
        return new SyncDtos.PushWordsResponse(received, inserted, accepted);
    }

    /** 主库 dictionary_word 中自 {@code since} 之后变化（或墓碑）的行。 */
    private List<SyncDtos.DictionaryWordRow> dictionaryWords(Instant since) {
        return dictionaryWordRepository.findAllByOrderByIdAsc().stream()
                .filter(row -> changed(row.getUpdatedAt(), valueOrZero(row.getDeleted()), since))
                .map(SyncService::toDictionaryWordRow)
                .toList();
    }

    private static DictionaryWord fromDictionaryWordRow(SyncDtos.DictionaryWordRow row,
                                                         String word, String wordLower,
                                                         DictionaryType type) {
        DictionaryWord entity = new DictionaryWord();
        Long entryId = row.entryId();
        entity.setEntryId(entryId == null || entryId == 0L
                ? YoudaoOnlineDictionaryProvider.syntheticId(word) : entryId);
        entity.setWord(truncate(word, MAX_WORD_CHARS));
        entity.setWordLower(truncate(wordLower, MAX_WORD_CHARS));
        entity.setDictionaryType(type);
        String source = row.definitionSource() == null ? "" : row.definitionSource().trim();
        entity.setDefinitionSource(truncate(source.isEmpty()
                ? YoudaoOnlineDictionaryProvider.PROVIDER_NAME : source, 40));
        entity.setLanguage(truncate(row.language(), 20));
        entity.setDirection(truncate(row.direction(), 20));
        entity.setPhoneticUk(truncate(row.phoneticUk(), 80));
        entity.setPhoneticUs(truncate(row.phoneticUs(), 80));
        entity.setPhoneticsJson(jsonOrEmpty(row.phoneticsJson()));
        entity.setSensesJson(jsonOrEmpty(row.sensesJson()));
        entity.setExamTypesJson(jsonOrEmpty(row.examTypesJson()));
        entity.setWordFormsJson(jsonOrEmpty(row.wordFormsJson()));
        entity.setPhrasesJson(jsonOrEmpty(row.phrasesJson()));
        entity.setSynonymsJson(jsonOrEmpty(row.synonymsJson()));
        entity.setDeleted(0);
        entity.setEnableStatus(0);
        return entity;
    }

    private static SyncDtos.DictionaryWordRow toDictionaryWordRow(DictionaryWord row) {
        return new SyncDtos.DictionaryWordRow(
                row.getId(), row.getEntryId(), row.getWord(), row.getWordLower(),
                row.getDictionaryType() == null ? null : row.getDictionaryType().name(),
                row.getDefinitionSource(), row.getLanguage(), row.getDirection(),
                row.getPhoneticUk(), row.getPhoneticUs(), row.getPhoneticsJson(),
                row.getSensesJson(), row.getExamTypesJson(), row.getWordFormsJson(),
                row.getPhrasesJson(), row.getSynonymsJson(), row.getUpdatedAt(),
                valueOrZero(row.getDeleted()));
    }

    private static DictionaryType parseDictionaryType(String value, String direction) {
        if (value != null && !value.isBlank()) {
            try {
                return DictionaryType.valueOf(value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // 未知类型回落按 direction 推断。
            }
        }
        return DictionaryType.fromDirection(direction);
    }

    private static boolean isDeleted(DictionaryWord row) {
        return row.getDeleted() != null && row.getDeleted() == 1;
    }

    private static int valueOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    private static String cleanWord(String value) {
        if (value == null) {
            return "";
        }
        String cleaned = WHITESPACE.matcher(value).replaceAll(" ").trim();
        int codePoints = cleaned.codePointCount(0, cleaned.length());
        if (codePoints > MAX_WORD_CHARS) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, MAX_WORD_CHARS));
        }
        return cleaned;
    }

    private static String jsonOrEmpty(String value) {
        return value == null || value.isBlank() ? "[]" : value;
    }

    private static String truncate(String value, int maxChars) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxChars ? trimmed : trimmed.substring(0, maxChars);
    }

    private static String trimToNull(String value, int maxChars) {
        String clamped = truncate(value, maxChars);
        return clamped == null || clamped.isBlank() ? null : clamped;
    }

    /**
     * One offline sitting pushed from the phone: rebuild the attempt with
     * {@code startedAt = now - elapsedSeconds} (immune to clock skew), then let
     * {@link ExamGradingService} grade and persist it exactly like a web
     * submission — history is shared between both ends afterwards.
     */
    @Transactional
    public SyncDtos.PushAttemptResponse pushAttempt(Long userId, SyncDtos.PushAttemptRequest request) {
        if (request.paperId() == null) {
            throw ApiException.badRequest("SYNC_PAPER_REQUIRED", "缺少试卷 id");
        }
        int elapsed = request.elapsedSeconds() == null ? 0
                : Math.min(request.elapsedSeconds(), MAX_ELAPSED_SECONDS);
        if (elapsed < 0) {
            elapsed = 0;
        }
        ExamPaper paper = paperService.requirePaper(userId, request.paperId());
        String mode = resolvePushMode(request.mode());
        ExamAttempt attempt = ExamAttempt.MODE_PRACTICE.equals(mode)
                ? findInProgressPractice(userId, paper.getId()) : null;
        if (attempt == null) {
            attempt = new ExamAttempt();
            attempt.setUserId(userId);
            attempt.setExamPaperId(paper.getId());
            attempt.setMode(mode);
            attempt.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
            attempt.setStartedAt(Instant.now().minusSeconds(elapsed));
            attempt.setTotalScore(paper.getTotalScore());
            attemptRepository.save(attempt);
        }

        ExamApiDtos.SubmitResponse response = gradingService.submit(userId, attempt.getId(),
                new ExamApiDtos.SubmitRequest(request.answers()));
        return new SyncDtos.PushAttemptResponse(
                response.attemptId(), response.paperId(), response.paperName(), response.tagLabel(),
                response.status(), response.score(), response.totalScore(), response.overtime(),
                response.elapsedSeconds(), response.submittedAt());
    }


    /**
     * App 上传练习备份：复用（没有则创建）该试卷进行中的练习 attempt，保存答案与题序；
     * 与网页端 start(PRACTICE) 读的是同一份 progress_json，因此两端可以互相续做。
     */
    @Transactional
    public SyncDtos.PushPracticeResponse pushPractice(Long userId, SyncDtos.PushPracticeRequest request) {
        if (request == null || request.paperId() == null) {
            throw ApiException.badRequest("SYNC_PAPER_REQUIRED", "缺少试卷 id");
        }
        List<ExamApiDtos.AnswerItem> answers = request.answers() == null
                ? List.of() : request.answers();
        int lastIndex = request.lastQuestionIndex() == null ? 0
                : Math.max(0, request.lastQuestionIndex());
        ExamApiDtos.StartResponse started = paperService.start(
                userId, request.paperId(), ExamAttempt.MODE_PRACTICE);
        paperService.saveProgress(userId, started.attemptId(),
                new ExamApiDtos.SaveProgressRequest(answers, lastIndex));
        // 确保 @PreUpdate 的 updatedAt 已写回，响应里的时间戳与后续 pull 一致。
        attemptRepository.flush();
        ExamAttempt attempt = attemptRepository
                .findByIdAndUserIdAndDeleted(started.attemptId(), userId, 0)
                .orElseThrow(() -> ApiException.notFound("EXAM_ATTEMPT_NOT_FOUND", "作答记录不存在"));
        return new SyncDtos.PushPracticeResponse(attempt.getId(), attempt.getExamPaperId(),
                attempt.getUpdatedAt(), practiceProgress(attempt));
    }

    private ExamAttempt findInProgressPractice(Long userId, Long paperId) {
        return attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(paperId, userId, 0)
                .stream()
                .filter(attempt -> ExamAttempt.MODE_PRACTICE.equals(modeOf(attempt)))
                .filter(attempt -> ExamAttempt.STATUS_IN_PROGRESS.equals(attempt.getStatus()))
                .findFirst()
                .orElse(null);
    }

    /** 读出练习 attempt 的进度 JSON；仅未提交的练习 attempt 下发。 */
    private SyncDtos.PracticeProgressRow practiceProgress(ExamAttempt attempt) {
        if (attempt == null || valueOrZero(attempt.getDeleted()) == 1) {
            return null;
        }
        if (!ExamAttempt.MODE_PRACTICE.equals(modeOf(attempt))
                || !ExamAttempt.STATUS_IN_PROGRESS.equals(attempt.getStatus())) {
            return null;
        }
        String json = attempt.getProgressJson();
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            List<ExamApiDtos.AnswerItem> answers = new ArrayList<>();
            JsonNode items = root.path("answers");
            if (items.isArray()) {
                for (JsonNode item : items) {
                    if (item == null || item.isNull()) {
                        continue;
                    }
                    JsonNode qid = item.path("questionId");
                    if (qid.isMissingNode() || qid.isNull()) {
                        continue;
                    }
                    String answer = item.path("answer").isTextual()
                            ? item.path("answer").asText() : "";
                    boolean skipped = item.path("skipped").asBoolean(false);
                    answers.add(new ExamApiDtos.AnswerItem(
                            qid.asLong(), skipped ? "" : answer, skipped));
                }
            }
            int lastIndex = Math.max(0, root.path("lastQuestionIndex").asInt(0));
            return new SyncDtos.PracticeProgressRow(answers, lastIndex);
        } catch (Exception ex) {
            return null;
        }
    }

    private static String modeOf(ExamAttempt attempt) {
        return ExamAttempt.MODE_PRACTICE.equals(attempt.getMode())
                ? ExamAttempt.MODE_PRACTICE : ExamAttempt.MODE_EXAM;
    }

    private static String resolvePushMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return ExamAttempt.MODE_EXAM;
        }
        String mode = raw.trim().toUpperCase(Locale.ROOT);
        return switch (mode) {
            case ExamAttempt.MODE_PRACTICE -> ExamAttempt.MODE_PRACTICE;
            case ExamAttempt.MODE_EXAM -> ExamAttempt.MODE_EXAM;
            default -> throw ApiException.badRequest(
                    "SYNC_MODE_INVALID", "做题模式无效，仅支持练习或考试");
        };
    }

    /** Path of the offline dictionary file streamed to the client. */
    public Path youdaoDbPath() {
        return Path.of(dictionaryProperties.getPath()).toAbsolutePath().normalize();
    }

    SyncDtos.YoudaoDbInfo youdaoDbInfo() {
        try {
            Path path = youdaoDbPath();
            if (!Files.isRegularFile(path)) {
                return new SyncDtos.YoudaoDbInfo("", 0, false);
            }
            long size = Files.size(path);
            String mtime = String.valueOf(Files.getLastModifiedTime(path).toInstant());
            return new SyncDtos.YoudaoDbInfo(size + ":" + mtime, size, true);
        } catch (IOException ex) {
            return new SyncDtos.YoudaoDbInfo("", 0, false);
        }
    }

    /** Max updated_at over the mirrored tables — a cheap "did anything change" probe. */
    private Instant dataVersion() {
        Instant max = Instant.EPOCH;
        List<Instant> stamps = new ArrayList<>();
        conceptNodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc()
                .forEach(node -> stamps.add(node.getUpdatedAt()));
        questionRepository.findAll().forEach(question -> stamps.add(question.getUpdatedAt()));
        wordTagRepository.findAll().forEach(tag -> stamps.add(tag.getUpdatedAt()));
        Instant dictionaryMax = dictionaryWordRepository.maxUpdatedAt();
        if (dictionaryMax != null) {
            stamps.add(dictionaryMax);
        }
        for (Instant candidate : stamps) {
            if (candidate.isAfter(max)) {
                max = candidate;
            }
        }
        return max;
    }

    private static boolean changed(Instant updatedAt, int deleted, Instant since) {
        // 墓碑永远下发:软删只改 deleted 不动 updated_at 的行(ExamPaperService.delete)
        // 必须靠"changed || deleted"兜底,否则客户端永远收不到删除。
        return since == null || deleted == 1 || updatedAt.isAfter(since);
    }

    private static SyncDtos.ConceptNodeRow toConceptRow(ConceptNode node) {
        return new SyncDtos.ConceptNodeRow(node.getId(), node.getParentId(),
                node.getNodeType().name(), node.getName(), node.getSummary(), node.getContentMd(),
                node.getPath(), node.getDepth(), node.getSortOrder(), node.getUpdatedAt(),
                node.getDeleted());
    }

    private static SyncDtos.QuestionRow toQuestionRow(Question question) {
        return new SyncDtos.QuestionRow(question.getId(), question.getQuestionKey(), question.getDomain(),
                question.getType(), question.getPrompt(), question.getOptionsJson(), question.getAnswer(),
                question.getExplanation(), question.getMaterial(), question.getSubQuestionsJson(),
                question.getWordBankJson(), question.getSortOrder(), question.getUpdatedAt(),
                question.getDeleted());
    }
}
