package com.techenglish.common.document;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Reads UTF-8 Markdown files as-is so headings and lists remain visible to the AI parser. */
@Component
public class MarkdownContentExtractor implements DocumentContentExtractor {

    static final int MAX_BYTES = 1_000_000;

    @Override
    public boolean supports(String filename) {
        if (filename == null) {
            return false;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        return lower.endsWith(".md") || lower.endsWith(".markdown");
    }

    @Override
    public String extract(InputStream input) throws DocumentExtractException {
        byte[] bytes;
        try {
            bytes = input.readNBytes(MAX_BYTES + 1);
        } catch (IOException ex) {
            throw new DocumentExtractException("读取 Markdown 文件失败，请重试", ex);
        }
        if (bytes.length > MAX_BYTES) {
            throw new DocumentExtractException("Markdown 文件过大，请拆分后重新上传");
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException ex) {
            throw new DocumentExtractException("Markdown 文件不是有效的 UTF-8 编码，请转换编码后重试", ex);
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        if (text.isBlank()) {
            throw new DocumentExtractException("Markdown 文件中没有读取到文本内容");
        }
        return text.strip();
    }
}
