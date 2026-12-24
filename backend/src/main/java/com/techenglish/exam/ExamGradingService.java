package com.techenglish.exam;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiGateway;
import com.techenglish.ai.ExamDtos;
import com.techenglish.common.ApiException;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionAttempt;
import com.techenglish.question.QuestionAttemptRepository;
import com.techenglish.question.QuestionRepository;
import com.techenglish.question.QuestionType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Closing a sitting: deadline check, per-question grading and settlement.
 *
 * <p>Objective items (MCQ / TRUE_FALSE / FILL_BLANK) are scored locally against
 * the bank answer — fill-blank answers accept {@code ~}-separated variants.
 * Composite items (CLOZE / READING) grade sub-question by sub-question with
 * partial credit; the user answer and the per-sub breakdown ride in JSON inside
 * {@code exam_attempt_question.answer}/{@code feedback}.
 * Subjective items (WRITING) are graded by the model on their own 0..maxScore
 * scale in one batch call outside the database transaction; a missing verdict
 * degrades to 0 points with an explicit note, mirroring the grammar judge.
 */
@Service
@RequiredArgsConstructor
public class ExamGradingService {

    /** Wall-clock slack over the deadline before a submission is refused. */
    private static final int GRACE_SECONDS = 60;
    /** Score ratio at or above which an AI-graded item counts as correct in the attempt log. */
    private static final BigDecimal PASS_RATIO = new BigDecimal("0.6");
    /** Variants of an accepted fill-blank answer. */
    private static final String ANSWER_SEPARATOR = "~";

    private final ExamAttemptRepository attemptRepository;
    private final ExamAttemptQuestionRepository attemptQuestionRepository;
    private final ExamPaperRepository paperRepository;
    private final ExamAttemptSnapshotService snapshotService;
    private final QuestionRepository questionRepository;
    private final QuestionAttemptRepository questionAttemptRepository;
    private final AiGateway aiGateway;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public ExamApiDtos.SubmitResponse submit(Long userId, Long attemptId, ExamApiDtos.SubmitRequest request) {
        ExamAttempt attempt = attemptRepository.findByIdAndUserIdAndDeleted(attemptId, userId, 0)
                .orElseThrow(() -> ApiException.notFound("EXAM_ATTEMPT_NOT_FOUND", "作答记录不存在"));
        if (!ExamAttempt.STATUS_IN_PROGRESS.equals(attempt.getStatus())) {
            throw ApiException.conflict("EXAM_ALREADY_SUBMITTED", "这份作答已经提交并判分");
        }
        ExamPaper paper = paperRepository.findByIdAndUserIdAndDeleted(attempt.getExamPaperId(), userId, 0)
                .orElseThrow(() -> ApiException.notFound("EXAM_NOT_FOUND", "试卷不存在"));

        Instant now = Instant.now();
        boolean practice = ExamAttempt.MODE_PRACTICE.equals(attempt.getMode());
        long durationSeconds = paper.getDurationMinutes() * 60L;
        long elapsed = now.getEpochSecond() - attempt.getStartedAt().getEpochSecond();
        if (!practice && elapsed > durationSeconds + GRACE_SECONDS) {
            throw ApiException.badRequest("EXAM_TIME_UP", "答题时间已结束且超过宽限期，无法判分；请重新开始一份作答");
        }

        List<ExamQuestionSnapshot> snapshots = snapshotService.read(attempt);
        if (snapshots.isEmpty()) {
            // 兼容上线前已开始、尚无快照的作答。
            snapshots = snapshotService.snapshotsFromCurrentPaper(paper.getId());
            attempt.setQuestionSnapshotJson(snapshotService.serialize(snapshots));
            attemptRepository.save(attempt);
        }
        List<ExamPaperQuestion> links = snapshots.stream().map(this::gradingLink).toList();
        Map<Long, Question> questions = snapshots.stream()
                .collect(Collectors.toMap(ExamQuestionSnapshot::questionId,
                        snapshot -> snapshotService.toQuestion(snapshot)));
        Map<Long, String> submitted = new HashMap<>();
        Set<Long> skipped = new HashSet<>();
        for (ExamApiDtos.AnswerItem item : request.answers()) {
            if (item.skipped()) {
                skipped.add(item.questionId());
                submitted.put(item.questionId(), "");
            } else {
                submitted.put(item.questionId(), item.answer() == null ? "" : item.answer());
            }
        }

        // Grade in paper order; queue non-blank subjective items and open
        // sub-questions for one AI batch.
        List<GradedItem> graded = new ArrayList<>();
        List<AiTask> aiTasks = new ArrayList<>();
        for (ExamPaperQuestion link : links) {
            Question question = questions.get(link.getQuestionId());
            if (question == null) {
                continue;
            }
            boolean isSkipped = skipped.contains(link.getQuestionId());
            String answer = isSkipped ? "" : submitted.getOrDefault(link.getQuestionId(), "").trim();
            GradedItem item = new GradedItem(link, question, answer, isSkipped);
            if (QuestionType.isComposite(question.getType())) {
                prepareComposite(item, aiTasks);
            } else if (QuestionType.isSubjective(question.getType())) {
                if (answer.isBlank()) {
                    item.score = BigDecimal.ZERO;
                    item.correct = false;
                    item.judgedBy = ExamAttemptQuestion.JUDGED_BY_AI;
                    item.feedback = isSkipped ? "已标记不会做，本题按 0 分计。" : "未作答，本题按 0 分计。";
                } else {
                    item.judgedBy = ExamAttemptQuestion.JUDGED_BY_AI;
                    aiTasks.add(AiTask.item(item));
                }
            } else {
                boolean correct = !isSkipped && gradeObjective(question, answer);
                item.correct = correct;
                item.score = correct ? link.getScore() : BigDecimal.ZERO;
                item.judgedBy = ExamAttemptQuestion.JUDGED_BY_RULE;
                item.feedback = correct ? "回答正确。"
                        : isSkipped ? "已标记不会做，本题按错题计。" : "回答错误，见解析。";
            }
            graded.add(item);
        }
        Map<Integer, ExamDtos.ExamGradeVerdict> verdicts = gradeSubjectiveWithAi(userId, aiTasks);

        Instant submittedAt = now;
        Integer elapsedSeconds = practice ? null
                : (int) Math.min(Integer.MAX_VALUE, Math.max(0, elapsed));
        int overtime = !practice && elapsed > durationSeconds ? 1 : 0;
        return transactionTemplate.execute(status ->
                persist(attempt, paper, graded, aiTasks, verdicts, submittedAt, elapsedSeconds, overtime));
    }

    /** Rebuilds a graded paper from stored rows — the historical review endpoint. */
    @Transactional(readOnly = true)
    public ExamApiDtos.SubmitResponse attemptDetail(Long userId, Long attemptId) {
        ExamAttempt attempt = attemptRepository.findByIdAndUserIdAndDeleted(attemptId, userId, 0)
                .orElseThrow(() -> ApiException.notFound("EXAM_ATTEMPT_NOT_FOUND", "作答记录不存在"));
        ExamPaper paper = paperRepository.findByIdAndUserIdAndDeleted(attempt.getExamPaperId(), userId, 0)
                .orElseThrow(() -> ApiException.notFound("EXAM_NOT_FOUND", "试卷不存在"));
        List<ExamAttemptQuestion> rows =
                attemptQuestionRepository.findByAttemptIdAndDeletedOrderByIdAsc(attemptId, 0);
        Map<Long, Question> questions = new HashMap<>();
        for (ExamQuestionSnapshot snapshot : snapshotService.read(attempt)) {
            questions.put(snapshot.questionId(), snapshotService.toQuestion(snapshot));
        }
        if (questions.isEmpty() && !rows.isEmpty()) {
            // 未经历编辑的旧作答可以直接回落到当前题目内容。
            questions = questionRepository.findAllById(rows.stream().map(ExamAttemptQuestion::getQuestionId).toList())
                    .stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        }
        List<ExamApiDtos.ResultItem> results = new ArrayList<>();
        for (ExamAttemptQuestion row : rows) {
            Question question = questions.get(row.getQuestionId());
            boolean composite = question != null && QuestionType.isComposite(question.getType());
            List<ExamApiDtos.SubResult> subResults = composite
                    ? buildSubResults(question, row.getAnswer(), row.getFeedback()) : List.of();
            results.add(new ExamApiDtos.ResultItem(
                    row.getQuestionId(),
                    question == null ? "?" : question.getType(),
                    question == null ? "（题目已被删除）" : question.getPrompt(),
                    question == null ? List.of() : readOptions(question.getOptionsJson()),
                    row.getAnswer(),
                    question == null ? "" : question.getAnswer(),
                    row.getCorrect(),
                    row.getScore(),
                    row.getMaxScore(),
                    composite ? compositeSummary(subResults) : row.getFeedback(),
                    question == null ? null : question.getExplanation(),
                    row.getJudgedBy(),
                    question == null ? null : question.getMaterial(),
                    subResults,
                    question == null ? List.of() : readOptions(question.getWordBankJson())));
        }
        return new ExamApiDtos.SubmitResponse(
                attempt.getId(), paper.getId(), paper.getName(), ExamPaperService.tagLabel(paper.getTag()),
                attempt.getStatus(), modeOf(attempt), attempt.getScore(), attempt.getTotalScore(),
                attempt.getOvertime() != null && attempt.getOvertime() == 1,
                attempt.getElapsedSeconds(), attempt.getSubmittedAt(), results);
    }

    private static String modeOf(ExamAttempt attempt) {
        return ExamAttempt.MODE_PRACTICE.equals(attempt.getMode())
                ? ExamAttempt.MODE_PRACTICE : ExamAttempt.MODE_EXAM;
    }

    private ExamPaperQuestion gradingLink(ExamQuestionSnapshot snapshot) {
        ExamPaperQuestion link = new ExamPaperQuestion();
        link.setQuestionId(snapshot.questionId());
        link.setScore(snapshot.maxScore());
        return link;
    }

    /** One batched exam-grade call; null/missing entries degrade to zero-score verdicts. */
    private Map<Integer, ExamDtos.ExamGradeVerdict> gradeSubjectiveWithAi(
            Long userId, List<AiTask> tasks) {
        if (tasks.isEmpty()) {
            return Map.of();
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) {
            AiTask task = tasks.get(i);
            GradedItem item = task.item;
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("index", i);
            if (task.sub != null) {
                payload.put("kind", "SUBQUESTION");
                payload.put("type", "OPEN");
                payload.put("context", item.question.getMaterial() == null
                        ? "" : item.question.getMaterial());
                payload.put("prompt", item.question.getPrompt());
                payload.put("question", task.sub.stem());
                payload.put("reference", task.sub.answer());
                payload.put("maxScore", task.sub.score());
                payload.put("answer", task.userAnswer);
            } else {
                payload.put("kind", "ITEM");
                payload.put("type", item.question.getType());
                payload.put("prompt", item.question.getPrompt());
                payload.put("reference", item.question.getAnswer());
                payload.put("maxScore", item.link.getScore());
                payload.put("answer", item.answer);
            }
            items.add(payload);
        }
        String itemsJson;
        try {
            itemsJson = objectMapper.writeValueAsString(items);
        } catch (Exception ex) {
            throw ApiException.badRequest("INVALID_ANSWER", "答案格式不正确");
        }
        ExamDtos.ExamGradePayload verdicts = aiGateway.gradeExamAnswers(userId, Map.of("items", itemsJson));

        Map<Integer, ExamDtos.ExamGradeVerdict> byIndex = new HashMap<>();
        if (verdicts.verdicts() != null) {
            for (ExamDtos.ExamGradeVerdict verdict : verdicts.verdicts()) {
                if (verdict == null || verdict.index() == null
                        || verdict.index() < 0 || verdict.index() >= tasks.size()) {
                    continue;
                }
                byIndex.putIfAbsent(verdict.index(), verdict);
            }
        }
        return byIndex;
    }

    /** Attempt rows, flow log, totals and the response — one short transaction. */
    private ExamApiDtos.SubmitResponse persist(ExamAttempt attempt, ExamPaper paper,
                                               List<GradedItem> graded, List<AiTask> aiTasks,
                                               Map<Integer, ExamDtos.ExamGradeVerdict> verdicts,
                                               Instant submittedAt, Integer elapsedSeconds, int overtime) {
        for (int i = 0; i < aiTasks.size(); i++) {
            applyAiVerdict(aiTasks.get(i), verdicts.get(i));
        }
        for (GradedItem item : graded) {
            if (QuestionType.isComposite(item.question.getType())) {
                finalizeComposite(item);
            }
        }

        BigDecimal total = BigDecimal.ZERO;
        List<ExamApiDtos.ResultItem> results = new ArrayList<>();
        for (GradedItem item : graded) {
            total = total.add(item.score);

            ExamAttemptQuestion row = new ExamAttemptQuestion();
            row.setAttemptId(attempt.getId());
            row.setQuestionId(item.question.getId());
            row.setQuestionKey(item.question.getQuestionKey());
            row.setAnswer(item.answer);
            row.setMaxScore(item.link.getScore());
            row.setScore(item.score);
            row.setCorrect(item.correct);
            row.setJudgedBy(item.judgedBy);
            // 复合题把逐小题明细(JSON)存 feedback 列,历史回看靠它重建 subResults
            row.setFeedback(item.feedbackJson != null ? item.feedbackJson : item.feedback);
            attemptQuestionRepository.save(row);

            QuestionAttempt flow = new QuestionAttempt();
            flow.setUserId(attempt.getUserId());
            flow.setDomain(Question.DOMAIN_EXAM);
            flow.setQuestionKey(item.question.getQuestionKey());
            flow.setAnswer(item.answer.isEmpty() ? "(未作答)" : item.answer);
            flow.setCorrect(Boolean.TRUE.equals(item.correct));
            questionAttemptRepository.save(flow);

            results.add(new ExamApiDtos.ResultItem(
                    item.question.getId(),
                    item.question.getType(),
                    item.question.getPrompt(),
                    readOptions(item.question.getOptionsJson()),
                    item.answer,
                    item.question.getAnswer(),
                    item.correct,
                    item.score,
                    item.link.getScore(),
                    item.feedback,
                    item.question.getExplanation(),
                    item.judgedBy,
                    item.question.getMaterial(),
                    item.subResults,
                    readOptions(item.question.getWordBankJson())));
        }

        attempt.setStatus(ExamAttempt.STATUS_SUBMITTED);
        attempt.setSubmittedAt(submittedAt);
        attempt.setElapsedSeconds(elapsedSeconds);
        attempt.setOvertime(overtime);
        attempt.setProgressJson(null);
        attempt.setScore(total.setScale(2, RoundingMode.HALF_UP));
        attemptRepository.save(attempt);

        return new ExamApiDtos.SubmitResponse(
                attempt.getId(), paper.getId(), paper.getName(), ExamPaperService.tagLabel(paper.getTag()),
                attempt.getStatus(), modeOf(attempt), attempt.getScore(), attempt.getTotalScore(),
                overtime == 1, elapsedSeconds, submittedAt, results);
    }

    private void applyAiVerdict(AiTask task, ExamDtos.ExamGradeVerdict verdict) {
        if (task.sub == null) {
            applyAiItemVerdict(task.item, verdict);
            return;
        }
        applyAiSubVerdict(task, verdict);
    }

    private void applyAiItemVerdict(GradedItem item, ExamDtos.ExamGradeVerdict verdict) {
        if (item.judgedBy.equals(ExamAttemptQuestion.JUDGED_BY_AI) && item.correct != null) {
            return; // already settled (blank answer short-circuit)
        }
        if (verdict == null || verdict.score() == null) {
            item.score = BigDecimal.ZERO;
            item.correct = null;
            item.feedback = "AI 未返回本题评分，按 0 分计；可参考范文自评后重做一份。";
            return;
        }
        BigDecimal max = item.link.getScore();
        BigDecimal score = clampScore(verdict.score(), max);
        item.score = score;
        item.correct = score.compareTo(max.multiply(PASS_RATIO)) >= 0;
        item.feedback = aiComment(verdict, item.correct);
    }

    private void applyAiSubVerdict(AiTask task, ExamDtos.ExamGradeVerdict verdict) {
        List<ExamApiDtos.SubResult> results = new ArrayList<>(task.item.subResults);
        if (task.subIndex < 0 || task.subIndex >= results.size()) {
            return;
        }
        ExamApiDtos.SubResult old = results.get(task.subIndex);
        BigDecimal max = old.maxScore() == null ? BigDecimal.ZERO : old.maxScore();
        BigDecimal score;
        boolean correct;
        String feedback;
        if (verdict == null || verdict.score() == null) {
            score = BigDecimal.ZERO;
            correct = false;
            feedback = "AI 未返回本小题评分，按 0 分计。";
        } else {
            score = clampScore(verdict.score(), max);
            correct = max.signum() <= 0 || score.compareTo(max.multiply(PASS_RATIO)) >= 0;
            feedback = aiComment(verdict, correct);
        }
        results.set(task.subIndex, new ExamApiDtos.SubResult(
                old.stem(), old.options(), old.yourAnswer(), old.correctAnswer(),
                correct, score, max, old.explanation(), old.answerMode(),
                ExamAttemptQuestion.JUDGED_BY_AI, feedback));
        task.item.subResults = results;
    }

    private BigDecimal clampScore(Double raw, BigDecimal max) {
        BigDecimal score = BigDecimal.valueOf(raw).setScale(2, RoundingMode.HALF_UP);
        if (score.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        return score.compareTo(max) > 0 ? max : score;
    }

    private String aiComment(ExamDtos.ExamGradeVerdict verdict, boolean correct) {
        String comment = verdict.comment() == null ? "" : verdict.comment().strip();
        return comment.isEmpty()
                ? (correct ? "AI 判定达标。" : "AI 判定未达标，见解析。")
                : comment;
    }

    /**
     * Prepares a composite item's sub-results. Choice/fill sub-questions are
     * settled locally; non-blank OPEN sub-questions become one batch AI task.
     */
    private void prepareComposite(GradedItem item, List<AiTask> aiTasks) {
        List<ExamApiDtos.SubQuestion> subs = readSubQuestions(item.question.getSubQuestionsJson());
        List<String> bank = readOptions(item.question.getWordBankJson());
        List<String> given = parseUserAnswers(item.answer, subs.size());
        List<ExamApiDtos.SubResult> results = new ArrayList<>();
        boolean usesAi = false;
        for (int i = 0; i < subs.size(); i++) {
            ExamApiDtos.SubQuestion sub = subs.get(i);
            String userAnswer = given.get(i);
            List<String> options = sub.options() == null ? List.of() : sub.options();
            String mode = ExamAnswerMode.effective(
                    item.question.getType(), sub.answerMode(), options, bank);
            BigDecimal max = sub.score() == null ? BigDecimal.ZERO : sub.score();
            if (ExamAnswerMode.isOpen(mode)) {
                usesAi = true;
                if (userAnswer.isBlank()) {
                    String feedback = item.skipped
                            ? "已标记不会做，本题按 0 分计。"
                            : "未作答，本题按 0 分计。";
                    results.add(new ExamApiDtos.SubResult(
                            sub.stem(), options, userAnswer, sub.answer(), false,
                            BigDecimal.ZERO, max, sub.explanation(), mode,
                            ExamAttemptQuestion.JUDGED_BY_AI, feedback));
                } else {
                    results.add(new ExamApiDtos.SubResult(
                            sub.stem(), options, userAnswer, sub.answer(), false,
                            BigDecimal.ZERO, max, sub.explanation(), mode,
                            ExamAttemptQuestion.JUDGED_BY_AI, "待 AI 评分。"));
                    aiTasks.add(AiTask.sub(item, i, sub, userAnswer));
                }
                continue;
            }
            boolean correct = matchesSub(mode, sub, userAnswer);
            String feedback = correct ? "回答正确。"
                    : item.skipped ? "已标记不会做，本题按错题计。" : "回答错误，见解析。";
            results.add(new ExamApiDtos.SubResult(
                    sub.stem(), options, userAnswer, sub.answer(), correct,
                    correct ? max : BigDecimal.ZERO, max, sub.explanation(), mode,
                    ExamAttemptQuestion.JUDGED_BY_RULE, feedback));
        }
        item.subResults = results;
        item.judgedBy = usesAi ? ExamAttemptQuestion.JUDGED_BY_AI : ExamAttemptQuestion.JUDGED_BY_RULE;
    }

    /** Sums finalized sub-results and stores the per-sub breakdown for history review. */
    private void finalizeComposite(GradedItem item) {
        List<ExamApiDtos.SubResult> results = item.subResults;
        BigDecimal score = BigDecimal.ZERO;
        int rightCount = 0;
        boolean anyAi = false;
        List<BreakdownLine> breakdown = new ArrayList<>();
        for (ExamApiDtos.SubResult result : results) {
            BigDecimal earned = result.score() == null ? BigDecimal.ZERO : result.score();
            BigDecimal max = result.maxScore() == null ? BigDecimal.ZERO : result.maxScore();
            score = score.add(earned);
            if (result.correct()) {
                rightCount++;
            }
            if (ExamAttemptQuestion.JUDGED_BY_AI.equals(result.judgedBy())) {
                anyAi = true;
            }
            breakdown.add(new BreakdownLine(
                    result.correct(), earned, result.judgedBy(), result.feedback()));
        }
        item.score = score.setScale(2, RoundingMode.HALF_UP);
        item.correct = !results.isEmpty() && rightCount == results.size();
        item.judgedBy = anyAi ? ExamAttemptQuestion.JUDGED_BY_AI : ExamAttemptQuestion.JUDGED_BY_RULE;
        item.feedback = compositeSummary(results);
        try {
            item.feedbackJson = objectMapper.writeValueAsString(new CompositeBreakdown(breakdown));
        } catch (Exception ex) {
            item.feedbackJson = null;
        }
    }

    /** 历史回看:question 定义 + 用户答案数组 + feedback 明细 → 逐小题结果。 */
    private List<ExamApiDtos.SubResult> buildSubResults(Question question, String userAnswersJson,
                                                        String feedbackJson) {
        List<ExamApiDtos.SubQuestion> subs = readSubQuestions(question.getSubQuestionsJson());
        if (subs.isEmpty()) {
            return List.of();
        }
        List<String> bank = readOptions(question.getWordBankJson());
        List<String> given = parseUserAnswers(userAnswersJson, subs.size());
        List<BreakdownLine> breakdown = readBreakdown(feedbackJson, subs.size());
        List<ExamApiDtos.SubResult> results = new ArrayList<>();
        for (int i = 0; i < subs.size(); i++) {
            ExamApiDtos.SubQuestion sub = subs.get(i);
            List<String> options = sub.options() == null ? List.of() : sub.options();
            String mode = ExamAnswerMode.effective(
                    question.getType(), sub.answerMode(), options, bank);
            BreakdownLine line = breakdown.get(i);
            BigDecimal max = sub.score() == null ? BigDecimal.ZERO : sub.score();
            String judgedBy = line.judgedBy() == null
                    ? ExamAttemptQuestion.JUDGED_BY_RULE : line.judgedBy();
            results.add(new ExamApiDtos.SubResult(
                    sub.stem(), options, given.get(i), sub.answer(), line.correct(),
                    line.score() == null ? BigDecimal.ZERO : line.score(), max,
                    sub.explanation(), mode, judgedBy,
                    line.feedback() == null ? "" : line.feedback()));
        }
        return results;
    }

    private List<BreakdownLine> readBreakdown(String feedbackJson, int expected) {
        List<BreakdownLine> lines = new ArrayList<>();
        if (feedbackJson != null && !feedbackJson.isBlank()) {
            try {
                CompositeBreakdown stored = objectMapper.readValue(feedbackJson, CompositeBreakdown.class);
                if (stored != null && stored.items() != null && stored.items().size() == expected) {
                    lines.addAll(stored.items());
                    return lines;
                }
            } catch (Exception ex) {
                // 明细列存的是人类可读文本(旧数据)或损坏:按全错兜底
            }
        }
        List<BreakdownLine> zeros = new ArrayList<>();
        for (int i = 0; i < expected; i++) {
            zeros.add(new BreakdownLine(false, BigDecimal.ZERO,
                    ExamAttemptQuestion.JUDGED_BY_RULE, ""));
        }
        return zeros;
    }

    private String compositeSummary(List<ExamApiDtos.SubResult> subResults) {
        long right = subResults.stream().filter(ExamApiDtos.SubResult::correct).count();
        return "答对 " + right + "/" + subResults.size() + " 个小题。";
    }

    /** 小题比对:选择类按选项/句框全文比对;填空题按 {@code ~} 变体比对。 */
    private boolean matchesSub(String mode, ExamApiDtos.SubQuestion sub, String given) {
        if (given == null || given.isBlank() || sub.answer() == null || sub.answer().isBlank()) {
            return false;
        }
        boolean choice = ExamAnswerMode.CHOICE.name().equals(mode)
                || ExamAnswerMode.BANK_CHOICE.name().equals(mode);
        if (choice) {
            return normalize(sub.answer()).equals(normalize(given));
        }
        String normalizedGiven = normalize(given);
        for (String variant : sub.answer().split(ANSWER_SEPARATOR)) {
            if (!variant.isBlank() && normalize(variant).equals(normalizedGiven)) {
                return true;
            }
        }
        return false;
    }

    private List<String> parseUserAnswers(String answer, int expected) {
        List<String> out = new ArrayList<>(java.util.Collections.nCopies(expected, ""));
        if (answer == null || answer.isBlank()) {
            return out;
        }
        try {
            List<String> raw = objectMapper.readValue(answer, new TypeReference<List<String>>() {
            });
            for (int i = 0; raw != null && i < Math.min(expected, raw.size()); i++) {
                out.set(i, raw.get(i) == null ? "" : raw.get(i));
            }
        } catch (Exception ex) {
            if (!out.isEmpty()) {
                out.set(0, answer);
            }
        }
        return out;
    }

    private List<ExamApiDtos.SubQuestion> readSubQuestions(String subQuestionsJson) {
        if (subQuestionsJson == null || subQuestionsJson.isBlank()) {
            return List.of();
        }
        try {
            List<ExamApiDtos.SubQuestion> subs = objectMapper.readValue(subQuestionsJson,
                    new TypeReference<List<ExamApiDtos.SubQuestion>>() {
                    });
            return subs == null ? List.of() : subs;
        } catch (Exception ex) {
            return List.of();
        }
    }

    /** Exact option comparison, tolerant of case and extra whitespace. */
    private boolean gradeObjective(Question question, String answer) {
        if (answer.isBlank()) {
            return false;
        }
        if ("FILL_BLANK".equalsIgnoreCase(question.getType())) {
            String given = normalize(answer);
            for (String variant : question.getAnswer().split(ANSWER_SEPARATOR)) {
                if (!variant.isBlank() && normalize(variant).equals(given)) {
                    return true;
                }
            }
            return false;
        }
        return normalize(question.getAnswer()).equals(normalize(answer));
    }

    private static String normalize(String value) {
        return value.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private List<String> readOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return List.of();
        }
        try {
            List<String> options = objectMapper.readValue(optionsJson, new TypeReference<List<String>>() {
            });
            return options == null ? List.of() : options;
        } catch (Exception ex) {
            return List.of();
        }
    }

    /** Mutable grading accumulator for one question of the submission. */
    private static final class GradedItem {
        private final ExamPaperQuestion link;
        private final Question question;
        private final String answer;
        private final boolean skipped;
        private BigDecimal score = BigDecimal.ZERO;
        private Boolean correct;
        private String judgedBy = ExamAttemptQuestion.JUDGED_BY_RULE;
        private String feedback = "";
        /** 复合题逐小题明细(JSON,写入 exam_attempt_question.feedback)。 */
        private String feedbackJson;
        /** 复合题的即时判分结果(非复合题为空列表,直接进提交响应)。 */
        private List<ExamApiDtos.SubResult> subResults = List.of();

        private GradedItem(ExamPaperQuestion link, Question question, String answer, boolean skipped) {
            this.link = link;
            this.question = question;
            this.answer = answer;
            this.skipped = skipped;
        }
    }

    /** One AI-graded target: a whole subjective item or an OPEN sub-question. */
    private static final class AiTask {
        private final GradedItem item;
        private final int subIndex;
        private final ExamApiDtos.SubQuestion sub;
        private final String userAnswer;

        private AiTask(GradedItem item, int subIndex, ExamApiDtos.SubQuestion sub, String userAnswer) {
            this.item = item;
            this.subIndex = subIndex;
            this.sub = sub;
            this.userAnswer = userAnswer;
        }

        private static AiTask item(GradedItem item) {
            return new AiTask(item, -1, null, item.answer);
        }

        private static AiTask sub(GradedItem item, int index, ExamApiDtos.SubQuestion sub, String userAnswer) {
            return new AiTask(item, index, sub, userAnswer);
        }
    }

    /** exam_attempt_question.feedback 里存的复合题明细。 */
    private record CompositeBreakdown(List<BreakdownLine> items) {
    }

    private record BreakdownLine(boolean correct, BigDecimal score, String judgedBy, String feedback) {
    }
}
