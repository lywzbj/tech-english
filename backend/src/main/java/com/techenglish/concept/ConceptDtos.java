package com.techenglish.concept;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class ConceptDtos {

    private ConceptDtos() {
    }

    /** Nested tree for the left panel; deliberately excludes lecture bodies. */
    public record TreeResponse(ConceptNodeDto root) {
    }

    public record ConceptNodeDto(
            Long id,
            Long parentId,
            ConceptNodeType nodeType,
            String name,
            int sortOrder,
            int depth,
            boolean hasContent,
            List<ConceptNodeDto> children
    ) {
    }

    /** Full node payload, including summary and the Markdown lecture. */
    public record NodeDetail(
            Long id,
            Long parentId,
            ConceptNodeType nodeType,
            String name,
            String summary,
            String contentMd,
            int depth,
            Instant updatedAt
    ) {
    }

    /** Top-level "新增目录" sends no parentId; the service defaults to the root. */
    public record DirectoryCreateRequest(
            Long parentId,
            @NotBlank @Size(max = 120) String name
    ) {
    }

    public record NodeCreateRequest(
            Long parentId,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 500) String summary,
            @NotBlank @Size(max = 20000) String contentMd
    ) {
    }

    /** Node type is immutable; summary/contentMd apply when the existing node is KNOWLEDGE. */
    public record NodeUpdateRequest(
            Long parentId,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 500) String summary,
            @Size(max = 20000) String contentMd
    ) {
    }
}
