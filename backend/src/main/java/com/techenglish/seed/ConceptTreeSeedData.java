package com.techenglish.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Built-in grammar-concept skeleton for the five exam stages the learner asked
 * for: 初中, 高中, CET-4, CET-6 and IELTS 7. The JSON fixes the taxonomy
 * (stage → category → knowledge point). A knowledge node may also carry a
 * one-line summary and reference a Markdown lecture under {@code seed/}; the
 * seeder copies both into the node, so a fresh database already has the
 * junior word-formation lectures. Leaves without a lecture stay empty for
 * later authoring.
 *
 * <p>A node with children and neither a lecture nor a summary becomes a
 * DIRECTORY; a node with a lecture or summary stays a KNOWLEDGE node even when
 * it also carries child knowledge points. This lets a knowledge topic keep its
 * overview or split chapters while children stay attached to it. Sibling names
 * are unique case-insensitively, matching the tree contract in
 * {@code ConceptService}.
 */
public final class ConceptTreeSeedData {

    public static final String RESOURCE = "seed/concept-tree.json";
    private static final String SEED_ROOT = "seed/";
    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_SUMMARY_LENGTH = 500;
    private static final int MAX_DEPTH = 10;

    public record NodeSeed(String name, String summary, String lecture, List<NodeSeed> children) {

        public NodeSeed {
            children = children == null ? List.of() : List.copyOf(children);
        }

        /**
         * Nodes without a lecture or summary are organizational directories.
         * Knowledge nodes may keep a summary/lecture and still contain children.
         */
        public boolean directory() {
            return !children.isEmpty() && !hasText(lecture) && !hasText(summary);
        }
    }

    private ConceptTreeSeedData() {
    }

    public static List<NodeSeed> stages(ObjectMapper objectMapper) {
        try (InputStream input = new ClassPathResource(RESOURCE).getInputStream()) {
            List<NodeSeed> stages = objectMapper.readValue(input, objectMapper.getTypeFactory()
                    .constructCollectionType(List.class, NodeSeed.class));
            validate(stages);
            return stages;
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read concept tree seed " + RESOURCE, ex);
        }
    }

    /**
     * Loads a Markdown lecture referenced by {@link NodeSeed#lecture()}. The
     * path is relative to {@code src/main/resources/seed/}.
     */
    public static String readLecture(String lecture) {
        if (!hasText(lecture)) {
            return null;
        }
        String resource = SEED_ROOT + lecture.strip();
        try (InputStream input = new ClassPathResource(resource).getInputStream()) {
            String markdown = new String(input.readAllBytes(), StandardCharsets.UTF_8).strip();
            if (markdown.isEmpty()) {
                throw new IllegalStateException("Concept lecture seed is empty: " + resource);
            }
            return markdown;
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read concept lecture seed " + resource, ex);
        }
    }

    /** Same normalisation the concept service applies before persisting a name. */
    public static String normalizeName(String name) {
        return Normalizer.normalize(
                name.strip().replaceAll("[\\s\\p{Z}]+", " "), Normalizer.Form.NFC);
    }

    private static void validate(List<NodeSeed> stages) {
        if (stages == null || stages.isEmpty()) {
            throw new IllegalStateException("Concept tree seed " + RESOURCE + " is empty");
        }
        validateLevel(stages, 1);
    }

    private static void validateLevel(List<NodeSeed> nodes, int depth) {
        if (depth > MAX_DEPTH) {
            throw new IllegalStateException("Concept tree seed is deeper than " + MAX_DEPTH);
        }
        Set<String> names = new HashSet<>();
        for (NodeSeed node : nodes) {
            if (node == null || node.name() == null) {
                throw new IllegalStateException("Concept tree seed has a node without a name");
            }
            String name = normalizeName(node.name());
            if (name.isBlank()) {
                throw new IllegalStateException("Concept tree seed has a blank node name");
            }
            if (name.length() > MAX_NAME_LENGTH) {
                throw new IllegalStateException(
                        "Concept tree seed name exceeds " + MAX_NAME_LENGTH + " chars: " + name);
            }
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new IllegalStateException("Concept tree seed repeats a sibling name: " + name);
            }
            if (hasText(node.summary())
                    && node.summary().strip().length() > MAX_SUMMARY_LENGTH) {
                throw new IllegalStateException("Concept tree seed summary exceeds "
                        + MAX_SUMMARY_LENGTH + " chars: " + name);
            }
            if (hasText(node.lecture())) {
                // Fail at startup rather than persisting half of the lectures.
                readLecture(node.lecture());
            }
            validateLevel(node.children(), depth + 1);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
