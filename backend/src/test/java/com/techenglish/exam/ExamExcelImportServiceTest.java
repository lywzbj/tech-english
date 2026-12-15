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
            questions.getRow(0).createCell(11).setCellValue("备注");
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
            assertThat(error.column()).isEqualTo("L");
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
