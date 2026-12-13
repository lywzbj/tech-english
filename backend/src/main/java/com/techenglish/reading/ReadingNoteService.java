package com.techenglish.reading;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.ai.AiGateway;
import com.techenglish.ai.NoteDtos;
import com.techenglish.common.ApiException;
import com.techenglish.plan.LearningEventService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Reading notes: the learner selects a sentence while reading, and one AI call
 * extracts the phrases, collocations, grammar points and common mistakes it
 * contains. The AI explanation runs in the orchestration method (no surrounding
 * transaction, per the architecture rule), then the sanitised JSON is persisted
 * with the note in one write. AI failure degrades to "saved without explanation"
 * instead of blocking the note.
 */
@Service
@RequiredArgsConstructor
public class ReadingNoteService {

    private static final Logger log = LoggerFactory.getLogger(ReadingNoteService.class);

    /** Cap per AI list and per long text field; keeps ai_json bounded. */
    private static final int MAX_ITEMS = 8;
    private static final int MAX_TEXT = 4000;
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final ReadingNoteRepository noteRepository;
    private final ReadingArticleRepository articleRepository;
    private final AiGateway aiGateway;
    private final LearningEventService learningEventService;
    private final ObjectMapper objectMapper;

    /** No @Transactional: the AI call must not run inside a database transaction. */
    public ReadingNoteDtos.NoteSaveResponse create(Long userId, Long articleId,
                                                   ReadingNoteDtos.NoteCreateRequest request) {
        ReadingArticle article = requireArticle(articleId);
        ReadingNoteType type = ReadingNoteType.parse(request.noteType());
        if (type == null) {
            throw ApiException.badRequest("INVALID_NOTE_TYPE",
                    "笔记类型只能是 PHRASE / COLLOCATION / SENTENCE / GRAMMAR");
        }
        String selectedText = normalizeText(request.selectedText());
        if (selectedText.isBlank()) {
            throw ApiException.badRequest("EMPTY_NOTE_TEXT", "选中的内容为空，请重新选择");
        }
        String textHash = sha256(selectedText);
        noteRepository.findByUserIdAndArticleIdAndNoteTypeAndTextHashAndDeleted(
                        userId, articleId, type.name(), textHash, 0)
                .ifPresent(existing -> {
                    throw ApiException.conflict("NOTE_EXISTS",
                            "这段内容已记过笔记（#" + existing.getId() + "）");
                });

        AiOutcome ai = explain(userId, type, selectedText, request.contextText());

        // A soft-deleted row still occupies the unique key: revive it instead of inserting a duplicate.
        ReadingNote note = noteRepository
                .findAnyIncludingDeleted(userId, articleId, type.name(), textHash)
                .orElseGet(() -> {
                    ReadingNote created = new ReadingNote();
                    created.setUserId(userId);
                    created.setArticleId(articleId);
                    created.setNoteType(type.name());
                    created.setTextHash(textHash);
                    return created;
                });
        note.setDeleted(0);
        note.setSelectedText(selectedText);
        note.setContextText(trimToNull(request.contextText(), 1200));
        note.setHeadingId(trimToNull(request.headingId(), 200));
        note.setHeadingText(trimToNull(request.headingText(), 240));
        note.setMemo(trimToNull(request.memo(), 1000));
        if (ai.payload() != null) {
            note.setAiJson(buildAiJson(article, selectedText, ai.payload()));
            note.setProvider(ai.provider());
            note.setModel(ai.model());
            note.setPromptVersion(ai.promptVersion());
        }
        try {
            note = noteRepository.save(note);
        } catch (DataIntegrityViolationException ex) {
            // Lost a race with another request saving the same text.
            throw ApiException.conflict("NOTE_EXISTS", "这段内容已记过笔记");
        }

        learningEventService.record(userId, "READING_NOTE_CREATED", "READING_NOTE", note.getId(),
                Map.of("noteType", type.name(), "articleId", articleId,
                        "aiGenerated", ai.payload() != null));
        return new ReadingNoteDtos.NoteSaveResponse(toDto(note), ai.payload() != null, ai.error());
    }

    @Transactional(readOnly = true)
    public ReadingNoteDtos.NoteListResponse list(Long userId, Long articleId) {
        requireArticle(articleId);
        List<ReadingNoteDtos.NoteDto> notes = noteRepository
                .findByUserIdAndArticleIdAndDeletedOrderByIdAsc(userId, articleId, 0).stream()
                .map(this::toDto)
                .toList();
        return new ReadingNoteDtos.NoteListResponse(notes);
    }

    /** Re-runs the AI explanation for an existing note; failure keeps the previous JSON. */
    public ReadingNoteDtos.NoteSaveResponse regenerateExplain(Long userId, Long noteId) {
        ReadingNote note = requireNote(userId, noteId);
        ReadingArticle article = requireArticle(note.getArticleId());
        ReadingNoteType type = ReadingNoteType.parse(note.getNoteType());
        AiOutcome ai = explain(userId, type == null ? ReadingNoteType.PHRASE : type,
                note.getSelectedText(), note.getContextText());
        if (ai.payload() != null) {
            note.setAiJson(buildAiJson(article, note.getSelectedText(), ai.payload()));
            note.setProvider(ai.provider());
            note.setModel(ai.model());
            note.setPromptVersion(ai.promptVersion());
            note = noteRepository.save(note);
        }
        return new ReadingNoteDtos.NoteSaveResponse(toDto(note), ai.payload() != null, ai.error());
    }

    /** Soft delete: the row is flagged, the unique key keeps covering it (see create). */
    @Transactional
    public void delete(Long userId, Long noteId) {
        noteRepository.delete(requireNote(userId, noteId));
    }

    /** Records that the note was turned into a grammar topic, so the panel can show the link. */
    @Transactional
    public ReadingNoteDtos.NoteDto linkGrammarTopic(Long userId, Long noteId, Long grammarTopicId) {
        ReadingNote note = requireNote(userId, noteId);
        note.setGrammarTopicId(grammarTopicId);
        return toDto(noteRepository.save(note));
    }

    // ---- internals -------------------------------------------------------

    /** Result of one AI call; payload is null when the call failed or returned nothing useful. */
    private record AiOutcome(NoteDtos.NoteExplainPayload payload, String provider, String model,
                             String promptVersion, String error) {
    }

    private AiOutcome explain(Long userId, ReadingNoteType type, String selectedText, String context) {
        try {
            NoteDtos.NoteExplainResponse response = aiGateway.explainNote(userId, Map.of(
                    "noteType", type.name(),
                    "text", selectedText,
                    "context", context == null ? "" : context));
            if (!hasContent(response.payload())) {
                return new AiOutcome(null, null, null, null,
                        "AI 没有返回可用解释，可稍后在笔记面板重新生成");
            }
            return new AiOutcome(response.payload(), response.provider(), response.model(),
                    response.promptVersion(), null);
        } catch (RuntimeException ex) {
            log.warn("Reading note explanation unavailable: type={} textChars={} reason={}",
                    type, selectedText.length(), ex.getMessage());
            String message = ex instanceof ApiException ? ex.getMessage()
                    : "AI 解释生成失败，可稍后在笔记面板重新生成";
            return new AiOutcome(null, null, null, null, message);
        }
    }

    /**
     * Persisted JSON: the source block is injected server-side (never trusted from
     * the model), then every non-empty payload section is clamped and appended.
     */
    private String buildAiJson(ReadingArticle article, String selectedText,
                               NoteDtos.NoteExplainPayload payload) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("source", Map.of(
                "articleId", article.getId(),
                "articleTitle", article.getTitle() == null ? "" : article.getTitle(),
                "selectedText", selectedText));
        putClean(out, "translation", payload.translation(), MAX_TEXT);
        putClean(out, "meaning", payload.meaning(), MAX_TEXT);
        putClean(out, "structure", payload.structure(), MAX_TEXT);
        putParts(out, "grammarPoints", payload.grammarPoints());
        putParts(out, "collocations", payload.collocations());
        putParts(out, "phrases", payload.phrases());
        putMistakes(out, "commonMistakes", payload.commonMistakes());
        if (payload.grammar() != null && (hasText(payload.grammar().point())
                || hasText(payload.grammar().summary()) || hasText(payload.grammar().explanation()))) {
            Map<String, Object> grammar = new LinkedHashMap<>();
            putClean(grammar, "point", payload.grammar().point(), 200);
            putClean(grammar, "summary", payload.grammar().summary(), 500);
            putClean(grammar, "cefrLevel", payload.grammar().cefrLevel(), 10);
            putClean(grammar, "explanation", payload.grammar().explanation(), MAX_TEXT);
            if (!grammar.isEmpty()) {
                out.put("grammar", grammar);
            }
        }
        try {
            return objectMapper.writeValueAsString(out);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not serialise reading note AI explanation", ex);
        }
    }

    private static void putClean(Map<String, Object> target, String key, String value, int max) {
        String clean = clamp(value, max);
        if (!clean.isBlank()) {
            target.put(key, clean);
        }
    }

    private static void putParts(Map<String, Object> target, String key, List<NoteDtos.NotePart> parts) {
        if (parts == null || parts.isEmpty()) {
            return;
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (NoteDtos.NotePart part : parts) {
            if (part == null || !hasText(part.name())) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            putClean(item, "name", part.name(), 200);
            putClean(item, "explanation", part.explanation(), MAX_TEXT);
            putClean(item, "example", part.example(), 500);
            putClean(item, "cefrLevel", part.cefrLevel(), 10);
            items.add(item);
            if (items.size() >= MAX_ITEMS) {
                break;
            }
        }
        if (!items.isEmpty()) {
            target.put(key, items);
        }
    }

    /** Common mistakes: keep only entries with a corrected form, so the panel never shows an empty pair. */
    private static void putMistakes(Map<String, Object> target, String key,
                                    List<NoteDtos.NoteMistake> mistakes) {
        if (mistakes == null || mistakes.isEmpty()) {
            return;
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (NoteDtos.NoteMistake mistake : mistakes) {
            if (mistake == null || !hasText(mistake.right())) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            putClean(item, "wrong", mistake.wrong(), 500);
            putClean(item, "right", mistake.right(), 500);
            putClean(item, "explanation", mistake.explanation(), MAX_TEXT);
            items.add(item);
            if (items.size() >= MAX_ITEMS) {
                break;
            }
        }
        if (!items.isEmpty()) {
            target.put(key, items);
        }
    }

    private static boolean hasContent(NoteDtos.NoteExplainPayload payload) {
        if (payload == null) {
            return false;
        }
        return hasText(payload.translation()) || hasText(payload.meaning()) || hasText(payload.structure())
                || hasParts(payload.grammarPoints()) || hasParts(payload.collocations())
                || hasParts(payload.phrases()) || hasMistakes(payload.commonMistakes())
                || (payload.grammar() != null && (hasText(payload.grammar().point())
                        || hasText(payload.grammar().summary())
                        || hasText(payload.grammar().explanation())));
    }

    private static boolean hasParts(List<NoteDtos.NotePart> parts) {
        return parts != null && parts.stream().anyMatch(part -> part != null && hasText(part.name()));
    }

    private static boolean hasMistakes(List<NoteDtos.NoteMistake> mistakes) {
        return mistakes != null && mistakes.stream()
                .anyMatch(mistake -> mistake != null && hasText(mistake.right()));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String clamp(String value, int max) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private static String trimToNull(String value, int max) {
        String clamped = clamp(value, max);
        return clamped.isBlank() ? null : clamped;
    }

    /** Trim + collapse whitespace so stored text, hash and DOM matching share one form. */
    private static String normalizeText(String value) {
        return value == null ? "" : WHITESPACE.matcher(value.trim()).replaceAll(" ");
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm missing", ex);
        }
    }

    private ReadingArticle requireArticle(Long articleId) {
        return articleRepository.findById(articleId)
                .orElseThrow(() -> ApiException.notFound("ARTICLE_NOT_FOUND", "文章不存在"));
    }

    private ReadingNote requireNote(Long userId, Long noteId) {
        return noteRepository.findById(noteId)
                .filter(note -> note.getUserId().equals(userId)
                        && note.getDeleted() != null && note.getDeleted() == 0)
                .orElseThrow(() -> ApiException.notFound("NOTE_NOT_FOUND", "笔记不存在"));
    }

    private ReadingNoteDtos.NoteDto toDto(ReadingNote note) {
        return new ReadingNoteDtos.NoteDto(
                note.getId(),
                note.getNoteType(),
                note.getSelectedText(),
                note.getContextText(),
                note.getHeadingId(),
                note.getHeadingText(),
                note.getMemo(),
                readTree(note.getAiJson()),
                note.getPromptVersion(),
                note.getProvider(),
                note.getModel(),
                note.getGrammarTopicId(),
                note.getCreatedAt());
    }

    private JsonNode readTree(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception ex) {
            log.warn("Unparseable reading note ai_json for note {}: {}", json.length(), ex.getMessage());
            return null;
        }
    }
}
