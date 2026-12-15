package com.techenglish.common.document;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MarkdownContentExtractorTest {

    private final MarkdownContentExtractor extractor = new MarkdownContentExtractor();

    @Test
    void supportsMarkdownExtensionsOnly() {
        assertThat(extractor.supports("paper.md")).isTrue();
        assertThat(extractor.supports("PAPER.MARKDOWN")).isTrue();
        assertThat(extractor.supports("paper.docx")).isFalse();
    }

    @Test
    void extractsUtf8MarkdownWithoutDroppingFormatting() throws Exception {
        String markdown = "\uFEFF# 一、单项选择\n\n1. She ___ to school.\nA. go  B. goes\n";
        String text = extractor.extract(new ByteArrayInputStream(markdown.getBytes(StandardCharsets.UTF_8)));

        assertThat(text).startsWith("# 一、单项选择");
        assertThat(text).contains("A. go  B. goes");
    }

    @Test
    void rejectsNonUtf8Content() {
        byte[] invalid = {(byte) 0xC3, (byte) 0x28};

        assertThatThrownBy(() -> extractor.extract(new ByteArrayInputStream(invalid)))
                .isInstanceOf(DocumentExtractException.class)
                .hasMessageContaining("UTF-8");
    }
}
