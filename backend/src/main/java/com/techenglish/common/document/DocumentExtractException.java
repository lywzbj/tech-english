package com.techenglish.common.document;

/**
 * Raised when a document cannot be read (corrupt file, wrong format,
 * unsupported version). Deliberately not an {@code ApiException}: the extractor
 * is a standalone service that must stay usable outside the web layer.
 */
public class DocumentExtractException extends RuntimeException {

    public DocumentExtractException(String message) {
        super(message);
    }

    public DocumentExtractException(String message, Throwable cause) {
        super(message, cause);
    }
}
