package com.techenglish.sync;

import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.dictionary.DictionaryProperties;
import com.techenglish.dictionary.WordTag;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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

    private final ConceptNodeRepository conceptNodeRepository;
    private final ExamPaperRepository paperRepository;
    private final ExamPaperQuestionRepository paperQuestionRepository;
    private final QuestionRepository questionRepository;
    private final ExamAttemptRepository attemptRepository;
    private final ExamAttemptQuestionRepository attemptQuestionRepository;
    private final WordTagRepository wordTagRepository;
    private final WordTagLinkRepository wordTagLinkRepository;
    private final ExamGradingService gradingService;
    private final ExamPaperService paperService;
    private final AuthService authService;
    private final DictionaryProperties dictionaryProperties;

    public SyncDtos.StatusResponse status() {
        return new SyncDtos.StatusResponse(Instant.now(), dataVersion(), youdaoDbInfo());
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
                        attempt.getStartedAt(), attempt.getSubmittedAt(), attempt.getElapsedSeconds(),
                        attempt.getOvertime(), attempt.getScore(), attempt.getTotalScore(),
                        attempt.getUpdatedAt(), attempt.getDeleted()))
                .toList();

        List<SyncDtos.AttemptQuestionRow> attemptQuestions = attemptIds.isEmpty() ? List.of()
                : attemptQuestionRepository.findByAttemptIdInOrderByIdAsc(attemptIds).stream()
                .filter(row -> changed(row.getUpdatedAt(), row.getDeleted(), since))
                .map(row -> new SyncDtos.AttemptQuestionRow(
                        row.getId(), row.getAttemptId(), row.getQuestionId(), row.getQuestionKey(),
                        row.getAnswer(), row.getMaxScore(), row.getScore(), row.getCorrect(),
                        row.getJudgedBy(), row.getFeedback(), row.getUpdatedAt(), row.getDeleted()))
                .toList();

        return new SyncDtos.PullResponse(serverTime, since == null, profile, conceptNodes,
                paperRows, paperQuestions, questions, wordTags, wordTagLinks,
                attemptRows, attemptQuestions);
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
        ExamAttempt attempt = new ExamAttempt();
        attempt.setUserId(userId);
        attempt.setExamPaperId(paper.getId());
        attempt.setStatus(ExamAttempt.STATUS_IN_PROGRESS);
        attempt.setStartedAt(Instant.now().minusSeconds(elapsed));
        attempt.setTotalScore(paper.getTotalScore());
        attemptRepository.save(attempt);

        ExamApiDtos.SubmitResponse response = gradingService.submit(userId, attempt.getId(),
                new ExamApiDtos.SubmitRequest(request.answers()));
        return new SyncDtos.PushAttemptResponse(
                response.attemptId(), response.paperId(), response.paperName(), response.tagLabel(),
                response.status(), response.score(), response.totalScore(), response.overtime(),
                response.elapsedSeconds(), response.submittedAt());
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
                question.getSortOrder(), question.getUpdatedAt(), question.getDeleted());
    }
}
