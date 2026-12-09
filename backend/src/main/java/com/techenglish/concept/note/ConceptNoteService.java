package com.techenglish.concept.note;

import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Private notes on one concept lecture. Notes belong to the current user while the
 * tree and the lecture are shared by every account; nothing here touches
 * {@code concept_node}. A note is either anchored to a passage (selected text,
 * block index, nearest heading) or attached to the whole knowledge node.
 */
@Service
@RequiredArgsConstructor
public class ConceptNoteService {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final int MAX_SELECTED_TEXT = 800;
    private static final int MAX_CONTEXT_TEXT = 1200;
    private static final int MAX_HEADING_TEXT = 240;
    private static final int MAX_CONTENT = 2000;

    private final ConceptNoteRepository noteRepository;
    private final ConceptNodeRepository nodeRepository;

    @Transactional(readOnly = true)
    public ConceptNoteDtos.NoteListResponse list(Long userId, Long nodeId) {
        requireNode(nodeId);
        List<ConceptNoteDtos.NoteDto> notes = noteRepository
                .findByUserIdAndConceptNodeIdAndDeletedOrderByIdAsc(userId, nodeId, 0)
                .stream()
                .map(this::toDto)
                .toList();
        return new ConceptNoteDtos.NoteListResponse(notes);
    }

    @Transactional
    public ConceptNoteDtos.NoteDto create(Long userId, Long nodeId,
                                          ConceptNoteDtos.CreateRequest request) {
        requireKnowledgeNode(nodeId);
        ConceptNoteType type = parseType(request.noteType());
        String content = requireContent(request.content());
        String selectedText = normalizeSelectedText(request.selectedText());
        String textHash = selectedText == null
                ? null
                : sha256(selectedText.toLowerCase(Locale.ROOT));

        if (textHash != null) {
            noteRepository
                    .findByUserIdAndConceptNodeIdAndTextHashAndDeleted(userId, nodeId, textHash, 0)
                    .ifPresent(existing -> {
                        throw ApiException.conflict("CONCEPT_NOTE_EXISTS",
                                "这段内容已经记过笔记（#" + existing.getId() + "），可以在讲义笔记里编辑");
                    });
        }

        // Whole-node notes keep text_hash null and may be created repeatedly; an
        // anchored note revives a soft-deleted row so the unique index never collides.
        ConceptNote note = textHash == null
                ? new ConceptNote()
                : noteRepository.findAnyIncludingDeleted(userId, nodeId, textHash)
                        .orElseGet(ConceptNote::new);
        note.setDeleted(0);
        note.setUserId(userId);
        note.setConceptNodeId(nodeId);
        note.setNoteType(type.name());
        note.setTextHash(textHash);
        note.setSelectedText(selectedText);
        note.setContextText(normalizeContext(request.contextText()));
        note.setHeadingId(trimToNull(request.headingId(), 200));
        note.setHeadingText(normalizeHeading(request.headingText()));
        note.setBlockIndex(normalizeBlockIndex(request.blockIndex()));
        note.setContent(content);
        try {
            note = noteRepository.save(note);
        } catch (DataIntegrityViolationException ex) {
            // Lost a race with another request saving the same passage.
            throw ApiException.conflict("CONCEPT_NOTE_EXISTS", "这段内容已经记过笔记");
        }
        return toDto(note);
    }

    @Transactional
    public ConceptNoteDtos.NoteDto update(Long userId, Long noteId,
                                          ConceptNoteDtos.UpdateRequest request) {
        ConceptNote note = requireOwnedNote(userId, noteId);
        ConceptNoteType type = parseType(request.noteType());
        String content = requireContent(request.content());
        note.setNoteType(type.name());
        note.setContent(content);
        return toDto(noteRepository.save(note));
    }

    @Transactional
    public void delete(Long userId, Long noteId) {
        noteRepository.delete(requireOwnedNote(userId, noteId));
    }

    private ConceptNote requireOwnedNote(Long userId, Long noteId) {
        return noteRepository.findByIdAndUserIdAndDeleted(noteId, userId, 0)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_NOTE_NOT_FOUND", "笔记不存在"));
    }

    private ConceptNode requireNode(Long nodeId) {
        return nodeRepository.findById(nodeId)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_NODE_NOT_FOUND", "概念节点不存在"));
    }

    private ConceptNode requireKnowledgeNode(Long nodeId) {
        ConceptNode node = requireNode(nodeId);
        if (node.getNodeType() != ConceptNodeType.KNOWLEDGE
                || node.getContentMd() == null || node.getContentMd().isBlank()) {
            throw ApiException.badRequest("CONCEPT_NOTE_NO_LECTURE", "该节点还没有讲义，不能记笔记");
        }
        return node;
    }

    private ConceptNoteType parseType(String raw) {
        ConceptNoteType type = ConceptNoteType.parse(raw);
        if (type == null) {
            throw ApiException.badRequest("INVALID_NOTE_TYPE",
                    "笔记类型只能是 SUPPLEMENT / CORRECTION / QUESTION");
        }
        return type;
    }

    private String requireContent(String raw) {
        if (raw == null || raw.isBlank()) {
            throw ApiException.badRequest("EMPTY_NOTE_CONTENT", "笔记内容不能为空");
        }
        String content = Normalizer.normalize(raw, Normalizer.Form.NFC).strip();
        if (content.isBlank()) {
            throw ApiException.badRequest("EMPTY_NOTE_CONTENT", "笔记内容不能为空");
        }
        if (content.length() > MAX_CONTENT) {
            throw ApiException.badRequest("CONCEPT_NOTE_TOO_LONG", "笔记内容不能超过 2000 个字符");
        }
        return content;
    }

    private String normalizeSelectedText(String raw) {
        return truncate(normalizeWhitespace(raw), MAX_SELECTED_TEXT);
    }

    private String normalizeContext(String raw) {
        return truncate(normalizeWhitespace(raw), MAX_CONTEXT_TEXT);
    }

    private String normalizeHeading(String raw) {
        return truncate(normalizeWhitespace(raw), MAX_HEADING_TEXT);
    }

    /**
     * Trim, map typographic quotes to ASCII and collapse whitespace so the stored
     * text, the hash and the DOM matcher share one form (mirrors textMatch.ts).
     */
    private String normalizeWhitespace(String raw) {
        if (raw == null) {
            return null;
        }
        String normalized = Normalizer.normalize(raw, Normalizer.Form.NFC)
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
                .replace('\u201c', '"')
                .replace('\u201d', '"');
        normalized = WHITESPACE.matcher(normalized.strip()).replaceAll(" ");
        return normalized.isBlank() ? null : normalized;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private String trimToNull(String raw, int max) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private Integer normalizeBlockIndex(Integer blockIndex) {
        return blockIndex == null || blockIndex < 0 ? null : blockIndex;
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm missing", ex);
        }
    }

    private ConceptNoteDtos.NoteDto toDto(ConceptNote note) {
        return new ConceptNoteDtos.NoteDto(
                note.getId(),
                note.getNoteType(),
                note.getSelectedText(),
                note.getContextText(),
                note.getHeadingId(),
                note.getHeadingText(),
                note.getBlockIndex(),
                note.getContent(),
                note.getCreatedAt(),
                note.getUpdatedAt());
    }
}
