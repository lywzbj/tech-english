package com.techenglish.dictionary;

import java.util.List;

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
}
