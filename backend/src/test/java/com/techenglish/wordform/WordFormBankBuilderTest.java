package com.techenglish.wordform;

import com.techenglish.dictionary.DictionaryDtos;
import com.techenglish.dictionary.DictionaryProvider;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Derivation rules of the dictionary-driven bank: the four adjective →
 * adverb families, the suffixed verb/noun/adjective families, and the
 * double check that drops pairs whose derived target is missing from the
 * dictionary or has the wrong part of speech.
 */
class WordFormBankBuilderTest {

    private final DictionaryProvider dictionaryProvider = mock(DictionaryProvider.class);
    private final WordFormBankBuilder builder = new WordFormBankBuilder(dictionaryProvider);

    private static DictionaryDtos.WordBrief brief(String word, String pos, String definition) {
        return new DictionaryDtos.WordBrief(0L, word, pos, definition, 1);
    }

    private Map<String, DictionaryDtos.WordBrief> stubDictionary(Map<String, String> words) {
        Map<String, DictionaryDtos.WordBrief> all = words.entrySet().stream()
                .collect(Collectors.toMap(e -> e.getKey(),
                        e -> brief(e.getKey(), e.getValue(), "释义（占位）"), (a, b) -> a));
        when(dictionaryProvider.isAvailable()).thenReturn(true);
        when(dictionaryProvider.listByPos(anyString(), anyInt())).thenAnswer(invocation -> {
            String pos = invocation.getArgument(0);
            return all.values().stream()
                    .filter(brief -> brief.pos().equals(pos)
                            || List.of(brief.pos().split(",")).contains(pos))
                    .toList();
        });
        return all;
    }

    private static Optional<WordFormBankBuilder.Prepared> find(List<WordFormBankBuilder.Prepared> bank,
                                                               String itemKey) {
        return bank.stream().filter(item -> item.itemKey().equals(itemKey)).findFirst();
    }

    @Test
    void derivesTheFourAdjectiveToAdverbFamilies() {
        stubDictionary(Map.of(
                "happy", "n,adj", "happily", "adv",
                "basic", "n,adj", "basically", "adv",
                "simple", "n,adj", "simply", "adv",
                "clear", "n,adj,adv", "clearly", "adv",
                "full", "n,vt,adj,adv", "fully", "n,adv"));

        List<WordFormBankBuilder.Prepared> bank = builder.build();

        assertThat(find(bank, "ADJ_ADVERB:ADJ_TO_ADV:happy"))
                .hasValueSatisfying(item -> {
                    assertThat(item.answer()).isEqualTo("happily");
                    assertThat(item.level()).isEqualTo(2);
                    assertThat(item.prompt()).startsWith("写出形容词 happy（");
                });
        assertThat(find(bank, "ADJ_ADVERB:ADJ_TO_ADV:basic"))
                .hasValueSatisfying(item -> {
                    assertThat(item.answer()).isEqualTo("basically");
                    assertThat(item.level()).isEqualTo(3);
                });
        assertThat(find(bank, "ADJ_ADVERB:ADJ_TO_ADV:simple"))
                .hasValueSatisfying(item -> assertThat(item.answer()).isEqualTo("simply"));
        assertThat(find(bank, "ADJ_ADVERB:ADJ_TO_ADV:clear"))
                .hasValueSatisfying(item -> assertThat(item.answer()).isEqualTo("clearly"));
        // full 结尾是 ll：直接加 -y。
        assertThat(find(bank, "ADJ_ADVERB:ADJ_TO_ADV:full"))
                .hasValueSatisfying(item -> assertThat(item.answer()).isEqualTo("fully"));
    }

    @Test
    void derivesAdverbToAdjectiveReverseItems() {
        stubDictionary(Map.of(
                "quick", "n,adj,adv", "quickly", "adv",
                "happy", "n,adj", "happily", "adv",
                "dramatic", "adj", "dramatically", "adv"));

        List<WordFormBankBuilder.Prepared> bank = builder.build();

        assertThat(find(bank, "ADJ_ADVERB:ADV_TO_ADJ:quickly"))
                .hasValueSatisfying(item -> {
                    assertThat(item.answer()).isEqualTo("quick");
                    assertThat(item.prompt()).startsWith("写出副词 quickly（");
                });
        assertThat(find(bank, "ADJ_ADVERB:ADV_TO_ADJ:happily"))
                .hasValueSatisfying(item -> assertThat(item.answer()).isEqualTo("happy"));
        assertThat(find(bank, "ADJ_ADVERB:ADV_TO_ADJ:dramatically"))
                .hasValueSatisfying(item -> assertThat(item.answer()).isEqualTo("dramatic"));
    }

    @Test
    void dropsPairsWhoseTargetIsMissingOrHasWrongPos() {
        stubDictionary(Map.of(
                // busy 的规则派生 busily 不在词库 → 跳过。
                "busy", "n,adj",
                // slow 的派生 slowly 在库但 pos 只有 n（非 adv）→ 跳过。
                "slow", "n,adj", "slowly", "n",
                // wrong 的派生 wrongly 在库且是 adv → 保留。
                "wrong", "adj", "wrongly", "adj,adv"));

        List<WordFormBankBuilder.Prepared> bank = builder.build();

        assertThat(find(bank, "ADJ_ADVERB:ADJ_TO_ADV:busy")).isEmpty();
        assertThat(find(bank, "ADJ_ADVERB:ADJ_TO_ADV:slow")).isEmpty();
        assertThat(find(bank, "ADJ_ADVERB:ADJ_TO_ADV:wrong")).isPresent();
    }

    @Test
    void derivesVerbAndNounAndAdjectiveSuffixFamilies() {
        stubDictionary(Map.ofEntries(
                Map.entry("want", "vt"), Map.entry("wanted", "v"),
                Map.entry("study", "vt,vi"), Map.entry("studied", "v"),
                Map.entry("hope", "vt"), Map.entry("hoped", "v"),
                Map.entry("like", "vt,vi"), Map.entry("liking", "v"),
                Map.entry("watch", "vt"), Map.entry("watches", "v"),
                Map.entry("city", "n"), Map.entry("cities", "n"),
                Map.entry("box", "n"), Map.entry("boxes", "n"),
                Map.entry("big", "adj"), Map.entry("bigger", "adj"),
                Map.entry("brave", "n,adj"), Map.entry("bravest", "adj"),
                Map.entry("bright", "adj"), Map.entry("brightest", "adj")));

        List<WordFormBankBuilder.Prepared> bank = builder.build();

        assertThat(find(bank, "VERB_PAST:-:want"))
                .hasValueSatisfying(item -> assertThat(item.answer()).isEqualTo("wanted"));
        // want 以 e 结尾 → +d；hope 同理。
        assertThat(find(bank, "VERB_PAST:-:hope"))
                .hasValueSatisfying(item -> {
                    assertThat(item.answer()).isEqualTo("hoped");
                    assertThat(item.level()).isEqualTo(1);
                });
        assertThat(find(bank, "VERB_PAST:-:study"))
                .hasValueSatisfying(item -> {
                    assertThat(item.answer()).isEqualTo("studied");
                    assertThat(item.level()).isEqualTo(3);
                });
        assertThat(find(bank, "VERB_PAST_PARTICIPLE:-:want")).isPresent();
        assertThat(find(bank, "VERB_PRESENT_PARTICIPLE:-:like"))
                .hasValueSatisfying(item -> {
                    assertThat(item.answer()).isEqualTo("liking");
                    assertThat(item.level()).isEqualTo(2);
                });
        assertThat(find(bank, "VERB_THIRD_PERSON:-:watch"))
                .hasValueSatisfying(item -> {
                    assertThat(item.answer()).isEqualTo("watches");
                    assertThat(item.level()).isEqualTo(2);
                });
        assertThat(find(bank, "NOUN_PLURAL:-:city"))
                .hasValueSatisfying(item -> {
                    assertThat(item.answer()).isEqualTo("cities");
                    assertThat(item.level()).isEqualTo(3);
                });
        assertThat(find(bank, "NOUN_PLURAL:-:box"))
                .hasValueSatisfying(item -> assertThat(item.answer()).isEqualTo("boxes"));
        assertThat(find(bank, "ADJ_COMPARATIVE:-:big"))
                .hasValueSatisfying(item -> assertThat(item.answer()).isEqualTo("bigger"));
        assertThat(find(bank, "ADJ_SUPERLATIVE:-:brave"))
                .hasValueSatisfying(item -> {
                    assertThat(item.answer()).isEqualTo("bravest");
                    assertThat(item.level()).isEqualTo(2);
                });
        assertThat(find(bank, "ADJ_SUPERLATIVE:-:bright")).isPresent();
    }

    @Test
    void skipsNonLowercaseOrTooLongOrPluralLookingLemmas() {
        stubDictionary(Map.of(
                "API", "n,adj", "APIly", "adv",          // 大写缩写 → 跳过
                "do sth", "n", "do sths", "n",           // 含空格 → 跳过
                "unnecessarilysuperlongwordform", "adv", "x", "n"));

        List<WordFormBankBuilder.Prepared> bank = builder.build();

        assertThat(bank).isEmpty();
    }

    @Test
    void emptyBankWhenDictionaryUnavailable() {
        when(dictionaryProvider.isAvailable()).thenReturn(false);

        assertThat(builder.build()).isEmpty();
    }

    @Test
    void hintsComeFromTheFirstSenseAndDropThePosMarker() {
        stubDictionary(Map.of(
                "clear", "n,adj,adv", "clearly", "adj,adv"));
        when(dictionaryProvider.listByPos(anyString(), anyInt())).thenAnswer(invocation -> {
            String pos = invocation.getArgument(0);
            Map<String, DictionaryDtos.WordBrief> all = Map.of(
                    "clear", new DictionaryDtos.WordBrief(1, "clear", "n,adj,adv",
                            "adj. 晴朗的；清楚的 | n. 清楚", 2),
                    "clearly", new DictionaryDtos.WordBrief(2, "clearly", "adj,adv",
                            "adv. 清楚地", 1));
            return all.values().stream()
                    .filter(brief -> brief.pos().equals(pos)
                            || List.of(brief.pos().split(",")).contains(pos))
                    .toList();
        });

        List<WordFormBankBuilder.Prepared> bank = builder.build();

        assertThat(find(bank, "ADJ_ADVERB:ADJ_TO_ADV:clear"))
                .hasValueSatisfying(item -> assertThat(item.hint()).isEqualTo("晴朗的；清楚的"));
    }

    @Test
    void lemmaAlreadyEndingInSIsSkippedForPlural() {
        stubDictionary(Map.of(
                "bus", "n", "buses", "n",
                "news", "n", "newss", "n"));

        List<WordFormBankBuilder.Prepared> bank = builder.build();

        assertThat(find(bank, "NOUN_PLURAL:-:bus")).isPresent();
        assertThat(find(bank, "NOUN_PLURAL:-:news")).isEmpty();
    }
}
