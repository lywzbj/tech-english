package com.techenglish.concept;

public enum ConceptNodeType {
    /** Single global root row; cannot be renamed, moved or deleted. */
    ROOT,
    /** Container node without lecture content. */
    DIRECTORY,
    /** Concept node with a Markdown lecture; may still contain children. */
    KNOWLEDGE
}
