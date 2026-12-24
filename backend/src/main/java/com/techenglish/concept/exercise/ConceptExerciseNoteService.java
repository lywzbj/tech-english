package com.techenglish.concept.exercise;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.List;

/**
 * Private per-question notes inside one stored concept-exercise attempt record.
 * The attempt belongs to one learner; every operation re-checks that ownership
 * with the current user id, and each note is stored with its author's
 * {@code user_id} so notes are never shared between accounts.
 */
@Service
@RequiredArgsConstructor
public class ConceptExerciseNoteService {

    private static final int MAX_CONTENT = 2000;

    private final ConceptExerciseNoteRepository noteRepository;
    private final ConceptExerciseAttemptRepository attemptRepository;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public ConceptExerciseNoteDtos.NoteListResponse list(Long userId, Long setId, Long attemptId) {
        requireOwnedAttempt(userId, setId, attemptId);
        List<ConceptExerciseNoteDtos.NoteDto> notes = noteRepository
                .findByUserIdAndAttemptIdAndDeletedOrderByQuestionIndexAscIdAsc(userId, attemptId, 0)
                .stream()
                .map(this::toDto)
                .toList();
        return new ConceptExerciseNoteDtos.NoteListResponse(notes);
    }

    @Transactional
    public ConceptExerciseNoteDtos.NoteDto create(Long userId, Long setId, Long attemptId,
                                                  ConceptExerciseNoteDtos.CreateRequest request) {
        ConceptExerciseAttempt attempt = requireOwnedAttempt(userId, setId, attemptId);
        int questionIndex = request.questionIndex();
        if (!questionExists(attempt, questionIndex)) {
            throw ApiException.badRequest("CONCEPT_EXERCISE_NOTE_QUESTION_INVALID", "题目不存在");
        }
        String content = requireContent(request.content());

        noteRepository
                .findByUserIdAndAttemptIdAndQuestionIndexAndDeleted(userId, attemptId, questionIndex, 0)
                .ifPresent(existing -> {
                    throw ApiException.conflict("CONCEPT_EXERCISE_NOTE_EXISTS",
                            "这道题已经记过笔记，可以直接编辑");
                });

        ConceptExerciseNote note = noteRepository
                .findAnyIncludingDeleted(userId, attemptId, questionIndex)
                .orElseGet(ConceptExerciseNote::new);
        note.setDeleted(0);
        note.setUserId(userId);
        note.setAttemptId(attemptId);
        note.setQuestionIndex(questionIndex);
        note.setContent(content);
        try {
            note = noteRepository.saveAndFlush(note);
        } catch (DataIntegrityViolationException ex) {
            // Lost a race with another request saving a note for the same question.
            throw ApiException.conflict("CONCEPT_EXERCISE_NOTE_EXISTS", "这道题已经记过笔记");
        }
        return toDto(note);
    }

    @Transactional
    public ConceptExerciseNoteDtos.NoteDto update(Long userId, Long noteId,
                                                  ConceptExerciseNoteDtos.UpdateRequest request) {
        ConceptExerciseNote note = requireOwnedNote(userId, noteId);
        note.setContent(requireContent(request.content()));
        return toDto(noteRepository.saveAndFlush(note));
    }

    @Transactional
    public void delete(Long userId, Long noteId) {
        noteRepository.delete(requireOwnedNote(userId, noteId));
    }

    private ConceptExerciseAttempt requireOwnedAttempt(Long userId, Long setId, Long attemptId) {
        return attemptRepository.findByIdAndUserIdAndSetId(attemptId, userId, setId)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_ATTEMPT_NOT_FOUND", "做题记录不存在"));
    }

    private ConceptExerciseNote requireOwnedNote(Long userId, Long noteId) {
        return noteRepository.findByIdAndUserIdAndDeleted(noteId, userId, 0)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_EXERCISE_NOTE_NOT_FOUND", "笔记不存在"));
    }

    private boolean questionExists(ConceptExerciseAttempt attempt, int questionIndex) {
        try {
            List<ConceptExerciseDtos.ResultItem> results = objectMapper.readValue(
                    attempt.getResultsJson(),
                    new TypeReference<List<ConceptExerciseDtos.ResultItem>>() {
                    });
            return results.stream().anyMatch(item -> item.index() == questionIndex);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not read concept exercise attempt snapshot", ex);
        }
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
            throw ApiException.badRequest("CONCEPT_EXERCISE_NOTE_TOO_LONG", "笔记内容不能超过 2000 个字符");
        }
        return content;
    }

    private ConceptExerciseNoteDtos.NoteDto toDto(ConceptExerciseNote note) {
        return new ConceptExerciseNoteDtos.NoteDto(
                note.getId(),
                note.getAttemptId(),
                note.getQuestionIndex(),
                note.getContent(),
                note.getCreatedAt(),
                note.getUpdatedAt());
    }
}
