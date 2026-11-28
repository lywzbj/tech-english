package com.techenglish.grammar;

import com.techenglish.identity.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/grammar")
@RequiredArgsConstructor
public class GrammarController {

    private final GrammarService grammarService;

    @GetMapping("/path")
    public GrammarDtos.GrammarPathResponse path(@AuthenticationPrincipal AuthUser user) {
        return grammarService.path(user.id());
    }

    @GetMapping("/topics/{slug}")
    public GrammarDtos.LessonResponse lesson(@AuthenticationPrincipal AuthUser user,
                                             @PathVariable String slug) {
        return grammarService.lesson(user.id(), slug);
    }

    @GetMapping("/topics/{slug}/papers")
    public GrammarDtos.PaperListResponse papers(@AuthenticationPrincipal AuthUser user,
                                                @PathVariable String slug) {
        return grammarService.papers(user.id(), slug);
    }

    @GetMapping("/papers/{paperId}")
    public GrammarDtos.PaperDetailResponse paper(@AuthenticationPrincipal AuthUser user,
                                                 @PathVariable Long paperId) {
        return grammarService.paper(user.id(), paperId);
    }

    /** Fills one batch of a not-yet-ready paper; a READY paper is returned unchanged. */
    @PostMapping("/papers/{paperId}/generate")
    public GrammarDtos.PaperGenerateResponse generate(@AuthenticationPrincipal AuthUser user,
                                                      @PathVariable Long paperId) {
        return grammarService.generatePaper(user.id(), paperId);
    }

    @PostMapping("/papers/{paperId}/attempts")
    public GrammarDtos.PaperAttemptsResponse submit(@AuthenticationPrincipal AuthUser user,
                                                    @PathVariable Long paperId,
                                                    @Valid @RequestBody GrammarDtos.AttemptsRequest request) {
        return grammarService.submitPaper(user.id(), paperId, request);
    }

    /** Knowledge tree (nodes + prerequisite edges + mastery) for the tree visualisation. */
    @GetMapping("/tree")
    public GrammarDtos.TreeResponse tree(@AuthenticationPrincipal AuthUser user) {
        return grammarService.tree(user.id());
    }

    /** Manually adds a knowledge point to the tree. */
    @PostMapping("/topics")
    public GrammarDtos.TreeNodeDto createTopic(@AuthenticationPrincipal AuthUser user,
                                               @Valid @RequestBody GrammarDtos.TopicCreateRequest request) {
        return grammarService.createTopic(user.id(), request);
    }

    /** Replaces the lesson body of a knowledge point (custom node authoring / local edits). */
    @PutMapping("/topics/{slug}/lesson")
    public void updateLesson(@AuthenticationPrincipal AuthUser user,
                             @PathVariable String slug,
                             @Valid @RequestBody GrammarDtos.LessonUpdateRequest request) {
        grammarService.updateLesson(user.id(), slug, request);
    }

    /** Soft-deletes the AI question pool of one topic so it can be regenerated. */
    @DeleteMapping("/topics/{slug}/questions")
    public GrammarDtos.ResetQuestionsResponse resetQuestions(@AuthenticationPrincipal AuthUser user,
                                                             @PathVariable String slug) {
        return grammarService.resetAiQuestions(user.id(), slug);
    }
}
