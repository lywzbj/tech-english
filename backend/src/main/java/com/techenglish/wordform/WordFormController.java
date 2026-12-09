package com.techenglish.wordform;

import com.techenglish.identity.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Word-form drill endpoints. The bank is shared content; sessions, answers and
 * progress are scoped to the authenticated learner.
 */
@RestController
@RequestMapping("/api/v1/word-forms")
@RequiredArgsConstructor
public class WordFormController {

    private final WordFormService wordFormService;

    @GetMapping("/overview")
    public WordFormDtos.OverviewResponse overview(@AuthenticationPrincipal AuthUser user,
                                                  @RequestParam(required = false) Integer level) {
        return wordFormService.overview(user.id(), level);
    }

    @PostMapping("/sessions")
    public WordFormDtos.StartResponse start(@AuthenticationPrincipal AuthUser user,
                                            @Valid @RequestBody WordFormDtos.StartRequest request) {
        return wordFormService.start(user.id(), request);
    }

    /** Answer-free questions for the practice page; answered items include feedback for resume. */
    @GetMapping("/sessions/{sessionId}")
    public WordFormDtos.SessionDetail detail(@AuthenticationPrincipal AuthUser user,
                                             @PathVariable Long sessionId) {
        return wordFormService.detail(user.id(), sessionId);
    }

    /** Grades one item immediately and records cumulative progress. */
    @PostMapping("/sessions/{sessionId}/answers")
    public WordFormDtos.AnswerResponse answer(@AuthenticationPrincipal AuthUser user,
                                              @PathVariable Long sessionId,
                                              @Valid @RequestBody WordFormDtos.AnswerRequest request) {
        return wordFormService.answer(user.id(), sessionId, request);
    }

    @PostMapping("/sessions/{sessionId}/finish")
    public WordFormDtos.SessionResult finish(@AuthenticationPrincipal AuthUser user,
                                             @PathVariable Long sessionId) {
        return wordFormService.finish(user.id(), sessionId);
    }
}
