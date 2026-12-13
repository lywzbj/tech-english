package com.techenglish.dictionary;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/**
 * 词典模块对外的稳定数据结构。其它模块只应依赖这里的字段，不感知底层词库
 * （当前是有道离线库，之后可以换成在线词典或混合实现）。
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

    /** 词条详情：词头、音标、全部释义和词库元信息。 */
    public record Entry(
            long id,
            String word,
            String language,
            String direction,
            String phoneticUk,
            String phoneticUs,
            List<String> phonetics,
            List<Sense> senses,
            String provider
    ) {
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

    /** 整组覆盖一个单词的标签；名字不存在时后端自动创建。 */
    public record TagAssignRequest(@NotNull List<String> tags) {
    }
}
