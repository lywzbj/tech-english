package com.techenglish.common.document;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocxContentExtractorTest {

    private final DocxContentExtractor extractor = new DocxContentExtractor();

    @Test
    void supportsOnlyDocxExtension() {
        assertThat(extractor.supports("试卷.docx")).isTrue();
        assertThat(extractor.supports("PAPER.DOCX")).isTrue();
        assertThat(extractor.supports("old.doc")).isFalse();
        assertThat(extractor.supports("paper.pdf")).isFalse();
        assertThat(extractor.supports(null)).isFalse();
    }

    @Test
    void extractsParagraphsAndTableRowsInDocumentOrder() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XWPFDocument document = new XWPFDocument()) {
            document.createParagraph().createRun().setText("第一部分 单项选择题");
            document.createParagraph().createRun()
                    .setText("1. The deployment pipeline ___ approved by two reviewers.");
            document.createParagraph(); // blank line must be dropped
            XWPFTable table = document.createTable(2, 2);
            setCell(table, 0, 0, "题号");
            setCell(table, 0, 1, "答案");
            setCell(table, 1, 0, "1");
            setCell(table, 1, 1, "has been");
            document.write(out);
        }

        String text = extractor.extract(new ByteArrayInputStream(out.toByteArray()));

        assertThat(text.lines().toList())
                .containsExactly(
                        "第一部分 单项选择题",
                        "1. The deployment pipeline ___ approved by two reviewers.",
                        "题号  |  答案",
                        "1  |  has been");
    }

    @Test
    void corruptFileFailsWithClearMessage() {
        InputStream junk = new ByteArrayInputStream("this is not a zip archive".getBytes());

        assertThatThrownBy(() -> extractor.extract(junk))
                .isInstanceOf(DocumentExtractException.class)
                .hasMessageContaining("docx");
    }

    @Test
    void emptyDocumentFails() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XWPFDocument document = new XWPFDocument()) {
            document.createParagraph(); // only whitespace — nothing to import
            document.write(out);
        }

        assertThatThrownBy(() -> extractor.extract(new ByteArrayInputStream(out.toByteArray())))
                .isInstanceOf(DocumentExtractException.class)
                .hasMessageContaining("没有读取到文本内容");
    }

    private static void setCell(XWPFTable table, int row, int col, String value) {
        table.getRow(row).getCell(col).getParagraphArray(0).createRun().setText(value);
    }
}
