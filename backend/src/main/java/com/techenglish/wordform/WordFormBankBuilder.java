package com.techenglish.wordform;

import com.techenglish.dictionary.DictionaryDtos;
import com.techenglish.dictionary.DictionaryProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Derives the word-form drill bank from the offline dictionary at startup:
 * every item comes from the dictionary (no hand-written seed JSON, no AI).
 *
 * <p>For each category a lemma is taken from {@code listByPos} (e.g. adjectives
 * for ADJ_ADVERB), the target form is produced by a fixed spelling rule, and
 * the pair is kept only when the derived target also exists in the dictionary
 * and its own pos contains the expected target pos. That double check makes
 * the graded answer a real dictionary headword with the right part of speech.
 *
 * <p>Levels follow rule specificity: plain suffixes are level 1, letter
 * changes (drop e, consonant + y) are level 2, and the rarer -ally / -ies /
 * -ves family is level 3. NOUN_COUNTABILITY has no reliable signal in the
 * dictionary and derives nothing.
 */
@Component
public class WordFormBankBuilder {

    /** 每类词性最多取多少候选词去派生；常用词（义项多）优先。 */
    private static final int POS_SCAN_LIMIT = 6000;
    private static final int MAX_HINT_CHARS = 60;
    private static final int MAX_BANK_PER_CATEGORY = 1200;
    private static final int MAX_WORD_CHARS = 20;

    /** 副词与形容词同形的词：派生 +ly 反而教错（fast 的副词就是 fast）。 */
    private static final java.util.Set<String> FLAT_ADVERBS = java.util.Set.of(
            "fast", "hard", "early", "late", "high", "low", "deep", "long", "straight",
            "far", "near", "well", "better", "best", "little", "much", "most", "daily",
            "weekly", "monthly", "yearly", "hourly", "quarterly", "friendly", "likely",
            "lonely", "lovely", "silly", "ugly", "costly", "deadly", "lively", "cowardly",
            "niggardly", "miserly", "elderly", "timely");

    /** A derived item, ready for the seeder's upsert; same shape as the old JSON seed. */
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

    /** One spelling rule: how to build the target and how to explain it. */
    private record Rule(String suffix, String explanation) {
    }

    private final DictionaryProvider dictionaryProvider;

    public WordFormBankBuilder(DictionaryProvider dictionaryProvider) {
        this.dictionaryProvider = dictionaryProvider;
    }

    /** Builds the whole bank; empty when the dictionary is unavailable. */
    public List<Prepared> build() {
        if (!dictionaryProvider.isAvailable()) {
            return List.of();
        }
        Map<String, DictionaryDtos.WordBrief> byWord = new HashMap<>();
        for (String pos : List.of("n", "adj", "adv", "vt", "vi", "v")) {
            for (DictionaryDtos.WordBrief brief : dictionaryProvider.listByPos(pos, POS_SCAN_LIMIT)) {
                byWord.putIfAbsent(brief.word().toLowerCase(Locale.ROOT), brief);
            }
        }

        List<Prepared> bank = new ArrayList<>();
        bank.addAll(buildAdjAdverb(byWord));
        bank.addAll(buildSuffixCategory(byWord, new String[]{"adj"}, "adj",
                WordFormCategory.ADJ_COMPARATIVE, "er"));
        bank.addAll(buildSuffixCategory(byWord, new String[]{"adj"}, "adj",
                WordFormCategory.ADJ_SUPERLATIVE, "est"));
        bank.addAll(buildSuffixCategory(byWord, new String[]{"vt", "vi", "v"}, "v",
                WordFormCategory.VERB_PAST, "ed"));
        bank.addAll(buildSuffixCategory(byWord, new String[]{"vt", "vi", "v"}, "v",
                WordFormCategory.VERB_PAST_PARTICIPLE, "ed"));
        bank.addAll(buildSuffixCategory(byWord, new String[]{"vt", "vi", "v"}, "v",
                WordFormCategory.VERB_PRESENT_PARTICIPLE, "ing"));
        bank.addAll(buildSuffixCategory(byWord, new String[]{"vt", "vi", "v"}, "v",
                WordFormCategory.VERB_THIRD_PERSON, "s"));
        bank.addAll(buildNounPlural(byWord));
        return bank;
    }

    // ---- 形容词 ↔ 副词 -------------------------------------------------------

    private List<Prepared> buildAdjAdverb(Map<String, DictionaryDtos.WordBrief> byWord) {
        List<Prepared> items = new ArrayList<>();
        for (DictionaryDtos.WordBrief adj : dictionaryProvider.listByPos("adj", POS_SCAN_LIMIT)) {
            String lemma = cleanLemma(adj.word());
            if (lemma == null) {
                continue;
            }
            Derived derived = adjToAdv(lemma);
            if (derived == null || !isTarget(byWord, derived.word(), "adv")) {
                continue;
            }
            items.add(prepared(WordFormCategory.ADJ_ADVERB, derived.level(), lemma,
                    hint(adj), derived.word(), derived.explanation(),
                    WordFormCategory.DIRECTION_ADJ_TO_ADV));
        }
        for (DictionaryDtos.WordBrief adv : dictionaryProvider.listByPos("adv", POS_SCAN_LIMIT)) {
            String lemma = cleanLemma(adv.word());
            if (lemma == null) {
                continue;
            }
            Derived derived = advToAdj(lemma);
            if (derived == null || !isTarget(byWord, derived.word(), "adj")) {
                continue;
            }
            items.add(prepared(WordFormCategory.ADJ_ADVERB, derived.level(), lemma,
                    hint(adv), derived.word(), derived.explanation(),
                    WordFormCategory.DIRECTION_ADV_TO_ADJ));
        }
        return limit(items);
    }

    private static Derived adjToAdv(String lemma) {
        // 这些形容词的副词就是本身（flat adverbs），派生 +ly 反而教错。
        if (FLAT_ADVERBS.contains(lemma)) {
            return null;
        }
        if (lemma.endsWith("ic")) {
            return new Derived(lemma + "ally", 3, "以 -ic 结尾的形容词加 -ally。");
        }
        if (lemma.endsWith("le")) {
            return new Derived(lemma.substring(0, lemma.length() - 1) + "y", 2,
                    "以 -le 结尾，去 e 加 -y。");
        }
        if (lemma.endsWith("y") && !isVowel(lemma.charAt(lemma.length() - 2))) {
            return new Derived(lemma.substring(0, lemma.length() - 1) + "ily", 2,
                    "辅音字母 + y 结尾，变 y 为 i 再加 -ly。");
        }
        if (lemma.endsWith("ll")) {
            return new Derived(lemma + "y", 1, "以 -ll 结尾直接加 -y。");
        }
        return new Derived(lemma + "ly", 1, "一般情况下直接加 -ly。");
    }

    private static Derived advToAdj(String adv) {
        if (adv.endsWith("ically")) {
            return new Derived(adv.substring(0, adv.length() - 4), 3, "去掉 -ally（-ic 形容词）加 -ic。");
        }
        if (adv.endsWith("ally")) {
            return new Derived(adv.substring(0, adv.length() - 2), 3, "去掉多余的 l 得到 -al 形容词。");
        }
        if (adv.endsWith("ily")) {
            return new Derived(adv.substring(0, adv.length() - 3) + "y", 2,
                    "以 -ily 结尾，变 i 为 y 得到辅音 + y 形容词。");
        }
        if (adv.endsWith("y") && !adv.endsWith("ly")) {
            return null; // 形容词本身（如 early），不是派生副词，跳过。
        }
        if (!adv.endsWith("ly")) {
            return null; // fast/hard 等与形容词同形的副词无法派生，跳过。
        }
        String base = adv.substring(0, adv.length() - 2);
        return new Derived(base, 1, "去掉 -ly 得到形容词。");
    }

    // ---- 规则后缀类（比较级/最高级/动词变形） --------------------------------

    private List<Prepared> buildSuffixCategory(Map<String, DictionaryDtos.WordBrief> byWord,
                                               String[] sourcePositions, String targetPos,
                                               WordFormCategory category,
                                               String plainSuffix) {
        List<Prepared> items = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String sourcePos : sourcePositions) {
            for (DictionaryDtos.WordBrief brief
                    : dictionaryProvider.listByPos(sourcePos, POS_SCAN_LIMIT)) {
                String lemma = cleanLemma(brief.word());
                if (lemma == null || !seen.add(lemma)) {
                    continue;
                }
                Derived derived = pickDerived(byWord, lemma, plainSuffix, targetPos);
                if (derived == null) {
                    continue;
                }
                items.add(prepared(category, derived.level(), lemma, hint(brief),
                        derived.word(), derived.explanation(), null));
            }
        }
        return limit(items);
    }

    /**
     * 先试常规派生；不行再试「辅元辅」双写末辅音（big → bigger、run → running、
     * stop → stopped）。两个候选都按词库双验证取舍，都不在库才放弃。
     */
    private Derived pickDerived(Map<String, DictionaryDtos.WordBrief> byWord,
                                String lemma, String plainSuffix, String targetPos) {
        Derived plain = suffixForm(lemma, plainSuffix);
        if (plain != null && isTarget(byWord, plain.word(), targetPos)) {
            return plain;
        }
        Derived doubled = null;
        if (needsDoubling(lemma)) {
            doubled = suffixForm(lemma + lemma.charAt(lemma.length() - 1), plainSuffix);
        }
        if (doubled != null && isTarget(byWord, doubled.word(), targetPos)) {
            return new Derived(doubled.word(), 3, "辅元辅结构，双写末尾辅音字母再加后缀。");
        }
        return null;
    }

    /** 单音节且末尾为「辅元辅」（w/x/y 除外）时双写（big→bigger、stop→stopped）。 */
    private static boolean needsDoubling(String lemma) {
        int n = lemma.length();
        if (n < 3 || isVowel(lemma.charAt(n - 1))
                || "wxy".indexOf(lemma.charAt(n - 1)) >= 0
                || !isVowel(lemma.charAt(n - 2))
                || isVowel(lemma.charAt(n - 3))) {
            return false;
        }
        int vowels = 0;
        for (int i = 0; i < n; i++) {
            if (isVowel(lemma.charAt(i))) {
                vowels++;
            }
        }
        return vowels == 1;
    }

    /** Spelling rules shared by the suffixed categories. */
    private static Derived suffixForm(String lemma, String plainSuffix) {
        boolean dropsE = lemma.endsWith("e");
        boolean consonantY = lemma.endsWith("y") && !isVowel(lemma.charAt(lemma.length() - 2));
        return switch (plainSuffix) {
            case "er" -> dropsE
                    ? new Derived(lemma.substring(0, lemma.length() - 1) + "er", 2,
                            "以不发音的 e 结尾，去 e 加 -er。")
                    : consonantY
                            ? new Derived(lemma.substring(0, lemma.length() - 1) + "ier", 3,
                                    "辅音字母 + y 结尾，变 y 为 i 再加 -er。")
                            : new Derived(lemma + "er", 1, "一般情况下直接加 -er。");
            case "est" -> dropsE
                    ? new Derived(lemma.substring(0, lemma.length() - 1) + "est", 2,
                            "以不发音的 e 结尾，去 e 加 -est。")
                    : consonantY
                            ? new Derived(lemma.substring(0, lemma.length() - 1) + "iest", 3,
                                    "辅音字母 + y 结尾，变 y 为 i 再加 -est。")
                            : new Derived(lemma + "est", 1, "一般情况下直接加 -est。");
            case "ed" -> dropsE
                    ? new Derived(lemma + "d", 1, "以 e 结尾，直接加 -d。")
                    : consonantY
                            ? new Derived(lemma.substring(0, lemma.length() - 1) + "ied", 3,
                                    "辅音字母 + y 结尾，变 y 为 i 再加 -ed。")
                            : new Derived(lemma + "ed", 1, "一般情况下直接加 -ed。");
            case "ing" -> dropsE
                    ? new Derived(lemma.substring(0, lemma.length() - 1) + "ing", 2,
                            "以不发音的 e 结尾，去 e 加 -ing。")
                    : new Derived(lemma + "ing", 1, "一般情况下直接加 -ing。");
            case "s" -> suffixThirdPerson(lemma);
            default -> throw new IllegalArgumentException("Unsupported suffix: " + plainSuffix);
        };
    }

    private static Derived suffixThirdPerson(String lemma) {
        if (lemma.matches(".*[sxz]") || lemma.endsWith("ch") || lemma.endsWith("sh")) {
            return new Derived(lemma + "es", 2, "以 s/x/z/ch/sh 结尾，加 -es。");
        }
        if (lemma.endsWith("y") && !isVowel(lemma.charAt(lemma.length() - 2))) {
            return new Derived(lemma.substring(0, lemma.length() - 1) + "ies", 3,
                    "辅音字母 + y 结尾，变 y 为 i 再加 -es。");
        }
        return new Derived(lemma + "s", 1, "一般情况下直接加 -s。");
    }

    // ---- 名词复数 ------------------------------------------------------------

    private List<Prepared> buildNounPlural(Map<String, DictionaryDtos.WordBrief> byWord) {
        List<Prepared> items = new ArrayList<>();
        for (DictionaryDtos.WordBrief noun : dictionaryProvider.listByPos("n", POS_SCAN_LIMIT)) {
            String lemma = cleanLemma(noun.word());
            if (lemma == null) {
                continue;
            }
            Derived derived = pluralForm(lemma);
            // 派生目标与原词相同（news → newss 这类不可能出现，但 ss 词头 +es 时
            // 与原词形不同）都靠词库双验证兜底：目标不在库中即跳过。
            if (derived == null || derived.word().equals(lemma)
                    || !isTarget(byWord, derived.word(), "n")) {
                continue;
            }
            items.add(prepared(WordFormCategory.NOUN_PLURAL, derived.level(), lemma,
                    hint(noun), derived.word(), derived.explanation(), null));
        }
        return limit(items);
    }

    private static Derived pluralForm(String lemma) {
        if (lemma.matches(".*[sxz]") || lemma.endsWith("ch") || lemma.endsWith("sh")) {
            return new Derived(lemma + "es", 2, "以 s/x/z/ch/sh 结尾，加 -es。");
        }
        if (lemma.endsWith("y") && !isVowel(lemma.charAt(lemma.length() - 2))) {
            return new Derived(lemma.substring(0, lemma.length() - 1) + "ies", 3,
                    "辅音字母 + y 结尾，变 y 为 i 再加 -es。");
        }
        return new Derived(lemma + "s", 1, "一般情况下直接加 -s。");
    }

    // ---- 公共辅助 ------------------------------------------------------------

    /** 派生结果及其级别与讲解。 */
    private record Derived(String word, int level, String explanation) {
    }

    /**
     * 双验证：派生目标词必须在词库中，且目标词条的 pos 集合含期望词性。
     * 源词形与目标词形相同（如 fast 的副词就是 fast）时无训练意义，跳过。
     */
    private static boolean isTarget(Map<String, DictionaryDtos.WordBrief> byWord,
                                    String target, String expectedPos) {
        DictionaryDtos.WordBrief brief = byWord.get(target.toLowerCase(Locale.ROOT));
        if (brief == null) {
            return false;
        }
        String pos = brief.pos() == null ? "" : brief.pos();
        for (String part : pos.split(",")) {
            if (expectedPos.equals(part)) {
                return true;
            }
        }
        return false;
    }

    /** 过滤非纯小写词头（缩写/含空格/含连字符的短语不适合拼写题）。 */
    private static String cleanLemma(String word) {
        if (word == null || word.isEmpty() || word.length() > MAX_WORD_CHARS) {
            return null;
        }
        return word.matches("[a-z]+") ? word : null;
    }

    private static String hint(DictionaryDtos.WordBrief brief) {
        String definition = brief.definition();
        if (definition == null || definition.isBlank()) {
            return null;
        }
        String text = definition.strip();
        int end = text.indexOf('|');
        String first = end > 0 ? text.substring(0, end) : text;
        first = first.replaceAll("^\\s*(n|v|vt|vi|adj|adv|abbr)\\.\\s*", "").strip();
        if (first.length() > MAX_HINT_CHARS) {
            first = first.substring(0, MAX_HINT_CHARS);
        }
        return first.isBlank() ? null : first;
    }

    private static Prepared prepared(WordFormCategory category, int level, String lemma,
                                     String hint, String answer, String explanation,
                                     String direction) {
        List<String> options = List.of();
        String prompt = category.prompt(lemma, hint, direction);
        String itemKey = category.name() + ":"
                + (direction == null ? "-" : direction) + ":"
                + lemma.toLowerCase(Locale.ROOT);
        return new Prepared(category, level, lemma, hint, options, answer,
                List.of(answer), explanation, null, prompt, itemKey);
    }

    private static List<Prepared> limit(List<Prepared> items) {
        return items.size() > MAX_BANK_PER_CATEGORY
                ? new ArrayList<>(items.subList(0, MAX_BANK_PER_CATEGORY))
                : items;
    }

    private static boolean isVowel(char c) {
        return "aeiou".indexOf(c) >= 0;
    }
}
