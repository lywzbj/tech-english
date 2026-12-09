package com.techenglish.concept.exercise;

import com.techenglish.identity.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Concept-practice endpoints. The concept tree is global, but every set here is
 * scoped to the authenticated learner.
 */
@RestController
@RequestMapping("/api/v1/concepts")
@RequiredArgsConstructor
public class ConceptExerciseController {

    private final ConceptExerciseService exerciseService;

    /** Difficulty metadata + AI availability + this learner's generated sets. */
    @GetMapping("/nodes/{id}/exercises")
    public ConceptExerciseDtos.SetupResponse setup(@AuthenticationPrincipal AuthUser user,
                                                   @PathVariable Long id) {
        return exerciseService.setup(user.id(), id);
    }

    /** Generates a complete paper synchronously (may take 1–3 minutes). */
    @PostMapping("/nodes/{id}/exercises")
    public ConceptExerciseDtos.SetDetail generate(@AuthenticationPrincipal AuthUser user,
                                                  @PathVariable Long id,
                                                  @Valid @RequestBody ConceptExerciseDtos.GenerateRequest request) {
        return exerciseService.generate(user.id(), id, request.difficulty());
    }

    /** Answer-free paper for the answering page. */
    @GetMapping("/exercises/{setId}")
    public ConceptExerciseDtos.SetDetail detail(@AuthenticationPrincipal AuthUser user,
                                                @PathVariable Long setId) {
        return exerciseService.detail(user.id(), setId);
    }

    /** Grades one submission; open answers are judged in one batched AI call. */
    @PostMapping("/exercises/{setId}/attempts")
    public ConceptExerciseDtos.SubmitResponse submit(@AuthenticationPrincipal AuthUser user,
                                                     @PathVariable Long setId,
                                                     @Valid @RequestBody ConceptExerciseDtos.SubmitRequest request) {
        return exerciseService.submit(user.id(), setId, request);
    }

    /** Every submitted sitting of one set, newest first. */
    @GetMapping("/exercises/{setId}/attempts")
    public ConceptExerciseDtos.AttemptHistory history(@AuthenticationPrincipal AuthUser user,
                                                      @PathVariable Long setId) {
        return exerciseService.history(user.id(), setId);
    }

    /** One stored sitting, including the per-question review snapshot. */
    @GetMapping("/exercises/{setId}/attempts/{attemptId}")
    public ConceptExerciseDtos.AttemptDetail attemptDetail(@AuthenticationPrincipal AuthUser user,
                                                           @PathVariable Long setId,
                                                           @PathVariable Long attemptId) {
        return exerciseService.attemptDetail(user.id(), setId, attemptId);
    }
}
