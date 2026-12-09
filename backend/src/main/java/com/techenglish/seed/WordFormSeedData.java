package com.techenglish.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.wordform.WordFormCategory;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Loads and validates the built-in word-form bank. One JSON file per category
 * under {@code seed/word-forms/}; prompts are generated from the category so
 * every item uses the same wording.
 *
 * <p>Validation fails at startup instead of persisting half a bank: levels must
 * be 1–3, countability answers must be one of their options, accepted variants
 * must include the canonical answer, keys must be unique and every category
 * needs at least 20 items.
 */
public final class WordFormSeedData {

    private static final String SEED_ROOT = "seed/word-forms/";
    private static final int MIN_PER_CATEGORY = 20;
    private static final int MIN_TOTAL = 250;
    private static final int MAX_LEMMA = 80;
    private static final int MAX_ANSWER = 120;
    private static final int MAX_PROMPT = 500;
    private static final int MAX_HINT = 80;
    private static final List<String> DEFAULT_COUNTABILITY_OPTIONS =
            List.of("可数名词", "不可数名词");

    public record CategoryFile(String category, List<ItemSeed> items) {
        public CategoryFile {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    public record ItemSeed(
            Integer level,
            String lemma,
            String hint,
            String direction,
            List<String> options,
            String answer,
            List<String> accepted,
            String explanation,
            String example) {

        public ItemSeed {
            options = options == null ? List.of() : List.copyOf(options);
            accepted = accepted == null ? List.of() : List.copyOf(accepted);
        }
    }

    /** A seed item with its generated prompt, normalised direction and key. */
    public record Prepared(
            WordFormCategory category,
            int level,
            String lemma,
            String hint,
            List<String> options,
            String answer,
            List<String> accepted,
            String explanation,
            String example,
            String prompt,
            String itemKey) {
    }

    private WordFormSeedData() {
    }

    public static List<Prepared> load(ObjectMapper objectMapper) {
        List<Prepared> prepared = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (WordFormCategory category : WordFormCategory.values()) {
            String resource = SEED_ROOT + category.getSeedFile();
            CategoryFile file = read(objectMapper, resource);
            if (!category.name().equals(file.category())) {
                throw new IllegalStateException("Word-form seed category mismatch in " + resource
                        + ": expected " + category.name() + " but was " + file.category());
            }
            if (file.items().size() < MIN_PER_CATEGORY) {
                throw new IllegalStateException("Word-form seed category " + category.name()
                        + " needs at least " + MIN_PER_CATEGORY + " items, found " + file.items().size());
            }
            for (ItemSeed item : file.items()) {
                Prepared value = prepare(category, item);
                if (!keys.add(value.itemKey())) {
                    throw new IllegalStateException("Word-form seed repeats an item key: "
                            + value.itemKey());
                }
                prepared.add(value);
            }
        }
        if (prepared.size() < MIN_TOTAL) {
            throw new IllegalStateException("Word-form seed needs at least " + MIN_TOTAL
                    + " items, found " + prepared.size());
        }
        return List.copyOf(prepared);
    }

    private static CategoryFile read(ObjectMapper objectMapper, String resource) {
        try (InputStream input = new ClassPathResource(resource).getInputStream()) {
            CategoryFile file = objectMapper.readValue(input, CategoryFile.class);
            if (file == null) {
                throw new IllegalStateException("Word-form seed is empty: " + resource);
            }
            return file;
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read word-form seed " + resource, ex);
        }
    }

    private static Prepared prepare(WordFormCategory category, ItemSeed item) {
        if (item == null) {
            throw new IllegalStateException("Word-form seed has a null item in " + category.name());
        }
        int level = item.level() == null ? 0 : item.level();
        if (level < 1 || level > 3) {
            throw new IllegalStateException("Word-form seed level must be 1-3: "
                    + category.name() + " / " + item.lemma());
        }
        String lemma = requireText(item.lemma(), "lemma", category);
        if (lemma.length() > MAX_LEMMA) {
            throw new IllegalStateException("Word-form seed lemma is too long: " + lemma);
        }
        String answer = requireText(item.answer(), "answer", category);
        if (answer.length() > MAX_ANSWER) {
            throw new IllegalStateException("Word-form seed answer is too long: " + answer);
        }
        String explanation = requireText(item.explanation(), "explanation", category);
        String hint = trimToNull(item.hint());
        if (hint != null && hint.length() > MAX_HINT) {
            throw new IllegalStateException("Word-form seed hint is too long: " + hint);
        }

        String direction = trimToNull(item.direction());
        if (category == WordFormCategory.ADJ_ADVERB) {
            direction = direction == null
                    ? WordFormCategory.DIRECTION_ADJ_TO_ADV
                    : direction.toUpperCase(Locale.ROOT);
            if (!WordFormCategory.DIRECTION_ADJ_TO_ADV.equals(direction)
                    && !WordFormCategory.DIRECTION_ADV_TO_ADJ.equals(direction)) {
                throw new IllegalStateException("Word-form seed has an invalid direction: " + direction);
            }
        } else if (direction != null) {
            throw new IllegalStateException("Word-form seed direction is only valid for ADJ_ADVERB: "
                    + category.name() + " / " + lemma);
        }

        List<String> options = item.options().stream().map(String::strip).toList();
        if (category == WordFormCategory.NOUN_COUNTABILITY) {
            options = options.isEmpty() ? DEFAULT_COUNTABILITY_OPTIONS : options;
            if (options.size() < 2 || options.stream().anyMatch(String::isBlank)) {
                throw new IllegalStateException("Countability options must be two or more non-blank choices: "
                        + lemma);
            }
            if (options.stream().noneMatch(option -> option.equals(answer))) {
                throw new IllegalStateException("Countability answer must be one of its options: "
                        + lemma + " / " + answer);
            }
        } else if (!options.isEmpty()) {
            throw new IllegalStateException("Word-form seed options are only valid for countability: "
                    + category.name() + " / " + lemma);
        }

        List<String> accepted = item.accepted().isEmpty() ? List.of(answer) : item.accepted().stream()
                .map(String::strip)
                .filter(value -> !value.isEmpty())
                .toList();
        if (accepted.stream().noneMatch(value -> normalize(value).equals(normalize(answer)))) {
            throw new IllegalStateException("Word-form seed accepted variants must include the answer: "
                    + lemma);
        }

        String prompt = category == WordFormCategory.NOUN_COUNTABILITY
                ? category.countabilityPrompt(lemma, hint, options.size() > 2)
                : category.prompt(lemma, hint, direction);
        if (prompt.length() > MAX_PROMPT) {
            throw new IllegalStateException("Word-form seed prompt is too long: " + prompt);
        }
        String key = category.name() + ":"
                + (direction == null ? "-" : direction) + ":"
                + lemma.toLowerCase(Locale.ROOT);
        return new Prepared(category, level, lemma, hint, options, answer, accepted,
                explanation, trimToNull(item.example()), prompt, key);
    }

    private static String requireText(String value, String field, WordFormCategory category) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Word-form seed " + field + " is blank in "
                    + category.name());
        }
        return value.strip();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String normalize(String value) {
        return value.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
