package com.techenglish.dictionary;

import com.techenglish.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 单词标签服务：标签全局共享，单词与标签的关联整组覆盖（前端下拉一次提交全量）。
 * word_id 来自只读词库，只做存在性校验；词头冗余存进 link，避免列表查询回查词库。
 */
@Service
@RequiredArgsConstructor
public class WordTagService {

    private static final int MAX_TAGS_PER_WORD = 20;
    private static final int MAX_NAME_LENGTH = 40;

    private final WordTagRepository tagRepository;
    private final WordTagLinkRepository linkRepository;
    private final DictionaryProvider dictionaryProvider;

    @Transactional(readOnly = true)
    public List<DictionaryDtos.TagDto> listTags() {
        return tagRepository.findByDeletedOrderByIdAsc(0).stream()
                .map(tag -> new DictionaryDtos.TagDto(
                        tag.getId(),
                        tag.getName(),
                        linkRepository.countByTagIdAndDeleted(tag.getId(), 0)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DictionaryDtos.TagDto> wordTags(long wordId) {
        return linkRepository.findByWordIdAndDeletedOrderByIdAsc(wordId, 0).stream()
                .map(link -> liveTag(link.getTagId()))
                .filter(Optional::isPresent)
                .map(Optional::orElseThrow)
                .map(tag -> new DictionaryDtos.TagDto(tag.getId(), tag.getName(), 0))
                .toList();
    }

    /**
     * 整组覆盖一个单词的标签：名字不存在的自动创建，缺的关联补建（含复活软删行），
     * 多余的关联软删。空列表等于清空该词的标签。
     */
    @Transactional
    public List<DictionaryDtos.TagDto> setWordTags(long wordId, List<String> names) {
        return setWordTags(wordId, names, null);
    }

    /**
     * 同上；在线词典独有词条没有离线 id，前端可以直接带上词头，避免后端再按
     * 负数合成 id 反查在线词典。
     */
    @Transactional
    public List<DictionaryDtos.TagDto> setWordTags(long wordId, List<String> names, String wordHint) {
        String wordHead = normalizeWordHint(wordHint);
        if (wordHead == null) {
            DictionaryDtos.Entry entry = dictionaryProvider.findById(wordId)
                    .orElseThrow(() -> ApiException.notFound("WORD_NOT_FOUND", "没有找到这个单词"));
            wordHead = entry.word();
        }

        List<String> cleaned = normalizeNames(names);
        if (cleaned.size() > MAX_TAGS_PER_WORD) {
            throw ApiException.badRequest("TOO_MANY_TAGS",
                    "一个单词最多 " + MAX_TAGS_PER_WORD + " 个标签");
        }

        // 名字 -> 标签（不存在则创建），保持调用方给出的顺序。
        Map<String, WordTag> tagsByName = new LinkedHashMap<>();
        for (String name : cleaned) {
            if (!tagsByName.containsKey(name)) {
                tagsByName.put(name, resolveOrCreate(name));
            }
        }

        List<DictionaryDtos.TagDto> result = new ArrayList<>();
        for (Map.Entry<String, WordTag> e : tagsByName.entrySet()) {
            WordTag tag = e.getValue();
            upsertLink(wordId, wordHead, tag);
            result.add(new DictionaryDtos.TagDto(tag.getId(), tag.getName(), 0));
        }

        // 不在提交集合里的现有关联软删（标签已软删的孤儿关联一并清掉）。
        for (WordTagLink link : linkRepository.findByWordIdAndDeletedOrderByIdAsc(wordId, 0)) {
            WordTag tag = liveTag(link.getTagId()).orElse(null);
            if (tag == null || !tagsByName.containsKey(tag.getName())) {
                linkRepository.delete(link);
            }
        }
        return result;
    }

    /** 校验可选词头；未提供返回 null，超长或空白视作未提供。 */
    private String normalizeWordHint(String wordHint) {
        if (wordHint == null) {
            return null;
        }
        String cleaned = wordHint.strip();
        if (cleaned.isEmpty()) {
            return null;
        }
        if (cleaned.codePointCount(0, cleaned.length()) > 120) {
            throw ApiException.badRequest("INVALID_WORD", "单词过长");
        }
        return cleaned;
    }

    /** 校验并归一化名字：trim、去空项、限制长度，保持顺序与首次出现。 */
    private List<String> normalizeNames(List<String> names) {
        if (names == null) {
            return List.of();
        }
        LinkedHashSet<String> cleaned = new LinkedHashSet<>();
        for (String raw : names) {
            String name = raw == null ? "" : raw.strip();
            if (name.isEmpty()) {
                continue;
            }
            if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
                throw ApiException.badRequest("TAG_NAME_TOO_LONG",
                        "标签名称最长 " + MAX_NAME_LENGTH + " 个字符");
            }
            cleaned.add(name);
        }
        return new ArrayList<>(cleaned);
    }

    private WordTag resolveOrCreate(String name) {
        return tagRepository.findByNameAndDeleted(name, 0)
                .orElseGet(() -> {
                    WordTag tag = new WordTag();
                    tag.setName(name);
                    return tagRepository.save(tag);
                });
    }

    /**
     * 建新关联，或复用/复活软删的旧关联。{@code findAnyByWordIdAndTagId} 含软删行：
     * 先取活行，没有活行再复活第一行软删行，都没有才插入新行（uk 含 deleted，
     * 复活即可复用，避免 uk 冲突）。
     */
    private void upsertLink(long wordId, String wordHead, WordTag tag) {
        List<WordTagLink> rows = linkRepository.findAnyByWordIdAndTagId(wordId, tag.getId());
        WordTagLink live = rows.stream()
                .filter(link -> link.getDeleted() == 0)
                .findFirst()
                .orElse(null);
        if (live != null) {
            if (!linkWordHeadMatches(live, wordHead)) {
                live.setWordHead(wordHead);
                linkRepository.save(live);
            }
            return;
        }
        WordTagLink link = rows.stream().findFirst().orElseGet(WordTagLink::new);
        link.setWordId(wordId);
        link.setWordHead(wordHead);
        link.setTagId(tag.getId());
        link.setDeleted(0);
        linkRepository.save(link);
    }

    private boolean linkWordHeadMatches(WordTagLink link, String wordHead) {
        return wordHead != null && wordHead.equals(link.getWordHead());
    }

    private Optional<WordTag> liveTag(Long tagId) {
        return tagRepository.findById(tagId)
                .filter(tag -> tag.getDeleted() == 0);
    }
}
