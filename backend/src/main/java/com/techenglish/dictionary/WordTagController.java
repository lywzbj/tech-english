package com.techenglish.dictionary;

import com.techenglish.common.ApiException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 单词标签接口：标签全局共享，前端在详情页整组提交一个单词的标签。
 */
@RestController
@RequestMapping("/api/v1/dictionary")
@RequiredArgsConstructor
public class WordTagController {

    private final WordTagService wordTagService;

    /** 全部标签（含每个标签下的词数），供下拉选项与后续标签页使用。 */
    @GetMapping("/tags")
    public List<DictionaryDtos.TagDto> tags() {
        return wordTagService.listTags();
    }

    /** 一个单词当前的标签列表。 */
    @GetMapping("/words/{id}/tags")
    public List<DictionaryDtos.TagDto> wordTags(@PathVariable long id) {
        return wordTagService.wordTags(id);
    }

    /**
     * 整组覆盖一个单词的标签；名字不存在时自动创建。
     * 例：{@code PUT /api/v1/dictionary/words/42/tags  {"tags": ["高频", "数据库"]}}
     */
    @PutMapping("/words/{id}/tags")
    public List<DictionaryDtos.TagDto> setWordTags(
            @PathVariable long id,
            @Valid @RequestBody DictionaryDtos.TagAssignRequest request) {
        return wordTagService.setWordTags(id, request.tags(), request.word());
    }
}
