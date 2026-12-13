package com.techenglish.dictionary;

import com.techenglish.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 单词查询接口。前端查词页和后续其它模块都走这里，不直接读词典库。
 */
@RestController
@RequestMapping("/api/v1/dictionary")
@RequiredArgsConstructor
public class DictionaryController {

    private final DictionaryProvider dictionaryProvider;

    /**
     * 输入联想：按词头前缀返回候选词。
     * 例：{@code GET /api/v1/dictionary/suggest?q=app&limit=10}
     */
    @GetMapping("/suggest")
    public DictionaryDtos.SuggestResponse suggest(
            @RequestParam(name = "q", defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int limit) {
        return new DictionaryDtos.SuggestResponse(
                query,
                dictionaryProvider.name(),
                dictionaryProvider.suggest(query, limit));
    }

    /** 词条详情：联想列表点进来时用 id 最稳（同一词头可能有大小写变体）。 */
    @GetMapping("/words/{id}")
    public DictionaryDtos.Entry word(@PathVariable long id) {
        return dictionaryProvider.findById(id)
                .orElseThrow(() -> ApiException.notFound("WORD_NOT_FOUND", "没有找到这个单词"));
    }

    /** 按词头精确查询，供其它模块直接调用。 */
    @GetMapping("/lookup")
    public DictionaryDtos.Entry lookup(@RequestParam String word) {
        if (word == null || word.isBlank()) {
            throw ApiException.badRequest("INVALID_WORD", "请输入要查询的单词");
        }
        return dictionaryProvider.findByWord(word)
                .orElseThrow(() -> ApiException.notFound("WORD_NOT_FOUND", "没有找到这个单词"));
    }
}
