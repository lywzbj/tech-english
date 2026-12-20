package com.techenglish.exam;

import com.techenglish.common.ApiException;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExamExcelImportServiceTest {

    private static final long USER_ID = 1L;
    private static final long PAPER_ID = 10L;

    private final ExamPaperService paperService = mock(ExamPaperService.class);
    private final ExamExcelImportService service = new ExamExcelImportService(paperService);

    @Test
    void templateHasExactHeadersAndNoSampleDataRows() throws Exception {
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(service.template()))) {
            assertThat(workbook.getSheet("题目")).isNotNull();
            assertThat(workbook.getSheet("小题")).isNotNull();
            assertThat(workbook.getSheet("填写说明")).isNotNull();

            Sheet questions = workbook.getSheet("题目");
            assertThat(rowValues(questions.getRow(0))).containsExactlyElementsOf(
                    ExamExcelImportService.QUESTION_HEADERS);
            assertThat(questions.getLastRowNum()).isZero();

            Sheet subs = workbook.getSheet("小题");
            assertThat(rowValues(subs.getRow(0))).containsExactlyElementsOf(
                    ExamExcelImportService.SUB_HEADERS);
            assertThat(subs.getLastRowNum()).isZero();

            Sheet guide = workbook.getSheet("填写说明");
            List<String> guideText = new ArrayList<>();
            for (int r = 0; r <= guide.getLastRowNum(); r++) {
                guideText.addAll(rowValues(guide.getRow(r)));
            }
            assertThat(String.join("\n", guideText))
                    .contains("DIALOGUE", "WORD_FORM", "词框", "作答方式",
                            "BANK_CHOICE", "OPEN");
        }
    }

    @Test
    void templateItselfPassesHeaderValidationButReportsNoQuestions() throws Exception {
        ExamExcelImportService.ParseResult result = parse(service.template());

        assertThat(result.draft()).isNull();
        assertThat(result.errors()).singleElement().satisfies(error -> {
            assertThat(error.sheet()).isEqualTo("题目");
            assertThat(error.message()).contains("没有填写任何题目");
        });
    }

    @Test
    void parsesAllQuestionTypesIncludingCompositeWithoutAi() throws Exception {
        byte[] bytes = workbookBytes(wb -> {
            Sheet questions = wb.getSheet("题目");
            setRow(questions, 1, "1", "MCQ", "She ___ to school every day.",
                    "go", "goes", "went", "going", "B", "一般现在时第三人称单数",
                    "2", "");
            setRow(questions, 2, "2", "判断题", "He go to school.",
                    "", "", "", "", "正确", "", "1", "");
            setRow(questions, 3, "3", "FILL_BLANK", "She ___ (go) to school.",
                    "", "", "", "", "goes~went", "", "1.5", "");
            setRow(questions, 4, "4", "WRITING", "Write about your school.",
                    "", "", "", "", "My school is ...", "", "15", "");
            setRow(questions, 5, "5", "CLOZE", "阅读下面短文，选择最佳答案。",
                    "", "", "", "", "", "", "", "Tom ___ to school. He ___ happy.");
            setRow(questions, 6, "6", "阅读理解", "What is the passage mainly about?",
                    "", "", "", "", "", "", "", "A short passage.");

            Sheet subs = wb.getSheet("小题");
            setRow(subs, 1, "5", "2", "42", "", "", "", "", "went", "", "2");
            setRow(subs, 2, "5", "1", "41", "go", "goes", "", "", "B", "", "1");
            setRow(subs, 3, "6", "1", "1", "Math", "English", "", "", "Math", "", "2");
        });

        ExamExcelImportService.ParseResult result = parse(bytes);

        assertThat(result.errors()).isEmpty();
        ExamApiDtos.ImportDraft draft = result.draft();
        assertThat(draft).isNotNull();
        assertThat(draft.provider()).isEqualTo("excel");
        assertThat(draft.questions()).hasSize(6);

        ExamApiDtos.DraftItem mcq = draft.questions().get(0);
        assertThat(mcq.type()).isEqualTo("MCQ");
        assertThat(mcq.options()).containsExactly("go", "goes", "went", "going");
        assertThat(mcq.answer()).isEqualTo("goes");
        assertThat(mcq.score()).isEqualByComparingTo("2");

        ExamApiDtos.DraftItem trueFalse = draft.questions().get(1);
        assertThat(trueFalse.type()).isEqualTo("TRUE_FALSE");
        assertThat(trueFalse.answer()).isEqualTo("TRUE");

        ExamApiDtos.DraftItem fill = draft.questions().get(2);
        assertThat(fill.type()).isEqualTo("FILL_BLANK");
        assertThat(fill.answer()).isEqualTo("goes~went");
        assertThat(fill.score()).isEqualByComparingTo("1.5");

        ExamApiDtos.DraftItem writing = draft.questions().get(3);
        assertThat(writing.type()).isEqualTo("WRITING");
        assertThat(writing.answer()).isEqualTo("My school is ...");

        ExamApiDtos.DraftItem cloze = draft.questions().get(4);
        assertThat(cloze.type()).isEqualTo("CLOZE");
        assertThat(cloze.material()).isEqualTo("Tom ___ to school. He ___ happy.");
        assertThat(cloze.score()).isEqualByComparingTo("3");
        assertThat(cloze.subQuestions()).hasSize(2);
        assertThat(cloze.subQuestions().get(0).stem()).isEqualTo("41");
        assertThat(cloze.subQuestions().get(0).options()).containsExactly("go", "goes");
        assertThat(cloze.subQuestions().get(0).answer()).isEqualTo("goes");
        assertThat(cloze.subQuestions().get(0).score()).isEqualByComparingTo("1");
        assertThat(cloze.subQuestions().get(1).stem()).isEqualTo("42");
        assertThat(cloze.subQuestions().get(1).options()).isEmpty();
        assertThat(cloze.subQuestions().get(1).answer()).isEqualTo("went");
        assertThat(cloze.subQuestions().get(1).score()).isEqualByComparingTo("2");

        ExamApiDtos.DraftItem reading = draft.questions().get(5);
        assertThat(reading.type()).isEqualTo("READING");
        assertThat(reading.material()).isEqualTo("A short passage.");
        assertThat(reading.score()).isEqualByComparingTo("2");
    }

    @Test
    void reportsHeaderMisalignmentAndMissingSheetTogether() throws Exception {
        byte[] bytes = workbookBytes(wb -> {
            Sheet questions = wb.getSheet("题目");
            questions.getRow(0).getCell(2).setCellValue("题目内容");
            questions.getRow(0).createCell(12).setCellValue("备注");
            wb.removeSheetAt(wb.getSheetIndex("小题"));
        });

        ExamExcelImportService.ParseResult result = parse(bytes);

        assertThat(result.draft()).isNull();
        assertThat(result.errors()).anySatisfy(error -> {
            assertThat(error.sheet()).isEqualTo("题目");
            assertThat(error.row()).isEqualTo(1);
            assertThat(error.column()).isEqualTo("C");
            assertThat(error.message()).contains("题干");
        });
        assertThat(result.errors()).anySatisfy(error -> {
            assertThat(error.sheet()).isEqualTo("题目");
            assertThat(error.column()).isEqualTo("M");
            assertThat(error.message()).contains("多余列");
        });
        assertThat(result.errors()).anySatisfy(error -> {
            assertThat(error.sheet()).isEqualTo("小题");
            assertThat(error.message()).contains("缺少工作表");
        });
    }

    @Test
    void collectsAllRowAndCellErrorsAcrossSheetsInOneResponse() throws Exception {
        byte[] bytes = workbookBytes(wb -> {
            Sheet questions = wb.getSheet("题目");
            // Multiple invalid cells in one row: blank prompt, missing options, bad answer,
            // bad score and irrelevant material.
            setRow(questions, 1, "1", "MCQ", "",
                    "one", "", "", "", "C", "", "abc", "unused");
            // Duplicate id plus missing answer, bad score and options on a fill-in item.
            setRow(questions, 2, "1", "FILL_BLANK", "prompt",
                    "stray", "", "", "", "", "", "0", "");
            // Composite without any sub-question and without material.
            setRow(questions, 3, "3", "CLOZE", "cloze",
                    "", "", "", "", "", "", "5", "");
            // Non-composite parent that the child sheet wrongly references.
            setRow(questions, 4, "4", "TRUE_FALSE", "tf",
                    "", "", "", "", "TRUE", "", "1", "");

            Sheet subs = wb.getSheet("小题");
            // Missing parent, invalid index, blank stem, one option, blank answer, bad score.
            setRow(subs, 1, "99", "x", "", "only", "", "", "", "", "", "oops");
            // Valid parent id but wrong type.
            setRow(subs, 2, "4", "1", "stem", "", "", "", "", "TRUE", "", "1");
        });

        ExamExcelImportService.ParseResult result = parse(bytes);

        assertThat(result.draft()).isNull();
        List<ExamApiDtos.ExcelImportError> errors = result.errors();
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 2, "C", "题干不能为空"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 2, "E", "选项B为空"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 2, "F", "选项C为空"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 2, "G", "选项D为空"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 2, "H", "答案字母 C 对应的选项为空"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 2, "J", "分值必须是数字"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 2, "K", "仅完形填空、阅读理解"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 3, "A", "重复"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 3, "D", "填空题不需要填写选项"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 3, "H", "填空题缺少参考答案"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 3, "J", "0.5–100"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 4, "K", "缺少共享材料"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "题目", 4, "A", "至少需要在「小题」工作表中填写 1 个小题"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "小题", 2, "A", "大题号「99」"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "小题", 2, "B", "正整数"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "小题", 2, "C", "小题干不能为空"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "小题", 2, "E", "至少需要填写 2 个选项"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "小题", 2, "H", "小题缺少答案"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "小题", 2, "J", "分值必须是数字"));
        assertThat(errors).anySatisfy(error -> assertCell(error, "小题", 3, "A", "不能填写小题"));
    }

    @Test
    void parsesDialogueWordFormAndMixedReadingModes() throws Exception {
        byte[] bytes = workbookBytes(wb -> {
            Sheet questions = wb.getSheet("题目");
            setRow(questions, 1, "10", "补全对话", "根据对话内容，从词框中选择最佳选项补全对话。",
                    "", "", "", "", "", "", "", "A: Hello, Tom. How are you?\nB: ___76___",
                    "A. I'm fine, thanks. | B. Thank you. | C. You're welcome.");
            setRow(questions, 2, "11", "方框选词", "用方框中所给单词的适当形式填空。",
                    "", "", "", "", "", "", "", "My sister is ___61___ (she).",
                    "her，eight，meet，China，he");
            setRow(questions, 3, "12", "READING", "阅读短文，完成各题。",
                    "", "", "", "", "", "", "", "Task reading passage.", "");

            Sheet subs = wb.getSheet("小题");
            setRow(subs, 1, "10", "1", "76", "", "", "", "", "A", "", "1", "");
            setRow(subs, 2, "10", "2", "77", "", "", "", "", "Thank you.", "", "1", "框选");
            setRow(subs, 3, "10", "3", "78", "", "", "", "", "C", "", "1", "BANK_CHOICE");
            setRow(subs, 4, "10", "4", "79", "", "", "", "", "You're welcome.", "", "1", "");
            setRow(subs, 5, "10", "5", "80", "", "", "", "", "I'm fine, thanks.", "", "1", "bank_choice");
            setRow(subs, 6, "11", "1", "61", "", "", "", "", "hers", "", "1", "");
            setRow(subs, 7, "11", "2", "62", "", "", "", "", "eighth", "", "1", "填空");
            setRow(subs, 8, "11", "3", "63", "", "", "", "", "to meet", "", "1", "fill");
            setRow(subs, 9, "11", "4", "64", "", "", "", "", "Chinese", "", "1", "");
            setRow(subs, 10, "11", "5", "65", "", "", "", "", "his", "", "1", "");
            setRow(subs, 11, "12", "1", "26. Where did the writer go?",
                    "", "", "", "", "He went to the zoo.", "", "2", "开放");
            setRow(subs, 12, "12", "2", "27. Why was he happy?",
                    "", "", "", "", "Because he saw many animals.", "", "2", "OPEN");
            setRow(subs, 13, "12", "3", "29",
                    "", "", "", "", "went~gone", "", "1", "");
            setRow(subs, 14, "12", "4", "30",
                    "Math", "English", "", "", "Math", "", "1", "");
        });

        ExamExcelImportService.ParseResult result = parse(bytes);

        assertThat(result.errors()).isEmpty();
        ExamApiDtos.ImportDraft draft = result.draft();
        assertThat(draft).isNotNull();
        assertThat(draft.promptVersion()).isEqualTo("excel-v2");
        assertThat(draft.questions()).hasSize(3);

        ExamApiDtos.DraftItem dialogue = draft.questions().get(0);
        assertThat(dialogue.type()).isEqualTo("DIALOGUE");
        assertThat(dialogue.wordBank()).containsExactly(
                "I'm fine, thanks.", "Thank you.", "You're welcome.");
        assertThat(dialogue.score()).isEqualByComparingTo("5");
        assertThat(dialogue.subQuestions()).hasSize(5);
        assertThat(dialogue.subQuestions()).allSatisfy(sub -> {
            assertThat(sub.answerMode()).isEqualTo("BANK_CHOICE");
            assertThat(sub.options()).isEmpty();
        });
        assertThat(dialogue.subQuestions().get(0).answer()).isEqualTo("I'm fine, thanks.");
        assertThat(dialogue.subQuestions().get(1).answer()).isEqualTo("Thank you.");
        assertThat(dialogue.subQuestions().get(2).answer()).isEqualTo("You're welcome.");

        ExamApiDtos.DraftItem wordForm = draft.questions().get(1);
        assertThat(wordForm.type()).isEqualTo("WORD_FORM");
        assertThat(wordForm.wordBank()).containsExactly("her", "eight", "meet", "China", "he");
        assertThat(wordForm.score()).isEqualByComparingTo("5");
        assertThat(wordForm.subQuestions()).hasSize(5);
        assertThat(wordForm.subQuestions()).allSatisfy(sub -> {
            assertThat(sub.answerMode()).isEqualTo("FILL");
            assertThat(sub.options()).isEmpty();
        });
        assertThat(wordForm.subQuestions().get(0).answer()).isEqualTo("hers");

        ExamApiDtos.DraftItem reading = draft.questions().get(2);
        assertThat(reading.type()).isEqualTo("READING");
        assertThat(reading.wordBank()).isEmpty();
        assertThat(reading.subQuestions())
                .extracting(ExamApiDtos.SubQuestion::answerMode)
                .containsExactly("OPEN", "OPEN", "FILL", "CHOICE");
        assertThat(reading.subQuestions().get(0).answer()).isEqualTo("He went to the zoo.");
        assertThat(reading.subQuestions().get(3).options()).containsExactly("Math", "English");
        assertThat(reading.subQuestions().get(3).answer()).isEqualTo("Math");
    }

    @Test
    void reportsWordBankAndAnswerModeErrorsPerCell() throws Exception {
        byte[] bytes = workbookBytes(wb -> {
            Sheet questions = wb.getSheet("题目");
            setRow(questions, 1, "1", "CLOZE", "cloze",
                    "", "", "", "", "", "", "", "passage", "extra");
            setRow(questions, 2, "2", "WORD_FORM", "word form",
                    "", "", "", "", "", "", "", "passage", "");
            setRow(questions, 3, "3", "DIALOGUE", "dialogue",
                    "", "", "", "", "", "", "", "dialogue material", "Hi. | Bye.");
            setRow(questions, 4, "4", "READING", "reading",
                    "", "", "", "", "", "", "", "passage", "");
            setRow(questions, 5, "5", "WORD_FORM", "word form two",
                    "", "", "", "", "", "", "", "passage", "good");

            Sheet subs = wb.getSheet("小题");
            // Parent 3: answer letter outside bank; BANK_CHOICE with options; invalid mode for type.
            setRow(subs, 1, "3", "1", "1", "", "", "", "", "C", "", "1", "");
            setRow(subs, 2, "3", "2", "2", "one", "two", "", "", "one", "", "1", "BANK_CHOICE");
            setRow(subs, 3, "3", "3", "3", "", "", "", "", "Hi.", "", "1", "CHOICE");
            // Parent 4: OPEN with options; CHOICE without options; disallowed/invalid modes.
            setRow(subs, 4, "4", "1", "1", "a", "b", "", "", "a", "", "1", "OPEN");
            setRow(subs, 5, "4", "2", "2", "", "", "", "", "x", "", "1", "CHOICE");
            setRow(subs, 6, "4", "3", "3", "", "", "", "", "x", "", "1", "BANK_CHOICE");
            setRow(subs, 7, "4", "4", "4", "", "", "", "", "x", "", "1", "XYZ");
            // Parent 5: WORD_FORM only allows FILL.
            setRow(subs, 8, "5", "1", "1", "", "", "", "", "better", "", "1", "CHOICE");
        });

        ExamExcelImportService.ParseResult result = parse(bytes);

        assertThat(result.draft()).isNull();
        List<ExamApiDtos.ExcelImportError> errors = result.errors();
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "题目", 2, "L", "仅补全对话、方框选词可以填写词框"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "题目", 3, "L", "方框选词题缺少方框中的单词"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "小题", 2, "H", "答案必须是词框中的一项"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "小题", 3, "D", "使用共享词框（BANK_CHOICE）时小题选项列请留空"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "小题", 3, "H", "答案必须是词框中的一项"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "小题", 4, "K", "补全对话不支持作答方式 CHOICE"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "小题", 5, "D", "开放回答（OPEN）的小题不需要填写选项"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "小题", 6, "D", "选择题型小题至少需要填写 2 个选项"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "小题", 7, "K", "阅读理解不支持作答方式 BANK_CHOICE"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "小题", 8, "K", "作答方式无效"));
        assertThat(errors).anySatisfy(error ->
                assertCell(error, "小题", 9, "K", "方框选词不支持作答方式 CHOICE"));
    }

    @Test
    void rejectsNonXlsxUploadsBeforeReading() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "questions.xls", "application/vnd.ms-excel", new byte[]{1, 2, 3});
        when(paperService.requirePaper(USER_ID, PAPER_ID)).thenReturn(new ExamPaper());

        ApiException ex = catchThrowableOfType(
                () -> service.parseDraft(USER_ID, PAPER_ID, file), ApiException.class);

        assertThat(ex.getCode()).isEqualTo("EXCEL_FORMAT_UNSUPPORTED");
    }

    private ExamExcelImportService.ParseResult parse(byte[] bytes) {
        when(paperService.requirePaper(USER_ID, PAPER_ID)).thenReturn(new ExamPaper());
        MockMultipartFile file = new MockMultipartFile(
                "file", "questions.xlsx", ExamExcelImportService.contentType(), bytes);
        return service.parseDraft(USER_ID, PAPER_ID, file);
    }

    private static void assertCell(ExamApiDtos.ExcelImportError error, String sheet, int row,
                                   String column, String messagePart) {
        assertThat(error.sheet()).isEqualTo(sheet);
        assertThat(error.row()).isEqualTo(row);
        assertThat(error.column()).isEqualTo(column);
        assertThat(error.message()).contains(messagePart);
    }

    private byte[] workbookBytes(java.util.function.Consumer<Workbook> customizer) throws Exception {
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(service.template()));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            customizer.accept(workbook);
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private static void setRow(Sheet sheet, int rowIndex, String... values) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) {
            row = sheet.createRow(rowIndex);
        }
        for (int i = 0; i < values.length; i++) {
            if (values[i] == null) {
                continue;
            }
            row.createCell(i).setCellValue(values[i]);
        }
    }

    private static List<String> rowValues(Row row) {
        List<String> values = new ArrayList<>();
        if (row == null) {
            return values;
        }
        for (int i = 0; i < row.getLastCellNum(); i++) {
            values.add(row.getCell(i) == null ? "" : row.getCell(i).getStringCellValue());
        }
        return values;
    }
}
