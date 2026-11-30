package com.techenglish.common.document;

import org.apache.poi.xwpf.usermodel.BodyElementType;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.Locale;

/**
 * Extracts plain text from Office Open XML (.docx) files via Apache POI XWPF.
 * Content flows in document order: every paragraph becomes one line, table rows
 * become "cell | cell" lines. Legacy binary .doc is not supported — callers
 * surface a "save as .docx" hint instead (POI's HWPF path is not bundled).
 */
@Component
public class DocxContentExtractor implements DocumentContentExtractor {

    /** Hard cap on extracted characters: exam papers are far below this; a bigger hit means a runaway or corrupted file. */
    static final int MAX_CHARS = 200_000;
    private static final String CELL_SEPARATOR = "  |  ";

    @Override
    public boolean supports(String filename) {
        return filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".docx");
    }

    @Override
    public String extract(InputStream input) throws DocumentExtractException {
        StringBuilder text = new StringBuilder();
        try (XWPFDocument document = new XWPFDocument(input)) {
            for (IBodyElement element : document.getBodyElements()) {
                if (element.getElementType() == BodyElementType.PARAGRAPH) {
                    appendLine(text, ((XWPFParagraph) element).getText());
                } else if (element.getElementType() == BodyElementType.TABLE) {
                    appendTable(text, (XWPFTable) element);
                }
                // CONTENT_CONTROL / SDT blocks carry no simple text model; skipped.
            }
        } catch (DocumentExtractException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new DocumentExtractException("Word 文档解析失败，请确认文件未损坏且为 .docx 格式", ex);
        }
        String result = text.toString().strip();
        if (result.isEmpty()) {
            throw new DocumentExtractException("Word 文档中没有读取到文本内容");
        }
        return result;
    }

    private void appendTable(StringBuilder text, XWPFTable table) {
        for (XWPFTableRow row : table.getRows()) {
            StringBuilder line = new StringBuilder();
            for (XWPFTableCell cell : row.getTableCells()) {
                if (!line.isEmpty()) {
                    line.append(CELL_SEPARATOR);
                }
                line.append(cell.getText().strip());
            }
            appendLine(text, line.toString());
        }
    }

    private void appendLine(StringBuilder text, String line) {
        String stripped = line == null ? "" : line.strip();
        if (stripped.isEmpty()) {
            return;
        }
        if (text.length() + stripped.length() > MAX_CHARS) {
            throw new DocumentExtractException("Word 文档内容过长（上限 " + MAX_CHARS + " 字符），请拆分后重新上传");
        }
        text.append(stripped).append('\n');
    }
}
