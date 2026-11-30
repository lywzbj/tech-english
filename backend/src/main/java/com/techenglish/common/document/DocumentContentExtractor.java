package com.techenglish.common.document;

import java.io.InputStream;

/**
 * Reads the plain-text content out of an uploaded document. Implementations are
 * registered per file format; callers pick one with {@link #supports(String)}
 * and never depend on a concrete parser (the exam importer works against this
 * interface only).
 *
 * <p>Output is formatting-free text: paragraphs on their own lines, table rows
 * joined with a cell separator. Images, headers/footers and styles are dropped —
 * downstream consumers (AI question extraction) only need the visible text.
 */
public interface DocumentContentExtractor {

    /** Whether this extractor can read the given file name (extension-based). */
    boolean supports(String filename);

    /**
     * Extracts all body text from the document stream. The caller owns closing
     * the stream.
     *
     * @throws DocumentExtractException the file is unreadable, corrupt, or of a
     *         format this extractor claims to support but cannot parse
     */
    String extract(InputStream input) throws DocumentExtractException;
}
