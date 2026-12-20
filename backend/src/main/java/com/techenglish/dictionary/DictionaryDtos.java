package com.techenglish.dictionary;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/**
 * 词典模块对外的稳定数据结构。其它模块只应依赖这里的字段，不感知底层来源
 * （默认有道在线词典，断网时回退有道离线词库）。
 */
public final class DictionaryDtos {

    private DictionaryDtos() {
    }

    /** 联想列表项：足够展示一行，不包含完整释义。 */
    public record Suggestion(
            long id,
            String word,
            String phoneticUk,
            String phoneticUs,
            String brief
    ) {
    }

    public record SuggestResponse(
            String query,
            String provider,
            List<Suggestion> suggestions
    ) {
    }

    public record Sense(int index, String text) {
    }

    /** 词形变化：如「过去式 / 过去分词 → took / taken」。 */
    public record WordForm(String name, String value) {
    }

    /** 常用短语及其中文释义（可能有多条）。 */
    public record Phrase(String phrase, List<String> translations) {
    }

    /** 同义词组：按词性分组，附中文释义与同义词列表。 */
    public record Synonym(String pos, String translation, List<String> words) {
    }

    /**
     * 词条详情：词头、音标、全部释义和词库元信息。
     *
     * <p>在线词典额外提供考试范围、词形变化、短语和同义词；离线词库没有这些
     * 字段，统一返回空列表，调用方无需区分来源。</p>
     */
    public record Entry(
            long id,
            String word,
            String language,
            String direction,
            String phoneticUk,
            String phoneticUs,
            List<String> phonetics,
            List<Sense> senses,
            String provider,
            List<String> examTypes,
            List<WordForm> wordForms,
            List<Phrase> phrases,
            List<Synonym> synonyms
    ) {

        /** 兼容离线词库和既有调用方的精简构造器。 */
        public Entry(long id, String word, String language, String direction,
                     String phoneticUk, String phoneticUs, List<String> phonetics,
                     List<Sense> senses, String provider) {
            this(id, word, language, direction, phoneticUk, phoneticUs, phonetics, senses,
                    provider, List.of(), List.of(), List.of(), List.of());
        }
    }

    /** 按词性批量取词的精简词条，供词形训练派生题库。 */
    public record WordBrief(
            long id,
            String word,
            String pos,
            String definition,
            int senseCount
    ) {
    }

    /** 单词标签；wordCount 是该标签下已关联的单词数（单词详情页内场景为 0）。 */
    public record TagDto(long id, String name, long wordCount) {
    }

    /**
     * 整组覆盖一个单词的标签；名字不存在时后端自动创建。
     * {@code word} 为可选词头：在线词典独有词条没有离线 id，带上词头才能落库。
     */
    public record TagAssignRequest(@NotNull List<String> tags, String word) {

        public TagAssignRequest(List<String> tags) {
            this(tags, null);
        }
    }
}
