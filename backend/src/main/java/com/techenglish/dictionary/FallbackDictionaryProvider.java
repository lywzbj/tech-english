package com.techenglish.dictionary;

import com.techenglish.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 在线/离线查词路由：默认走有道在线词典，网络不可用、在线未收录或处于失败
 * 冷却期时自动回退到有道离线词库。上层 {@link CachedDictionaryProvider} 会先查
 * 主库全局单词缓存表，再委托到这里。
 *
 * <p>联想、按词性批量取词依赖离线索引，仍固定委托给离线实现。在线命中且离线
 * 词库也有同一词头时，会沿用离线词条的 id，保证单词标签等依赖数字 id 的功能
 * 在在线/离线切换前后保持一致。</p>
 */
@Component
public class FallbackDictionaryProvider implements DictionaryProvider {

    public static final String PROVIDER_NAME = "youdao-hybrid";

    private static final Logger log = LoggerFactory.getLogger(FallbackDictionaryProvider.class);

    private final YoudaoOnlineDictionaryProvider online;
    private final YoudaoOfflineDictionaryProvider offline;

    public FallbackDictionaryProvider(YoudaoOnlineDictionaryProvider online,
                                      YoudaoOfflineDictionaryProvider offline) {
        this.online = online;
        this.offline = offline;
    }

    @Override
    public String name() {
        return PROVIDER_NAME;
    }

    @Override
    public boolean isAvailable() {
        return online.isAvailable() || offline.isAvailable();
    }

    @Override
    public List<DictionaryDtos.Suggestion> suggest(String query, int limit) {
        if (!offline.isAvailable()) {
            return List.of();
        }
        return offline.suggest(query, limit);
    }

    @Override
    public Optional<DictionaryDtos.Entry> findById(long id) {
        if (id == 0) {
            return Optional.empty();
        }
        if (id < 0) {
            // 负数 id 只可能来自在线词条。离线词库不参与解析。
            if (!online.isAvailable()) {
                if (offline.isAvailable()) {
                    return Optional.empty();
                }
                throw unavailable();
            }
            try {
                return online.findById(id);
            } catch (RuntimeException ex) {
                log.debug("在线词典按 id 查询失败（{}）：{}", id, ex.getMessage());
                if (offline.isAvailable()) {
                    return Optional.empty();
                }
                throw unavailable();
            }
        }

        // 正数 id 先通过离线词库定位词头，再尽量用在线内容展示。
        if (offline.isAvailable()) {
            Optional<DictionaryDtos.Entry> offlineEntry = offline.findById(id);
            if (offlineEntry.isEmpty()) {
                return Optional.empty();
            }
            if (online.isAvailable()) {
                try {
                    Optional<DictionaryDtos.Entry> onlineEntry =
                            online.findByWord(offlineEntry.get().word());
                    if (onlineEntry.isPresent()) {
                        return Optional.of(copyWithId(onlineEntry.get(), offlineEntry.get().id()));
                    }
                } catch (RuntimeException ex) {
                    log.debug("在线词典查询失败（id={}），使用离线词条：{}", id, ex.getMessage());
                }
            }
            return offlineEntry;
        }
        if (online.isAvailable()) {
            return online.findById(id);
        }
        throw unavailable();
    }

    @Override
    public Optional<DictionaryDtos.Entry> findByWord(String word) {
        if (word == null || word.isBlank()) {
            return Optional.empty();
        }

        boolean onlineAttempted = false;
        boolean onlineFailed = false;
        if (online.isAvailable()) {
            onlineAttempted = true;
            try {
                Optional<DictionaryDtos.Entry> onlineEntry = online.findByWord(word);
                if (onlineEntry.isPresent()) {
                    return Optional.of(enrichWithOfflineId(onlineEntry.get(), word));
                }
            } catch (RuntimeException ex) {
                onlineFailed = true;
                log.debug("在线词典查询失败（{}），改用离线兜底：{}", word, ex.getMessage());
            }
        }

        if (offline.isAvailable()) {
            return offline.findByWord(word);
        }
        if (!onlineAttempted || onlineFailed) {
            throw unavailable();
        }
        return Optional.empty();
    }

    @Override
    public List<DictionaryDtos.WordBrief> listByPos(String pos, int limit) {
        if (!offline.isAvailable()) {
            return List.of();
        }
        return offline.listByPos(pos, limit);
    }

    private DictionaryDtos.Entry enrichWithOfflineId(DictionaryDtos.Entry onlineEntry, String word) {
        if (!offline.isAvailable()) {
            return onlineEntry;
        }
        try {
            return offline.findByWord(word)
                    .map(offlineEntry -> copyWithId(onlineEntry, offlineEntry.id()))
                    .orElse(onlineEntry);
        } catch (RuntimeException ex) {
            log.debug("离线词库查询 id 失败（{}）：{}", word, ex.getMessage());
            return onlineEntry;
        }
    }

    private static DictionaryDtos.Entry copyWithId(DictionaryDtos.Entry entry, long id) {
        return new DictionaryDtos.Entry(
                id,
                entry.word(),
                entry.language(),
                entry.direction(),
                entry.phoneticUk(),
                entry.phoneticUs(),
                entry.phonetics() == null ? List.of() : entry.phonetics(),
                entry.senses() == null ? List.of() : entry.senses(),
                entry.provider(),
                entry.examTypes() == null ? List.of() : entry.examTypes(),
                entry.wordForms() == null ? List.of() : entry.wordForms(),
                entry.phrases() == null ? List.of() : entry.phrases(),
                entry.synonyms() == null ? List.of() : entry.synonyms());
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DICTIONARY_UNAVAILABLE",
                "词典服务不可用，请检查网络或离线词库");
    }
}
