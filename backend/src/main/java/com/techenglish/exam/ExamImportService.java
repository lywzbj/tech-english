package com.techenglish.exam;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiGateway;
import com.techenglish.ai.ExamDtos;
import com.techenglish.ai.PromptRegistry;
import com.techenglish.common.ApiException;
import com.techenglish.common.document.DocumentContentExtractor;
import com.techenglish.common.document.DocumentExtractException;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionRepository;
import com.techenglish.question.QuestionType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Turns an uploaded .docx exam paper into bank questions. Two steps, matching
 * the review flow on the front end:
 *
 * <ol>
 *   <li>{@link #parseDraft} — text goes through {@link DocumentContentExtractor}
 *       (picked via the {@code supports} contract, so other formats can register
 *       later), gets split into section-sized chunks, and each chunk is sent to
 *       the exam-import AI purpose. The result is a validated draft with
 *       per-item warnings; <b>nothing is persisted here</b>.</li>
 *   <li>{@link #saveQuestions} — the learner-approved (possibly edited) list is
 *       re-validated, inserted into the unified {@code question} bank as
 *       domain {@code EXAM} rows and linked to the paper with score
 *       allocations.</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
public class ExamImportService {

    /**
     * AI call granularity for extracted paper text. Sized so a whole section
     * (reading passage + its questions + inline options) stays in ONE chunk —
     * splitting a passage from its questions makes the model drop or hallucinate
     * them. The 2200-char value was tuned to the old 3000-token output budget;
     * with the exam purpose's 20000-token budget there is ample headroom.
     */
    private static final int CHUNK_CHARS = 6000;
    /** Whole-paper text cap; roughly 10 A4 pages — bigger papers should be split before upload. */
    private static final int MAX_IMPORT_CHARS = 30_000;
    private static final BigDecimal DEFAULT_MCQ_SCORE = new BigDecimal("2");
    private static final BigDecimal DEFAULT_FILL_SCORE = BigDecimal.ONE;
    private static final BigDecimal DEFAULT_WRITING_SCORE = new BigDecimal("15");
    /** Per-blank default inside a cloze passage (每题1分). */
    private static final BigDecimal DEFAULT_CLOZE_SUB_SCORE = BigDecimal.ONE;
    /** Per-question default inside a reading passage (每题2分). */
    private static final BigDecimal DEFAULT_READING_SUB_SCORE = new BigDecimal("2");
    private static final Set<String> ALLOWED_TYPES =
            Set.of("MCQ", "TRUE_FALSE", "FILL_BLANK", "WRITING", "CLOZE", "READING");

    private final List<DocumentContentExtractor> extractors;
    private final ExamPaperService paperService;
    private final ExamPaperQuestionRepository linkRepository;
    private final QuestionRepository questionRepository;
    private final AiGateway aiGateway;
    private final PromptRegistry promptRegistry;
    private final ObjectMapper objectMapper;

    /** Extracts, asks the model per chunk and returns a reviewable draft. */
    public ExamApiDtos.ImportDraft parseDraft(Long userId, Long paperId, MultipartFile file) {
        ExamPaper paper = paperService.requirePaper(userId, paperId);
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("FILE_EMPTY", "请上传 Word 试卷文件（.docx）");
        }
        DocumentContentExtractor extractor = extractors.stream()
                .filter(candidate -> candidate.supports(file.getOriginalFilename()))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest("FILE_FORMAT_UNSUPPORTED",
                        "暂只支持 .docx 格式，.doc 请先用 Word 另存为 .docx"));
        if (!aiConfigured()) {
            throw ApiException.badRequest("AI_NOT_CONFIGURED", "当前为演示模式或尚未配置 AI，无法解析试卷，请配置 AI_API_KEY / AI_BASE_URL");
        }

        String text;
        try (InputStream input = file.getInputStream()) {
            text = extractor.extract(input);
        } catch (DocumentExtractException ex) {
            throw ApiException.badRequest("DOCX_PARSE_FAILED", ex.getMessage());
        } catch (IOException ex) {
            throw ApiException.badRequest("FILE_UNREADABLE", "读取上传文件失败，请重试");
        }
        if (text.length() > MAX_IMPORT_CHARS) {
            throw ApiException.badRequest("DOCX_TOO_LARGE",
                    "试卷文本约 " + text.length() + " 字符，超过上限 " + MAX_IMPORT_CHARS + "，请拆分后分别导入");
        }

        List<String> chunks = chunk(text);
        List<ExamApiDtos.DraftItem> drafts = new ArrayList<>();
        String provider = "";
        String model = "";
        String promptVersion = "";
        int tempId = 0;
        for (String chunk : chunks) {
            ExamDtos.ExamImportResponse response = aiGateway.parseExamQuestions(userId, Map.of(
                    "paperName", paper.getName(),
                    "content", chunk));
            provider = response.provider();
            model = response.model();
            promptVersion = response.promptVersion();
            for (ExamDtos.ExamImportQuestion item : response.questions()) {
                drafts.add(toDraftItem(tempId++, item));
            }
        }
        drafts = renumber(drafts);
        return new ExamApiDtos.ImportDraft(provider, model, promptVersion, text.length(),
                chunks.size(), drafts);
    }

    /** Persists the approved draft as bank questions and links them to the paper. */
    @Transactional
    public ExamApiDtos.SaveResponse saveQuestions(Long userId, Long paperId,
                                                  ExamApiDtos.SaveQuestionsRequest request) {
        ExamPaper paper = paperService.requirePaper(userId, paperId);
        List<ExamApiDtos.DraftItem> items = request.questions();
        for (int i = 0; i < items.size(); i++) {
            List<String> errors = validate(items.get(i), true);
            if (!errors.isEmpty()) {
                throw ApiException.badRequest("EXAM_QUESTION_INVALID",
                        "第 " + (i + 1) + " 题：" + String.join("；", errors));
            }
        }

        int nextSort = linkRepository.findByExamPaperIdAndDeleted(paperId, 0).size();
        List<Question> saved = new ArrayList<>();
        List<ExamPaperQuestion> links = new ArrayList<>();
        for (ExamApiDtos.DraftItem item : items) {
            Question question = new Question();
            question.setQuestionKey("exam-" + UUID.randomUUID());
            question.setDomain(Question.DOMAIN_EXAM);
            question.setType(normaliseType(item.type()));
            question.setPrompt(item.prompt() == null ? "" : item.prompt().strip());
            question.setOptionsJson(writeOptions(questionableOptions(item)));
            question.setExplanation(item.explanation() == null ? null : item.explanation().strip());
            question.setSource("IMPORT");
            question.setPromptVersion(promptRegistry.versionLabel("exam-import"));
            question.setSortOrder(nextSort++);

            BigDecimal linkScore;
            if (QuestionType.isComposite(question.getType())) {
                // 复合题:材料与小题落 JSON 列,answer 镜像小题答案(保持 NOT NULL);
                // 小节总分以 Σ小题分为准,不信任请求里的顶层 score。
                List<ExamApiDtos.SubQuestion> subs = item.subQuestions() == null
                        ? List.of() : item.subQuestions();
                question.setMaterial(item.material() == null ? null : item.material().strip());
                question.setSubQuestionsJson(writeJson(subs));
                question.setAnswer(writeJson(subs.stream().map(ExamApiDtos.SubQuestion::answer).toList()));
                linkScore = subs.stream().map(ExamApiDtos.SubQuestion::score)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
            } else {
                question.setAnswer(item.answer() == null ? "" : item.answer().strip());
                linkScore = item.score();
            }
            questionRepository.save(question);
            saved.add(question);

            ExamPaperQuestion link = new ExamPaperQuestion();
            link.setExamPaperId(paperId);
            link.setQuestionId(question.getId());
            link.setScore(linkScore);
            link.setSortOrder(question.getSortOrder());
            links.add(link);
        }
        linkRepository.saveAll(links);
        paperService.recomputeTotal(paper, linkRepository.findByExamPaperIdAndDeleted(paperId, 0));

        ExamApiDtos.PaperDetail detail = paperService.detail(userId, paperId);
        return new ExamApiDtos.SaveResponse(detail, saved.size());
    }

    /** Per-item issues shown on the review page (soft: kept in {@code warnings}). */
    List<String> validate(ExamApiDtos.DraftItem item, boolean strict) {
        List<String> issues = new ArrayList<>();
        String type = normaliseType(item.type());
        if (type == null) {
            issues.add("题型无效（可选 MCQ / TRUE_FALSE / FILL_BLANK / WRITING / CLOZE / READING）");
            return issues;
        }
        if (item.prompt() == null || item.prompt().isBlank()) {
            issues.add("题干为空");
        }
        boolean composite = QuestionType.isComposite(type);
        if (!composite && (item.score() == null || item.score().compareTo(BigDecimal.ZERO) <= 0
                || item.score().compareTo(new BigDecimal("100")) > 0)) {
            issues.add("分值需在 0.5–100 之间");
        }
        boolean blankishAnswer = item.answer() == null || item.answer().isBlank();
        switch (type) {
            case "MCQ" -> {
                List<String> options = cleanOptions(item.options());
                if (options.size() < 2) {
                    issues.add("选择题至少需要 2 个选项");
                } else if (blankishAnswer) {
                    issues.add("缺少正确答案");
                } else if (options.stream().noneMatch(option -> sameText(option, item.answer()))) {
                    issues.add("正确答案必须是选项之一");
                }
                if (options.size() != 4) {
                    issues.add((strict ? "选择题应有 4 个选项，当前 " : "选择题通常 4 个选项，当前 ") + options.size() + " 个");
                }
            }
            case "TRUE_FALSE" -> {
                if (blankishAnswer) {
                    issues.add("判断题缺少答案");
                } else if (!sameText(item.answer(), "TRUE") && !sameText(item.answer(), "FALSE")) {
                    issues.add("判断题答案只能是 TRUE 或 FALSE");
                }
            }
            case "FILL_BLANK" -> {
                if (blankishAnswer) {
                    issues.add("填空题缺少参考答案");
                }
                if (item.prompt() != null && countBlanks(item.prompt()) >= 2) {
                    issues.add("题干疑似包含多个空，建议拆成每题一空");
                }
            }
            case "WRITING" -> {
                if (blankishAnswer) {
                    issues.add("写作题需要一份参考范文用于 AI 评分");
                }
            }
            case "CLOZE", "READING" -> issues.addAll(validateComposite(item, strict));
            default -> {
            }
        }
        return issues;
    }

    /** 复合题:材料非空、小题齐全、小题答案与选项自洽;小节总分以 Σ小题分为准。 */
    private List<String> validateComposite(ExamApiDtos.DraftItem item, boolean strict) {
        List<String> issues = new ArrayList<>();
        if (item.material() == null || item.material().isBlank()) {
            issues.add("复合题缺少共享材料（短文/文章原文）");
        }
        List<ExamApiDtos.SubQuestion> subs = item.subQuestions() == null ? List.of() : item.subQuestions();
        if (subs.isEmpty()) {
            issues.add("复合题至少需要 1 个小题");
            return issues;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < subs.size(); i++) {
            ExamApiDtos.SubQuestion sub = subs.get(i);
            String label = "第 " + (i + 1) + " 小题";
            if (sub == null) {
                issues.add(label + "为空");
                continue;
            }
            boolean subAnswerBlank = sub.answer() == null || sub.answer().isBlank();
            if (subAnswerBlank) {
                issues.add(label + "缺少答案");
            }
            List<String> options = cleanOptions(sub.options());
            if (!options.isEmpty() && options.size() < 2) {
                issues.add(label + "有选项但不足 2 个");
            } else if (!options.isEmpty() && !subAnswerBlank
                    && options.stream().noneMatch(option -> sameText(option, sub.answer()))) {
                issues.add(label + "的答案必须是其选项之一");
            }
            if (sub.score() == null || sub.score().compareTo(BigDecimal.ZERO) <= 0
                    || sub.score().compareTo(new BigDecimal("100")) > 0) {
                issues.add(label + "分值无效");
            } else {
                sum = sum.add(sub.score());
            }
        }
        if (sum.compareTo(new BigDecimal("100")) > 0) {
            issues.add("各小题分值之和超过 100 分");
        }
        if (!strict && item.score() != null && item.score().compareTo(sum) != 0) {
            issues.add("小节总分按小题之和重算为 " + sum.stripTrailingZeros().toPlainString() + " 分");
        }
        return issues;
    }

    private static List<String> cleanOptions(List<String> options) {
        return options == null ? List.of() : options.stream()
                .filter(option -> option != null && !option.isBlank()).toList();
    }

    /** Draft items the model produced with unknown types survive for editing, not for grading. */
    private ExamApiDtos.DraftItem toDraftItem(int tempId, ExamDtos.ExamImportQuestion item) {
        String normalised = normaliseType(item.type());
        String type = normalised != null ? normalised
                : (item.options() != null && item.options().size() >= 2 ? "MCQ" : "FILL_BLANK");
        boolean composite = QuestionType.isComposite(type);
        List<ExamApiDtos.SubQuestion> subs = composite
                ? normaliseSubQuestions(item.subQuestions(), type) : List.of();
        // 复合题小节分 = Σ小题分;小题缺失时退回普通题默认分(反正会被校验标红)。
        BigDecimal score = composite && !subs.isEmpty()
                ? subs.stream().map(ExamApiDtos.SubQuestion::score).reduce(BigDecimal.ZERO, BigDecimal::add)
                : defaultScore(item.suggestedScore(), type);
        ExamApiDtos.DraftItem draft = new ExamApiDtos.DraftItem(
                tempId,
                type,
                item.prompt() == null ? "" : item.prompt().strip(),
                item.options() == null ? List.of() : item.options(),
                item.answer() == null ? "" : item.answer().strip(),
                item.explanation() == null ? "" : item.explanation().strip(),
                score,
                List.of(),
                item.material() == null ? "" : item.material().strip(),
                subs);
        return new ExamApiDtos.DraftItem(draft.tempId(), draft.type(), draft.prompt(),
                draft.options(), draft.answer(), draft.explanation(), draft.score(),
                validate(draft, false), draft.material(), draft.subQuestions());
    }

    /** Strips model noise out of sub-questions and backfills per-blank default scores. */
    private List<ExamApiDtos.SubQuestion> normaliseSubQuestions(
            List<ExamDtos.ExamSubQuestion> raw, String type) {
        if (raw == null) {
            return List.of();
        }
        BigDecimal fallback = "CLOZE".equals(type) ? DEFAULT_CLOZE_SUB_SCORE : DEFAULT_READING_SUB_SCORE;
        List<ExamApiDtos.SubQuestion> subs = new ArrayList<>();
        for (ExamDtos.ExamSubQuestion sub : raw) {
            if (sub == null) {
                continue;
            }
            subs.add(new ExamApiDtos.SubQuestion(
                    sub.stem() == null ? "" : sub.stem().strip(),
                    cleanOptions(sub.options()).stream().map(String::strip).toList(),
                    sub.answer() == null ? "" : sub.answer().strip(),
                    sub.explanation() == null ? "" : sub.explanation().strip(),
                    sub.suggestedScore() != null && sub.suggestedScore() > 0
                            ? BigDecimal.valueOf(sub.suggestedScore()) : fallback));
        }
        return subs;
    }

    private List<ExamApiDtos.DraftItem> renumber(List<ExamApiDtos.DraftItem> drafts) {
        List<ExamApiDtos.DraftItem> renumbered = new ArrayList<>();
        for (int i = 0; i < drafts.size(); i++) {
            ExamApiDtos.DraftItem item = drafts.get(i);
            renumbered.add(new ExamApiDtos.DraftItem(i, item.type(), item.prompt(), item.options(),
                    item.answer(), item.explanation(), item.score(), item.warnings(),
                    item.material(), item.subQuestions()));
        }
        return renumbered;
    }

    private List<String> questionableOptions(ExamApiDtos.DraftItem item) {
        String type = normaliseType(item.type());
        if ("MCQ".equals(type)) {
            return item.options() == null ? List.of()
                    : item.options().stream().filter(option -> option != null && !option.isBlank())
                            .map(String::strip).toList();
        }
        if ("TRUE_FALSE".equals(type)) {
            return List.of("TRUE", "FALSE");
        }
        return List.of();
    }

    private BigDecimal defaultScore(Integer suggested, String type) {
        if (suggested != null && suggested > 0) {
            return BigDecimal.valueOf(suggested);
        }
        return switch (type == null ? "" : type) {
            case "FILL_BLANK" -> DEFAULT_FILL_SCORE;
            case "WRITING" -> DEFAULT_WRITING_SCORE;
            default -> DEFAULT_MCQ_SCORE;
        };
    }

    /** Splits at line boundaries into blocks of at most {@link #CHUNK_CHARS} characters. */
    static List<String> chunk(String text) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : text.split("\n")) {
            if (!current.isEmpty() && current.length() + line.length() + 1 > CHUNK_CHARS) {
                chunks.add(current.toString());
                current.setLength(0);
            }
            if (!current.isEmpty()) {
                current.append('\n');
            }
            current.append(line);
        }
        if (!current.isEmpty()) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    private boolean aiConfigured() {
        var status = aiGateway.status();
        return status.configured() && !"mock".equalsIgnoreCase(status.provider());
    }

    static String normaliseType(String type) {
        if (type == null) {
            return null;
        }
        String upper = type.trim().toUpperCase(Locale.ROOT);
        return ALLOWED_TYPES.contains(upper) ? upper : null;
    }

    private static int countBlanks(String prompt) {
        int count = 0;
        int from = 0;
        while ((from = prompt.indexOf("___", from)) >= 0) {
            count++;
            from += 3;
        }
        return count;
    }

    private static boolean sameText(String left, String right) {
        return left != null && right != null && left.strip().equalsIgnoreCase(right.strip());
    }

    private String writeOptions(List<String> options) {
        try {
            return objectMapper.writeValueAsString(options);
        } catch (Exception ex) {
            return "[]";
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
