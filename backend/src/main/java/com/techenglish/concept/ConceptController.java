package com.techenglish.concept;

import com.techenglish.identity.AuthUser;
import com.techenglish.review.DailyReviewService;
import com.techenglish.review.ReviewDtos;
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

/**
 * Concept tree endpoints. The tree is global, so most operations do not need
 * the current user; recording a study/review is per-account. SecurityConfig
 * still requires a valid JWT for all routes.
 */
@RestController
@RequestMapping("/api/v1/concepts")
@RequiredArgsConstructor
public class ConceptController {

    private final ConceptService conceptService;
    private final DailyReviewService dailyReviewService;

    @GetMapping("/tree")
    public ConceptDtos.TreeResponse tree() {
        return conceptService.tree();
    }

    @GetMapping("/nodes/{id}")
    public ConceptDtos.NodeDetail node(@PathVariable Long id) {
        return conceptService.node(id);
    }

    /** 打开讲义时记录一次学习/回顾，推进艾宾浩斯复习计划。 */
    @PostMapping("/nodes/{id}/study")
    public ReviewDtos.StudyRecordResponse study(@AuthenticationPrincipal AuthUser user,
                                                @PathVariable Long id) {
        return dailyReviewService.recordStudy(user.id(), id);
    }

    @PostMapping("/directories")
    public ConceptDtos.NodeDetail createDirectory(
            @Valid @RequestBody ConceptDtos.DirectoryCreateRequest request) {
        return conceptService.createDirectory(request);
    }

    @PostMapping("/nodes")
    public ConceptDtos.NodeDetail createNode(@Valid @RequestBody ConceptDtos.NodeCreateRequest request) {
        return conceptService.createNode(request);
    }

    @PutMapping("/nodes/{id}")
    public ConceptDtos.NodeDetail updateNode(@PathVariable Long id,
                                             @Valid @RequestBody ConceptDtos.NodeUpdateRequest request) {
        return conceptService.updateNode(id, request);
    }

    @DeleteMapping("/nodes/{id}")
    public void deleteNode(@PathVariable Long id) {
        conceptService.deleteNode(id);
    }
}
