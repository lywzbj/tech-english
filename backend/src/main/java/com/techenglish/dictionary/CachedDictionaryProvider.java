package com.techenglish.dictionary;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 查词入口：先查主库中的全局单词缓存表（dictionary_word），命中直接返回；
 * 未命中再交给在线优先/离线兜底的 {@link FallbackDictionaryProvider}，拿到结果后
 * 立即返回并异步落库，落库时保留释义来源与词典类型（英中 / 英英）。
 */
@Primary
@Component
public class CachedDictionaryProvider implements DictionaryProvider {

    private final FallbackDictionaryProvider fallback;
    private final DictionaryWordStore store;

    public CachedDictionaryProvider(FallbackDictionaryProvider fallback, DictionaryWordStore store) {
        this.fallback = fallback;
        this.store = store;
    }

    @Override
    public String name() {
        return fallback.name();
    }

    @Override
    public boolean isAvailable() {
        // 主库缓存表独立于在线/离线词典：即使外网不可用，已缓存的单词仍可查询。
        return true;
    }

    @Override
    public List<DictionaryDtos.Suggestion> suggest(String query, int limit) {
        return fallback.suggest(query, limit);
    }

    @Override
    public Optional<DictionaryDtos.Entry> findById(long id) {
        Optional<DictionaryDtos.Entry> cached = store.findById(id);
        if (cached.isPresent()) {
            return cached;
        }
        Optional<DictionaryDtos.Entry> entry = fallback.findById(id);
        entry.ifPresent(store::saveAsync);
        return entry;
    }

    @Override
    public Optional<DictionaryDtos.Entry> findByWord(String word) {
        Optional<DictionaryDtos.Entry> cached = store.findByWord(word);
        if (cached.isPresent()) {
            return cached;
        }
        Optional<DictionaryDtos.Entry> entry = fallback.findByWord(word);
        entry.ifPresent(store::saveAsync);
        return entry;
    }

    @Override
    public List<DictionaryDtos.WordBrief> listByPos(String pos, int limit) {
        return fallback.listByPos(pos, limit);
    }
}
