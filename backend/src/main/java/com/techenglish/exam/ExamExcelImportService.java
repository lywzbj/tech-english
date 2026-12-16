package com.techenglish.exam;

import com.techenglish.common.ApiException;
import com.techenglish.question.QuestionType;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Excel question import for exam papers — no AI involved.
 *
 * <p>The backend generates a fixed two-sheet template ({@code 题目} and
 * {@code 小题}). Uploads are validated strictly against the template headers
 * first; every row/cell problem is collected and returned together, and only
 * an error-free workbook becomes an {@link ExamApiDtos.ImportDraft} for the
 * existing review-and-save flow.
 */
@Service
public class ExamExcelImportService {

    static final String SHEET_QUESTIONS = "题目";
    static final String SHEET_SUBS = "小题";
    private static final String SHEET_GUIDE = "填写说明";

    static final List<String> QUESTION_HEADERS = List.of(
            "题号", "题型", "题干", "选项A", "选项B", "选项C", "选项D",
            "答案", "解析", "分值", "材料");
    static final List<String> SUB_HEADERS = List.of(
            "大题号", "小题序号", "小题干", "选项A", "选项B", "选项C", "选项D",
            "答案", "解析", "分值");

    private static final List<String> TYPE_CODES = List.of(
            "MCQ", "TRUE_FALSE", "FILL_BLANK", "WRITING", "CLOZE", "READING");
    private static final String[] OPTION_LETTERS = {"A", "B", "C", "D"};
    private static final BigDecimal MIN_SCORE = new BigDecimal("0.5");
    private static final BigDecimal MAX_SCORE = new BigDecimal("100");
    private static final int MAX_QUESTION_ROWS = 2000;
    private static final int MAX_SUB_ROWS = 5000;
    private static final String XLSX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final ExamPaperService paperService;

    public ExamExcelImportService(ExamPaperService paperService) {
        this.paperService = paperService;
    }

    /** Result of reading an uploaded workbook; exactly one of draft/errors is populated. */
    public record ParseResult(ExamApiDtos.ImportDraft draft, List<ExamApiDtos.ExcelImportError> errors) {
        public boolean hasErrors() {
            return !errors.isEmpty();
        }
    }

    /** Builds the downloadable .xlsx template with headers, styles, type dropdown and a guide sheet. */
    public byte[] template() {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = headerStyle(workbook);
            CellStyle wrapStyle = wrapStyle(workbook);
            CellStyle titleStyle = titleStyle(workbook);
            CellStyle sectionStyle = sectionStyle(workbook);

            Sheet questions = workbook.createSheet(SHEET_QUESTIONS);
            writeDataSheet(questions, QUESTION_HEADERS, headerStyle,
                    new int[]{12, 16, 46, 22, 22, 22, 22, 20, 36, 10, 48});
            addTypeValidation(questions);

            Sheet subs = workbook.createSheet(SHEET_SUBS);
            writeDataSheet(subs, SUB_HEADERS, headerStyle,
                    new int[]{12, 12, 40, 20, 20, 20, 20, 20, 30, 10});

            buildGuideSheet(workbook, wrapStyle, titleStyle, sectionStyle);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("生成 Excel 导入模板失败", ex);
        }
    }

    public static String contentType() {
        return XLSX_CONTENT_TYPE;
    }

    /** Parses an uploaded .xlsx without touching AI; returns all validation problems or a draft. */
    public ParseResult parseDraft(Long userId, Long paperId, MultipartFile file) {
        paperService.requirePaper(userId, paperId);
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("FILE_EMPTY", "请上传 Excel 试卷文件（.xlsx）");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw ApiException.badRequest("EXCEL_FORMAT_UNSUPPORTED",
                    "仅支持 .xlsx 格式的 Excel 文件，请下载模板填写后上传");
        }
        Workbook workbook;
        try (InputStream input = file.getInputStream()) {
            workbook = WorkbookFactory.create(input);
        } catch (Exception ex) {
            throw ApiException.badRequest("EXCEL_PARSE_FAILED",
                    "Excel 文件解析失败，请确认文件未损坏且为 .xlsx 格式，并使用下载的模板填写");
        }
        try (workbook) {
            return parseWorkbook(workbook);
        } catch (IOException ex) {
            throw ApiException.badRequest("EXCEL_PARSE_FAILED", "读取 Excel 文件失败，请重试");
        }
    }

    ParseResult parseWorkbook(Workbook workbook) {
        Errors errors = new Errors();
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

        if (!validateHeaders(workbook, errors, formatter, evaluator)) {
            return new ParseResult(null, errors.list());
        }
        Sheet questions = workbook.getSheet(SHEET_QUESTIONS);
        Sheet subs = workbook.getSheet(SHEET_SUBS);
        if (questions.getLastRowNum() > MAX_QUESTION_ROWS) {
            errors.add(SHEET_QUESTIONS, null, null,
                    "题目行数超过上限 " + MAX_QUESTION_ROWS + " 行，请拆分后分别导入");
            return new ParseResult(null, errors.list());
        }
        if (subs.getLastRowNum() > MAX_SUB_ROWS) {
            errors.add(SHEET_SUBS, null, null,
                    "小题行数超过上限 " + MAX_SUB_ROWS + " 行，请拆分后分别导入");
            return new ParseResult(null, errors.list());
        }

        List<QuestionRow> questionRows = new ArrayList<>();
        Map<String, QuestionRow> byId = new LinkedHashMap<>();
        parseQuestionRows(questions, questionRows, byId, errors, formatter, evaluator);
        parseSubRows(subs, byId, errors, formatter, evaluator);
        validateCompositeRows(questionRows, errors);
        if (questionRows.isEmpty()) {
            errors.add(SHEET_QUESTIONS, null, null, "「" + SHEET_QUESTIONS + "」工作表中没有填写任何题目");
        }
        if (!errors.isEmpty()) {
            return new ParseResult(null, errors.list());
        }

        List<ExamApiDtos.DraftItem> drafts = buildDraft(questionRows);
        Errors safety = new Errors();
        verifyDraft(drafts, questionRows, safety);
        if (!safety.isEmpty()) {
            return new ParseResult(null, safety.list());
        }
        return new ParseResult(new ExamApiDtos.ImportDraft(
                "excel", "excel-template", "excel-v1", 0, 1, drafts), List.of());
    }

    // ---- header validation -------------------------------------------------

    private boolean validateHeaders(Workbook workbook, Errors errors,
                                    DataFormatter formatter, FormulaEvaluator evaluator) {
        validateSheetHeader(workbook.getSheet(SHEET_QUESTIONS), SHEET_QUESTIONS,
                QUESTION_HEADERS, errors, formatter, evaluator);
        validateSheetHeader(workbook.getSheet(SHEET_SUBS), SHEET_SUBS,
                SUB_HEADERS, errors, formatter, evaluator);
        return errors.isEmpty();
    }

    private void validateSheetHeader(Sheet sheet, String sheetName, List<String> expected,
                                     Errors errors, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (sheet == null) {
            errors.add(sheetName, 1, null,
                    "缺少工作表「" + sheetName + "」，请使用下载的模板填写");
            return;
        }
        Row header = sheet.getRow(0);
        for (int i = 0; i < expected.size(); i++) {
            String actual = cellText(header, i, formatter, evaluator);
            if (!expected.get(i).equals(actual)) {
                String actualLabel = actual.isEmpty() ? "空" : "「" + actual + "」";
                errors.add(sheetName, 1, columnName(i),
                        "第 " + (i + 1) + " 列表头应为「" + expected.get(i) + "」，当前为"
                                + actualLabel + "；请使用下载的模板且不要调整列顺序");
            }
        }
        int last = header == null ? -1 : header.getLastCellNum();
        for (int i = expected.size(); i < last; i++) {
            String actual = cellText(header, i, formatter, evaluator);
            if (!actual.isEmpty()) {
                errors.add(sheetName, 1, columnName(i),
                        "模板不包含该列（当前表头为「" + actual + "」），请删除多余列");
            }
        }
    }

    // ---- question rows -----------------------------------------------------

    private void parseQuestionRows(Sheet sheet, List<QuestionRow> rows, Map<String, QuestionRow> byId,
                                   Errors errors, DataFormatter formatter, FormulaEvaluator evaluator) {
        for (int r = 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (isBlankRow(row, QUESTION_HEADERS.size(), formatter, evaluator)) {
                continue;
            }
            QuestionRow parsed = parseQuestionRow(row, r + 1, errors, formatter, evaluator);
            rows.add(parsed);
            if (!parsed.id.isEmpty()) {
                if (byId.containsKey(parsed.id)) {
                    errors.add(SHEET_QUESTIONS, parsed.row, "A",
                            "题号「" + parsed.id + "」重复，请保证每题题号唯一");
                } else {
                    byId.put(parsed.id, parsed);
                }
            }
        }
    }

    private QuestionRow parseQuestionRow(Row row, int rowNum, Errors errors,
                                         DataFormatter formatter, FormulaEvaluator evaluator) {
        QuestionRow q = new QuestionRow(rowNum);
        q.id = cellText(row, 0, formatter, evaluator);
        if (q.id.isEmpty()) {
            errors.add(SHEET_QUESTIONS, rowNum, "A", "题号不能为空");
        }
        String rawType = cellText(row, 1, formatter, evaluator);
        q.type = parseType(rawType, rowNum, errors);
        q.prompt = cellText(row, 2, formatter, evaluator);
        if (q.prompt.isEmpty()) {
            errors.add(SHEET_QUESTIONS, rowNum, "C", "题干不能为空");
        }

        List<String> slots = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            slots.add(cellText(row, 3 + i, formatter, evaluator));
        }
        q.explanation = cellText(row, 8, formatter, evaluator);
        q.material = cellText(row, 10, formatter, evaluator);
        String answerRaw = cellText(row, 7, formatter, evaluator);
        String scoreRaw = cellText(row, 9, formatter, evaluator);
        if (q.type == null) {
            return q;
        }

        if (QuestionType.isComposite(q.type)) {
            q.score = parseScore(scoreRaw, SHEET_QUESTIONS, rowNum, "J", false, errors);
            int firstOption = firstNonBlank(slots);
            if (firstOption >= 0) {
                errors.add(SHEET_QUESTIONS, rowNum, columnName(3 + firstOption),
                        "复合题的选项请填写在「" + SHEET_SUBS + "」工作表中");
            }
            if (!answerRaw.isEmpty()) {
                errors.add(SHEET_QUESTIONS, rowNum, "H",
                        "复合题的答案请填写在「" + SHEET_SUBS + "」工作表中");
            }
            if (q.material.isEmpty()) {
                String label = "CLOZE".equals(q.type) ? "完形填空" : "阅读理解";
                errors.add(SHEET_QUESTIONS, rowNum, "K",
                        label + "缺少共享材料（短文/文章原文）");
            }
            q.answer = "";
            q.options = List.of();
            return q;
        }

        q.score = parseScore(scoreRaw, SHEET_QUESTIONS, rowNum, "J", true, errors);
        q.answer = "";
        q.options = List.of();
        if (!q.material.isEmpty()) {
            errors.add(SHEET_QUESTIONS, rowNum, "K",
                    "仅完形填空、阅读理解可以填写材料，请清空该单元格");
        }
        switch (q.type) {
            case "MCQ" -> {
                List<String> options = new ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    String option = slots.get(i);
                    if (option.isEmpty()) {
                        errors.add(SHEET_QUESTIONS, rowNum, columnName(3 + i),
                                "选择题需要填写 4 个选项，选项" + OPTION_LETTERS[i] + "为空");
                    } else {
                        options.add(option);
                    }
                }
                q.options = options;
                q.answer = resolveChoiceAnswer(answerRaw, slots, SHEET_QUESTIONS, rowNum, "H",
                        errors, "选择题");
            }
            case "TRUE_FALSE" -> {
                int firstOption = firstNonBlank(slots);
                if (firstOption >= 0) {
                    errors.add(SHEET_QUESTIONS, rowNum, columnName(3 + firstOption),
                            "判断题的选项固定为 TRUE/FALSE，请清空选项列");
                }
                q.answer = parseTrueFalseAnswer(answerRaw, rowNum, errors);
            }
            case "FILL_BLANK" -> {
                int firstOption = firstNonBlank(slots);
                if (firstOption >= 0) {
                    errors.add(SHEET_QUESTIONS, rowNum, columnName(3 + firstOption),
                            "填空题不需要填写选项，请清空选项列");
                }
                if (answerRaw.isEmpty()) {
                    errors.add(SHEET_QUESTIONS, rowNum, "H", "填空题缺少参考答案");
                } else {
                    q.answer = answerRaw;
                }
            }
            case "WRITING" -> {
                int firstOption = firstNonBlank(slots);
                if (firstOption >= 0) {
                    errors.add(SHEET_QUESTIONS, rowNum, columnName(3 + firstOption),
                            "写作题不需要填写选项，请清空选项列");
                }
                if (answerRaw.isEmpty()) {
                    errors.add(SHEET_QUESTIONS, rowNum, "H", "写作题需要参考范文");
                } else {
                    q.answer = answerRaw;
                }
            }
            default -> {
            }
        }
        return q;
    }

    private String parseType(String raw, int rowNum, Errors errors) {
        if (raw.isEmpty()) {
            errors.add(SHEET_QUESTIONS, rowNum, "B", "题型不能为空");
            return null;
        }
        String alias = switch (raw) {
            case "单选题", "单项选择", "选择题", "单选" -> "MCQ";
            case "判断题", "判断" -> "TRUE_FALSE";
            case "填空题", "填空" -> "FILL_BLANK";
            case "写作题", "写作", "书面表达" -> "WRITING";
            case "完形填空", "完形" -> "CLOZE";
            case "阅读理解", "阅读" -> "READING";
            default -> raw;
        };
        String normalized = ExamQuestionContent.normaliseType(alias);
        if (normalized == null) {
            errors.add(SHEET_QUESTIONS, rowNum, "B",
                    "题型无效，可选：MCQ / TRUE_FALSE / FILL_BLANK / WRITING / CLOZE / READING（或对应中文名）");
        }
        return normalized;
    }

    private String resolveChoiceAnswer(String raw, List<String> slots, String sheet, int rowNum,
                                       String column, Errors errors, String label) {
        if (raw.isEmpty()) {
            errors.add(sheet, rowNum, column, label + "缺少正确答案");
            return "";
        }
        if (raw.length() == 1) {
            char letter = Character.toUpperCase(raw.charAt(0));
            if (letter >= 'A' && letter <= 'D') {
                int index = letter - 'A';
                String option = slots.get(index);
                if (option.isEmpty()) {
                    errors.add(sheet, rowNum, column,
                            "答案字母 " + letter + " 对应的选项为空");
                    return "";
                }
                return option;
            }
        }
        for (String option : slots) {
            if (!option.isEmpty() && ExamQuestionContent.sameText(option, raw)) {
                return option;
            }
        }
        errors.add(sheet, rowNum, column,
                label + "的答案必须是选项之一（可填选项字母 A-D 或选项全文）");
        return "";
    }

    private String parseTrueFalseAnswer(String raw, int rowNum, Errors errors) {
        if (raw.isEmpty()) {
            errors.add(SHEET_QUESTIONS, rowNum, "H", "判断题缺少答案");
            return "";
        }
        String normalized = switch (raw.toUpperCase(Locale.ROOT)) {
            case "TRUE", "T", "正确", "对", "是", "√" -> "TRUE";
            case "FALSE", "F", "错误", "错", "否", "×" -> "FALSE";
            default -> null;
        };
        if (normalized == null) {
            errors.add(SHEET_QUESTIONS, rowNum, "H",
                    "判断题答案只能填写 TRUE 或 FALSE（或「正确」/「错误」）");
            return "";
        }
        return normalized;
    }

    // ---- sub-question rows -------------------------------------------------

    private void parseSubRows(Sheet sheet, Map<String, QuestionRow> byId, Errors errors,
                              DataFormatter formatter, FormulaEvaluator evaluator) {
        Set<String> seenIndexes = new HashSet<>();
        for (int r = 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (isBlankRow(row, SUB_HEADERS.size(), formatter, evaluator)) {
                continue;
            }
            parseSubRow(row, r + 1, byId, seenIndexes, errors, formatter, evaluator);
        }
    }

    private void parseSubRow(Row row, int rowNum, Map<String, QuestionRow> byId,
                             Set<String> seenIndexes, Errors errors,
                             DataFormatter formatter, FormulaEvaluator evaluator) {
        SubRow sub = new SubRow(rowNum);
        sub.parentId = cellText(row, 0, formatter, evaluator);
        if (sub.parentId.isEmpty()) {
            errors.add(SHEET_SUBS, rowNum, "A", "大题号不能为空");
        }
        String indexRaw = cellText(row, 1, formatter, evaluator);
        if (indexRaw.isEmpty()) {
            errors.add(SHEET_SUBS, rowNum, "B", "小题序号不能为空");
        } else {
            sub.index = parsePositiveInt(indexRaw);
            if (sub.index == null) {
                errors.add(SHEET_SUBS, rowNum, "B", "小题序号必须是正整数");
            } else if (!sub.parentId.isEmpty()) {
                String key = sub.parentId + "\u0000" + sub.index;
                if (!seenIndexes.add(key)) {
                    errors.add(SHEET_SUBS, rowNum, "B",
                            "同一大题下的小题序号「" + sub.index + "」重复");
                }
            }
        }

        sub.stem = cellText(row, 2, formatter, evaluator);
        if (sub.stem.isEmpty()) {
            errors.add(SHEET_SUBS, rowNum, "C", "小题干不能为空");
        }

        List<String> slots = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            slots.add(cellText(row, 3 + i, formatter, evaluator));
        }
        List<String> filled = slots.stream().filter(value -> !value.isEmpty()).toList();
        int count = filled.size();
        sub.options = filled;
        if (count == 1) {
            int blankIndex = firstBlank(slots);
            int columnIndex = blankIndex >= 0 ? 3 + blankIndex : 6;
            errors.add(SHEET_SUBS, rowNum, columnName(columnIndex),
                    "选择题型小题至少需要填写 2 个选项");
        }

        String answerRaw = cellText(row, 7, formatter, evaluator);
        if (answerRaw.isEmpty()) {
            errors.add(SHEET_SUBS, rowNum, "H", "小题缺少答案");
        } else if (count == 0) {
            sub.answer = answerRaw;
        } else {
            sub.answer = resolveChoiceAnswer(answerRaw, slots, SHEET_SUBS, rowNum, "H",
                    errors, "小题");
        }
        sub.explanation = cellText(row, 8, formatter, evaluator);
        sub.score = parseScore(cellText(row, 9, formatter, evaluator), SHEET_SUBS, rowNum, "J",
                true, errors);

        if (!sub.parentId.isEmpty()) {
            QuestionRow parent = byId.get(sub.parentId);
            if (parent == null) {
                errors.add(SHEET_SUBS, rowNum, "A",
                        "大题号「" + sub.parentId + "」在「" + SHEET_QUESTIONS + "」工作表中不存在");
            } else if (parent.type != null && !QuestionType.isComposite(parent.type)) {
                errors.add(SHEET_SUBS, rowNum, "A",
                        "大题号「" + sub.parentId + "」的题型不是完形填空或阅读理解，不能填写小题");
            } else if (parent.type != null) {
                parent.subs.add(sub);
            }
        }
    }

    private void validateCompositeRows(List<QuestionRow> rows, Errors errors) {
        for (QuestionRow q : rows) {
            if (q.type == null || !QuestionType.isComposite(q.type)) {
                continue;
            }
            if (q.subs.isEmpty()) {
                errors.add(SHEET_QUESTIONS, q.row, "A",
                        "复合题至少需要在「" + SHEET_SUBS + "」工作表中填写 1 个小题");
                continue;
            }
            boolean allScored = true;
            BigDecimal sum = BigDecimal.ZERO;
            for (SubRow sub : q.subs) {
                if (sub.score == null) {
                    allScored = false;
                    break;
                }
                sum = sum.add(sub.score);
            }
            if (!allScored) {
                continue;
            }
            if (sum.compareTo(MAX_SCORE) > 0) {
                errors.add(SHEET_QUESTIONS, q.row, "J", "各小题分值之和超过 100 分");
            }
            if (q.score != null && q.score.compareTo(sum) != 0) {
                errors.add(SHEET_QUESTIONS, q.row, "J",
                        "复合题总分按小题汇总为 " + plain(sum) + " 分，与填写的 "
                                + plain(q.score) + " 分不一致（该列可留空）");
            }
        }
    }

    // ---- draft construction ------------------------------------------------

    private List<ExamApiDtos.DraftItem> buildDraft(List<QuestionRow> rows) {
        List<ExamApiDtos.DraftItem> drafts = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            QuestionRow q = rows.get(i);
            boolean composite = q.type != null && QuestionType.isComposite(q.type);
            List<ExamApiDtos.SubQuestion> subQuestions = List.of();
            BigDecimal score = q.score;
            if (composite) {
                q.subs.sort(Comparator
                        .comparing((SubRow sub) -> sub.index == null ? Integer.MAX_VALUE : sub.index)
                        .thenComparingInt(sub -> sub.row));
                List<ExamApiDtos.SubQuestion> subs = new ArrayList<>();
                BigDecimal sum = BigDecimal.ZERO;
                for (SubRow sub : q.subs) {
                    sum = sum.add(sub.score);
                    subs.add(new ExamApiDtos.SubQuestion(
                            sub.stem, sub.options, sub.answer, sub.explanation, sub.score));
                }
                subQuestions = subs;
                score = sum;
            }
            drafts.add(new ExamApiDtos.DraftItem(
                    i,
                    q.type,
                    q.prompt,
                    "MCQ".equals(q.type) ? q.options : List.of(),
                    composite ? "" : q.answer,
                    q.explanation,
                    score,
                    List.of(),
                    composite ? q.material : "",
                    subQuestions));
        }
        return drafts;
    }

    private void verifyDraft(List<ExamApiDtos.DraftItem> drafts, List<QuestionRow> rows, Errors errors) {
        for (int i = 0; i < drafts.size(); i++) {
            List<String> issues = ExamQuestionContent.validate(drafts.get(i), true);
            for (String issue : issues) {
                errors.add(SHEET_QUESTIONS, rows.get(i).row, null, issue);
            }
        }
    }

    // ---- parsing helpers ---------------------------------------------------

    private BigDecimal parseScore(String raw, String sheet, int rowNum, String column,
                                 boolean required, Errors errors) {
        if (raw.isEmpty()) {
            if (required) {
                errors.add(sheet, rowNum, column, "分值不能为空");
            }
            return null;
        }
        BigDecimal value;
        try {
            value = new BigDecimal(raw);
        } catch (NumberFormatException ex) {
            errors.add(sheet, rowNum, column, "分值必须是数字");
            return null;
        }
        if (value.compareTo(MIN_SCORE) < 0 || value.compareTo(MAX_SCORE) > 0) {
            errors.add(sheet, rowNum, column, "分值需在 0.5–100 之间");
            return null;
        }
        return value;
    }

    private static Integer parsePositiveInt(String raw) {
        try {
            int value = new BigDecimal(raw).intValueExact();
            return value > 0 ? value : null;
        } catch (NumberFormatException | ArithmeticException ex) {
            return null;
        }
    }

    private static int firstNonBlank(List<String> values) {
        for (int i = 0; i < values.size(); i++) {
            if (!values.get(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    private static int firstBlank(List<String> values) {
        for (int i = 0; i < values.size(); i++) {
            if (values.get(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isBlankRow(Row row, int columns,
                                      DataFormatter formatter, FormulaEvaluator evaluator) {
        if (row == null) {
            return true;
        }
        for (int i = 0; i < columns; i++) {
            if (!cellText(row, i, formatter, evaluator).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String cellText(Row row, int column,
                                   DataFormatter formatter, FormulaEvaluator evaluator) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(column);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        String value = formatter.formatCellValue(cell, evaluator);
        return value == null ? "" : value.strip();
    }

    private static String columnName(int index) {
        StringBuilder name = new StringBuilder();
        int current = index;
        while (current >= 0) {
            name.insert(0, (char) ('A' + current % 26));
            current = current / 26 - 1;
        }
        return name.toString();
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    // ---- template helpers --------------------------------------------------

    private void writeDataSheet(Sheet sheet, List<String> headers, CellStyle headerStyle, int[] widths) {
        Row header = sheet.createRow(0);
        header.setHeightInPoints(24);
        for (int i = 0; i < headers.size(); i++) {
            Cell cell = header.createCell(i);
            cell.setCellValue(headers.get(i));
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, Math.min(255, widths[i]) * 256);
        }
        sheet.createFreezePane(0, 1);
        sheet.setAutoFilter(new CellRangeAddress(0, 0, 0, headers.size() - 1));
    }

    private void addTypeValidation(Sheet sheet) {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidationConstraint constraint =
                helper.createExplicitListConstraint(TYPE_CODES.toArray(String[]::new));
        CellRangeAddressList ranges = new CellRangeAddressList(1, MAX_QUESTION_ROWS, 1, 1);
        DataValidation validation = helper.createValidation(constraint, ranges);
        validation.setErrorStyle(DataValidation.ErrorStyle.WARNING);
        validation.setShowErrorBox(true);
        validation.setShowPromptBox(true);
        validation.createPromptBox("题型", "MCQ / TRUE_FALSE / FILL_BLANK / WRITING / CLOZE / READING");
        validation.createErrorBox("题型提示", "建议从下拉列表选择；也支持填写对应中文题型名");
        sheet.addValidationData(validation);
    }

    private void buildGuideSheet(Workbook workbook, CellStyle wrapStyle,
                                 CellStyle titleStyle, CellStyle sectionStyle) {
        Sheet guide = workbook.createSheet(SHEET_GUIDE);
        guide.setColumnWidth(0, 18 * 256);
        guide.setColumnWidth(1, 14 * 256);
        guide.setColumnWidth(2, 80 * 256);
        int r = 0;
        r = guideRow(guide, r, titleStyle, "试卷题目 Excel 导入模板 · 填写说明", "", "");
        r = guideRow(guide, r, wrapStyle,
                "请勿修改「题目」和「小题」工作表的表头名称、顺序或列数；上传时表头必须与模板完全一致。",
                "", "");
        r++;
        r = guideRow(guide, r, sectionStyle, "一、「题目」工作表", "是否必填", "填写说明");
        r = guideRow(guide, r, wrapStyle, "题号", "必填", "同一工作表内唯一；复合题在「小题」表中通过大题号引用它。");
        r = guideRow(guide, r, wrapStyle, "题型", "必填",
                "MCQ（单选）、TRUE_FALSE（判断）、FILL_BLANK（填空）、WRITING（写作）、CLOZE（完形填空）、READING（阅读理解）；也支持对应中文名。");
        r = guideRow(guide, r, wrapStyle, "题干", "必填", "题目正文；复合题填大题说明/提示。");
        r = guideRow(guide, r, wrapStyle, "选项A–选项D", "按题型",
                "MCQ 必须填满 4 个选项；其他题型留空；完形/阅读的小题选项填在「小题」表。");
        r = guideRow(guide, r, wrapStyle, "答案", "按题型",
                "MCQ 填正确选项字母 A-D 或选项全文；TRUE_FALSE 填 TRUE/FALSE（或正确/错误）；FILL_BLANK 填参考答案（多个可接受答案用 ~ 分隔）；WRITING 填参考范文；复合题留空。");
        r = guideRow(guide, r, wrapStyle, "解析", "选填", "判分后展示的解析。");
        r = guideRow(guide, r, wrapStyle, "分值", "按题型",
                "非复合题必填，范围 0.5–100；复合题可留空，保存时按小题分值之和汇总，若填写需与汇总值一致。");
        r = guideRow(guide, r, wrapStyle, "材料", "按题型",
                "完形填空、阅读理解必填（共享短文/文章原文）；其他题型留空。");
        r++;
        r = guideRow(guide, r, sectionStyle, "二、「小题」工作表", "是否必填", "填写说明");
        r = guideRow(guide, r, wrapStyle, "大题号", "必填", "对应「题目」表的题号，且该题题型必须是 CLOZE 或 READING。");
        r = guideRow(guide, r, wrapStyle, "小题序号", "必填", "同一大题内从 1 开始编号，不可重复；决定小题显示顺序。");
        r = guideRow(guide, r, wrapStyle, "小题干", "必填", "小题题干；完形填空可以只填题号，如 41。");
        r = guideRow(guide, r, wrapStyle, "选项A–选项D", "按题型",
                "选择题型小题填写 2–4 个选项；填空型小题全部留空。");
        r = guideRow(guide, r, wrapStyle, "答案", "必填",
                "选择题型填选项字母 A-D 或选项全文；填空型填参考答案，多个用 ~ 分隔。");
        r = guideRow(guide, r, wrapStyle, "解析", "选填", "该小题解析。");
        r = guideRow(guide, r, wrapStyle, "分值", "必填", "该小题分值，范围 0.5–100；同一大题各小题之和不超过 100。");
        r++;
        r = guideRow(guide, r, sectionStyle, "三、填写示例", "示例", "说明");
        r = guideRow(guide, r, wrapStyle, "MCQ", "题干：She ___ to school every day. / 选项A–D：go、goes、went、going / 答案：B",
                "答案 B 会按字母解析为选项全文 goes；也可以直接填写 goes。");
        r = guideRow(guide, r, wrapStyle, "TRUE_FALSE", "题干：He go to school. / 答案：FALSE", "选项列留空。");
        r = guideRow(guide, r, wrapStyle, "FILL_BLANK", "题干：She ___ (go) to school. / 答案：goes", "多个可接受答案用 ~ 分隔。");
        r = guideRow(guide, r, wrapStyle, "WRITING", "题干：Write about your school. / 答案：参考范文……", "答案作为 AI 评分参考范文。");
        r = guideRow(guide, r, wrapStyle, "CLOZE / READING", "题目表填题号、题型、题干、材料；小题表按大题号填写各小题",
                "复合题至少需要 1 个小题；空行会被忽略。");
        r++;
        r = guideRow(guide, r, wrapStyle,
                "上传后若发现错误，会一次性列出所有问题的工作表、行号和列号；修正后重新上传即可。没有错误时直接生成草稿进入审核。",
                "", "");
    }

    private int guideRow(Sheet sheet, int rowIndex, CellStyle style, String first, String second, String third) {
        Row row = sheet.createRow(rowIndex);
        String[] values = {first, second, third};
        for (int i = 0; i < values.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(values[i]);
            cell.setCellStyle(style);
        }
        return rowIndex + 1;
    }

    private CellStyle headerStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setBorderBottom(BorderStyle.THIN);
        return style;
    }

    private CellStyle wrapStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setWrapText(true);
        style.setVerticalAlignment(VerticalAlignment.TOP);
        return style;
    }

    private CellStyle titleStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 14);
        style.setFont(font);
        return style;
    }

    private CellStyle sectionStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }

    // ---- internal models ---------------------------------------------------

    private static final class Errors {
        private final List<ExamApiDtos.ExcelImportError> items = new ArrayList<>();

        void add(String sheet, Integer row, String column, String message) {
            items.add(new ExamApiDtos.ExcelImportError(sheet, row, column, message));
        }

        boolean isEmpty() {
            return items.isEmpty();
        }

        List<ExamApiDtos.ExcelImportError> list() {
            return items;
        }
    }

    private static final class QuestionRow {
        final int row;
        String id = "";
        String type;
        String prompt = "";
        List<String> options = List.of();
        String answer = "";
        String explanation = "";
        BigDecimal score;
        String material = "";
        final List<SubRow> subs = new ArrayList<>();

        QuestionRow(int row) {
            this.row = row;
        }
    }

    private static final class SubRow {
        final int row;
        String parentId = "";
        Integer index;
        String stem = "";
        List<String> options = List.of();
        String answer = "";
        String explanation = "";
        BigDecimal score;

        SubRow(int row) {
            this.row = row;
        }
    }
}
