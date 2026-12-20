package com.techenglish.exam;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionRepository;
import com.techenglish.question.QuestionType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Creates and edits exam questions. Saved questions are mutable in place: an
 * edit keeps the same question row, paper link and ordering, and only future
 * sittings see it. Existing attempts carry their own content snapshot.
 */
@Service
@RequiredArgsConstructor
public class ExamQuestionService {

    private final ExamPaperService paperService;
    private final ExamPaperQuestionRepository linkRepository;
    private final QuestionRepository questionRepository;
    private final ExamAttemptSnapshotService snapshotService;
    private final ObjectMapper objectMapper;

    /** Appends reviewed/manual questions in the order supplied. */
    @Transactional
    public ExamApiDtos.SaveResponse saveQuestions(Long userId, Long paperId,
                                                  ExamApiDtos.SaveQuestionsRequest request) {
        ExamPaper paper = paperService.requirePaper(userId, paperId);
        List<ExamApiDtos.DraftItem> items = request.questions();
        validateAll(items);
        snapshotService.freezeExistingAttempts(paperId);

        List<ExamPaperQuestion> live = linkRepository.findByExamPaperIdAndDeleted(paperId, 0);
        int nextSort = live.stream().mapToInt(link -> link.getSortOrder() == null ? 0 : link.getSortOrder())
                .max().orElse(-1) + 1;
        List<ExamPaperQuestion> links = new ArrayList<>();
        for (ExamApiDtos.DraftItem item : items) {
            Question question = new Question();
            question.setQuestionKey("exam-" + UUID.randomUUID());
            question.setDomain(Question.DOMAIN_EXAM);
            question.setSource("IMPORT");
            question.setSortOrder(nextSort);
            BigDecimal linkScore = applyContent(question, item);
            questionRepository.save(question);

            ExamPaperQuestion link = new ExamPaperQuestion();
            link.setExamPaperId(paperId);
            link.setQuestionId(question.getId());
            link.setScore(linkScore);
            link.setSortOrder(nextSort++);
            links.add(link);
        }
        linkRepository.saveAll(links);
        paperService.recomputeTotal(paper, linkRepository.findByExamPaperIdAndDeleted(paperId, 0));
        return new ExamApiDtos.SaveResponse(paperService.detail(userId, paperId), links.size());
    }

    @Transactional(readOnly = true)
    public ExamApiDtos.EditableQuestion editable(Long userId, Long paperId, Long questionId) {
        paperService.requirePaper(userId, paperId);
        ExamPaperQuestion link = requireLink(paperId, questionId);
        Question question = requireQuestion(questionId);
        return new ExamApiDtos.EditableQuestion(
                question.getId(),
                question.getType(),
                question.getPrompt(),
                readOptions(question.getOptionsJson()),
                question.getAnswer(),
                question.getExplanation() == null ? "" : question.getExplanation(),
                link.getScore(),
                question.getMaterial() == null ? "" : question.getMaterial(),
                readSubQuestions(question.getSubQuestionsJson()),
                readStringList(question.getWordBankJson()));
    }

    /** Updates content in place while preserving the question and link identities. */
    @Transactional
    public ExamApiDtos.PaperDetail update(Long userId, Long paperId, Long questionId,
                                          ExamApiDtos.QuestionUpdateRequest request) {
        ExamPaper paper = paperService.requirePaper(userId, paperId);
        ExamPaperQuestion link = requireLink(paperId, questionId);
        Question question = requireQuestion(questionId);

        String requestedType = ExamQuestionContent.normaliseType(request.type());
        if (requestedType == null || !requestedType.equals(question.getType())) {
            throw ApiException.badRequest("EXAM_TYPE_IMMUTABLE", "已保存题目的题型不可修改，请删除后重新新增");
        }
        ExamApiDtos.DraftItem item = new ExamApiDtos.DraftItem(
                null, request.type(), request.prompt(), request.options(), request.answer(),
                request.explanation(), request.score(), List.of(), request.material(),
                request.subQuestions(), request.wordBank());
        validateAll(List.of(item));

        snapshotService.freezeExistingAttempts(paperId);
        BigDecimal linkScore = applyContent(question, item);
        questionRepository.save(question);
        link.setScore(linkScore);
        linkRepository.save(link);
        paperService.recomputeTotal(paper, linkRepository.findByExamPaperIdAndDeleted(paperId, 0));
        return paperService.detail(userId, paperId);
    }

    private void validateAll(List<ExamApiDtos.DraftItem> items) {
        for (int i = 0; i < items.size(); i++) {
            List<String> errors = ExamQuestionContent.validate(items.get(i), true);
            if (!errors.isEmpty()) {
                throw ApiException.badRequest("EXAM_QUESTION_INVALID",
                        "第 " + (i + 1) + " 题：" + String.join("；", errors));
            }
        }
    }

    /**
     * Writes normalized content onto the question row and returns the paper's
     * score allocation for it. Composite scores always come from sub-questions.
     */
    private BigDecimal applyContent(Question question, ExamApiDtos.DraftItem item) {
        String type = ExamQuestionContent.normaliseType(item.type());
        question.setType(type);
        question.setPrompt(item.prompt() == null ? "" : item.prompt().strip());
        question.setOptionsJson(writeJson(ExamQuestionContent.questionableOptions(item)));
        question.setExplanation(item.explanation() == null || item.explanation().isBlank()
                ? null : item.explanation().strip());

        BigDecimal linkScore;
        if (QuestionType.isComposite(type)) {
            List<String> bank = ExamQuestionContent.cleanWordBank(item.wordBank());
            List<ExamApiDtos.SubQuestion> subs = ExamQuestionContent.normaliseSubQuestions(
                    type, item.subQuestions(), bank);
            question.setMaterial(item.material() == null ? null : item.material().strip());
            question.setWordBankJson(bank.isEmpty() ? null : writeJson(bank));
            question.setSubQuestionsJson(writeJson(subs));
            question.setAnswer(writeJson(subs.stream().map(ExamApiDtos.SubQuestion::answer).toList()));
            linkScore = subs.stream().map(ExamApiDtos.SubQuestion::score)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        } else {
            question.setMaterial(null);
            question.setWordBankJson(null);
            question.setSubQuestionsJson(null);
            question.setAnswer(ExamQuestionContent.normaliseAnswer(type, item.answer()));
            linkScore = item.score();
        }
        return linkScore;
    }

    private ExamPaperQuestion requireLink(Long paperId, Long questionId) {
        return linkRepository.findByExamPaperIdAndQuestionIdAndDeleted(paperId, questionId, 0)
                .orElseThrow(() -> ApiException.notFound("EXAM_QUESTION_NOT_FOUND", "该题不在这份试卷中"));
    }

    private Question requireQuestion(Long questionId) {
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> ApiException.notFound("EXAM_QUESTION_NOT_FOUND", "题目不存在"));
        if (question.getDeleted() == 1) {
            throw ApiException.notFound("EXAM_QUESTION_NOT_FOUND", "题目不存在");
        }
        return question;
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

    private List<String> readStringList(String json) {
        return readOptions(json);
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
