package com.techenglish.concept;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Concept tree endpoints. The tree is global, so the controller does not need
 * the current user; SecurityConfig still requires a valid JWT for all routes.
 */
@RestController
@RequestMapping("/api/v1/concepts")
@RequiredArgsConstructor
public class ConceptController {

    private final ConceptService conceptService;

    @GetMapping("/tree")
    public ConceptDtos.TreeResponse tree() {
        return conceptService.tree();
    }

    @GetMapping("/nodes/{id}")
    public ConceptDtos.NodeDetail node(@PathVariable Long id) {
        return conceptService.node(id);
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
