package com.techenglish.exam;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Keeps a sitting's question content stable while the live paper remains
 * editable. This is an attempt snapshot, not a question version: the question
 * row is still updated in place for future sittings.
 */
@Service
@RequiredArgsConstructor
public class ExamAttemptSnapshotService {

    private final ExamAttemptRepository attemptRepository;
    private final ExamAttemptQuestionRepository attemptQuestionRepository;
    private final ExamPaperQuestionRepository linkRepository;
    private final QuestionRepository questionRepository;
    private final ObjectMapper objectMapper;

    /** Freezes existing sittings before the paper's live questions change. */
    public void freezeExistingAttempts(Long paperId) {
        List<ExamAttempt> attempts = attemptRepository.findByExamPaperIdAndDeleted(paperId, 0);
        if (attempts.isEmpty()) {
            return;
        }
        for (ExamAttempt attempt : attempts) {
            if (attempt.getQuestionSnapshotJson() != null && !attempt.getQuestionSnapshotJson().isBlank()) {
                continue;
            }
            List<ExamAttemptQuestion> rows =
                    attemptQuestionRepository.findByAttemptIdAndDeletedOrderByIdAsc(attempt.getId(), 0);
            List<ExamQuestionSnapshot> snapshots = rows.isEmpty()
                    ? snapshotsFromCurrentPaper(paperId)
                    : snapshotsFromRows(rows);
            attempt.setQuestionSnapshotJson(serialize(snapshots));
            attemptRepository.save(attempt);
        }
    }

    public List<ExamQuestionSnapshot> snapshotsFromCurrentPaper(Long paperId) {
        List<ExamPaperQuestion> links =
                linkRepository.findByExamPaperIdAndDeletedOrderBySortOrderAsc(paperId, 0);
        return snapshotsForLinks(links);
    }

    public List<ExamQuestionSnapshot> snapshotsForLinks(List<ExamPaperQuestion> links) {
        if (links.isEmpty()) {
            return List.of();
        }
        Map<Long, Question> questions = questionRepository.findAllById(
                        links.stream().map(ExamPaperQuestion::getQuestionId).toList())
                .stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        List<ExamQuestionSnapshot> snapshots = new ArrayList<>();
        for (ExamPaperQuestion link : links) {
            Question question = questions.get(link.getQuestionId());
            if (question == null || question.getDeleted() == 1) {
                continue;
            }
            snapshots.add(snapshotOf(question, link.getScore()));
        }
        return snapshots;
    }

    public String serialize(List<ExamQuestionSnapshot> snapshots) {
        try {
            return objectMapper.writeValueAsString(snapshots);
        } catch (Exception ex) {
            throw ApiException.badRequest("EXAM_SNAPSHOT_FAILED", "保存作答题目快照失败，请重试");
        }
    }

    public List<ExamQuestionSnapshot> read(ExamAttempt attempt) {
        String json = attempt.getQuestionSnapshotJson();
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<ExamQuestionSnapshot> snapshots = objectMapper.readValue(json,
                    new TypeReference<List<ExamQuestionSnapshot>>() {
                    });
            return snapshots == null ? List.of() : snapshots;
        } catch (Exception ex) {
            return List.of();
        }
    }

    /** Rebuilds a transient question for the existing rule grader / result views. */
    public Question toQuestion(ExamQuestionSnapshot snapshot) {
        Question question = new Question();
        question.setId(snapshot.questionId());
        question.setQuestionKey(snapshot.questionKey());
        question.setDomain(Question.DOMAIN_EXAM);
        question.setType(snapshot.type());
        question.setPrompt(snapshot.prompt());
        question.setOptionsJson(writeJson(snapshot.options() == null ? List.of() : snapshot.options()));
        question.setAnswer(snapshot.answer() == null ? "" : snapshot.answer());
        question.setExplanation(snapshot.explanation());
        question.setMaterial(snapshot.material());
        question.setWordBankJson(writeJson(snapshot.wordBank() == null ? List.of() : snapshot.wordBank()));
        question.setSubQuestionsJson(writeJson(snapshot.subQuestions() == null ? List.of() : snapshot.subQuestions()));
        return question;
    }

    private List<ExamQuestionSnapshot> snapshotsFromRows(List<ExamAttemptQuestion> rows) {
        Map<Long, Question> questions = questionRepository.findAllById(
                        rows.stream().map(ExamAttemptQuestion::getQuestionId).toList())
                .stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        List<ExamQuestionSnapshot> snapshots = new ArrayList<>();
        for (ExamAttemptQuestion row : rows) {
            Question question = questions.get(row.getQuestionId());
            if (question == null) {
                continue;
            }
            snapshots.add(snapshotOf(question, row.getMaxScore()));
        }
        return snapshots;
    }

    private ExamQuestionSnapshot snapshotOf(Question question, BigDecimal maxScore) {
        return new ExamQuestionSnapshot(
                question.getId(),
                question.getQuestionKey(),
                question.getType(),
                question.getPrompt(),
                readOptions(question.getOptionsJson()),
                question.getAnswer(),
                question.getExplanation(),
                question.getMaterial(),
                readSubQuestions(question.getSubQuestionsJson()),
                maxScore,
                readOptions(question.getWordBankJson()));
    }

    private List<String> readOptions(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> options = objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
            return options == null ? List.of() : options;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<ExamApiDtos.SubQuestion> readSubQuestions(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<ExamApiDtos.SubQuestion> subs = objectMapper.readValue(json,
                    new TypeReference<List<ExamApiDtos.SubQuestion>>() {
                    });
            return subs == null ? List.of() : subs;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }
}
