package com.techenglish.exam;

import com.techenglish.ai.AiGateway;
import com.techenglish.ai.ExamDtos;
import com.techenglish.common.ApiException;
import com.techenglish.common.document.DocumentContentExtractor;
import com.techenglish.common.document.DocumentExtractException;
import com.techenglish.question.QuestionType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Turns an uploaded Word file or Markdown text into a reviewable question
 * draft. Text goes through the registered {@link DocumentContentExtractor}
 * (when uploaded as a file), is split into section-sized chunks and sent to the
 * exam-import AI purpose. The draft is validated and carries per-item warnings;
 * <b>nothing is persisted here</b>. Confirmed drafts are written by
 * {@link ExamQuestionService}.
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
    private final List<DocumentContentExtractor> extractors;
    private final ExamPaperService paperService;
    private final AiGateway aiGateway;

    /** Extracts an uploaded Word/Markdown file, asks the model per chunk and returns a reviewable draft. */
    public ExamApiDtos.ImportDraft parseDraft(Long userId, Long paperId, MultipartFile file) {
        ExamPaper paper = paperService.requirePaper(userId, paperId);
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("FILE_EMPTY", "请上传 Word 或 Markdown 试卷文件");
        }
        DocumentContentExtractor extractor = extractors.stream()
                .filter(candidate -> candidate.supports(file.getOriginalFilename()))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest("FILE_FORMAT_UNSUPPORTED",
                        "支持 .docx、.md、.markdown；旧版 .doc 请先用 Word 另存为 .docx"));
        requireAi();

        String text;
        try (InputStream input = file.getInputStream()) {
            text = extractor.extract(input);
        } catch (DocumentExtractException ex) {
            throw ApiException.badRequest("DOCUMENT_PARSE_FAILED", ex.getMessage());
        } catch (IOException ex) {
            throw ApiException.badRequest("FILE_UNREADABLE", "读取上传文件失败，请重试");
        }
        return parseText(paper, userId, text);
    }

    /** Parses Markdown authored or pasted in the browser; persists nothing. */
    public ExamApiDtos.ImportDraft parseMarkdownDraft(Long userId, Long paperId, String markdown) {
        ExamPaper paper = paperService.requirePaper(userId, paperId);
        if (markdown == null || markdown.isBlank()) {
            throw ApiException.badRequest("MARKDOWN_EMPTY", "请先填写 Markdown 题目内容");
        }
        requireAi();
        return parseText(paper, userId, markdown.strip());
    }

    private ExamApiDtos.ImportDraft parseText(ExamPaper paper, Long userId, String text) {
        if (text.length() > MAX_IMPORT_CHARS) {
            throw ApiException.badRequest("IMPORT_TOO_LARGE",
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

    private void requireAi() {
        if (!aiConfigured()) {
            throw ApiException.badRequest("AI_NOT_CONFIGURED",
                    "当前为演示模式或尚未配置 AI，无法解析试卷，请配置 AI_API_KEY / AI_BASE_URL；也可以直接新增题目");
        }
    }

    /** Per-item issues shown on the review page (soft: kept in {@code warnings}). */
    List<String> validate(ExamApiDtos.DraftItem item, boolean strict) {
        return ExamQuestionContent.validate(item, strict);
    }

    private ExamApiDtos.DraftItem toDraftItem(int tempId, ExamDtos.ExamImportQuestion item) {
        String normalised = ExamQuestionContent.normaliseType(item.type());
        String type = normalised != null ? normalised
                : (item.options() != null && item.options().size() >= 2 ? "MCQ" : "FILL_BLANK");
        boolean composite = QuestionType.isComposite(type);
        List<String> bank = composite
                ? normaliseWordBank(type, item.wordBank()) : List.of();
        List<ExamApiDtos.SubQuestion> subs = composite
                ? normaliseSubQuestions(item.subQuestions(), type, bank) : List.of();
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
                subs,
                bank);
        return new ExamApiDtos.DraftItem(draft.tempId(), draft.type(), draft.prompt(),
                draft.options(), draft.answer(), draft.explanation(), draft.score(),
                validate(draft, false), draft.material(), draft.subQuestions(), draft.wordBank());
    }

    /** Strips model noise out of sub-questions and backfills per-blank default scores. */
    private List<ExamApiDtos.SubQuestion> normaliseSubQuestions(
            List<ExamDtos.ExamSubQuestion> raw, String type, List<String> wordBank) {
        if (raw == null) {
            return List.of();
        }
        BigDecimal fallback = "READING".equals(type)
                ? DEFAULT_READING_SUB_SCORE : DEFAULT_CLOZE_SUB_SCORE;
        List<ExamApiDtos.SubQuestion> subs = new ArrayList<>();
        for (ExamDtos.ExamSubQuestion sub : raw) {
            if (sub == null) {
                continue;
            }
            String answer = sub.answer() == null ? "" : sub.answer().strip();
            if ("DIALOGUE".equals(type) && !wordBank.isEmpty()) {
                answer = resolveDialogueLetter(answer, wordBank);
            }
            subs.add(new ExamApiDtos.SubQuestion(
                    sub.stem() == null ? "" : sub.stem().strip(),
                    ExamQuestionContent.cleanOptions(sub.options()).stream().map(String::strip).toList(),
                    answer,
                    sub.explanation() == null ? "" : sub.explanation().strip(),
                    sub.suggestedScore() != null && sub.suggestedScore() > 0
                            ? BigDecimal.valueOf(sub.suggestedScore()) : fallback,
                    sub.answerMode()));
        }
        return ExamQuestionContent.normaliseSubQuestions(type, subs, wordBank);
    }

    /** Dialogue banks may still arrive as "A. sentence" despite the prompt. */
    private static List<String> normaliseWordBank(String type, List<String> raw) {
        List<String> bank = ExamQuestionContent.cleanWordBank(raw);
        if ("WORD_FORM".equals(type)) {
            // 方框偶尔被模型整行吐成一个字符串（"her，eight，meet"），按分隔符拆开。
            return bank.stream()
                    .flatMap(entry -> List.of(entry.split("[,，、;；]")).stream())
                    .map(String::strip)
                    .filter(entry -> !entry.isBlank())
                    .toList();
        }
        if (!"DIALOGUE".equals(type)) {
            return bank;
        }
        return bank.stream()
                .map(entry -> entry.replaceFirst("^\\s*[A-Ga-g]\\s*[.、．:：)）]\\s*", "").strip())
                .filter(entry -> !entry.isBlank())
                .toList();
    }

    /** If the key says "A" while the bank stores sentences, map the letter to its sentence. */
    private static String resolveDialogueLetter(String answer, List<String> bank) {
        if (answer.length() != 1) {
            return answer;
        }
        char ch = Character.toUpperCase(answer.charAt(0));
        if (ch < 'A' || ch > 'G') {
            return answer;
        }
        int index = ch - 'A';
        return index < bank.size() ? bank.get(index) : answer;
    }

    private List<ExamApiDtos.DraftItem> renumber(List<ExamApiDtos.DraftItem> drafts) {
        List<ExamApiDtos.DraftItem> renumbered = new ArrayList<>();
        for (int i = 0; i < drafts.size(); i++) {
            ExamApiDtos.DraftItem item = drafts.get(i);
            renumbered.add(new ExamApiDtos.DraftItem(i, item.type(), item.prompt(), item.options(),
                    item.answer(), item.explanation(), item.score(), item.warnings(),
                    item.material(), item.subQuestions(), item.wordBank()));
        }
        return renumbered;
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

}
