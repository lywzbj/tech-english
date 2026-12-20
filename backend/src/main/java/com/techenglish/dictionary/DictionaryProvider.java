package com.techenglish.dictionary;

import java.util.List;
import java.util.Optional;

/**
 * 词典查询的通用接口。业务模块（生词本、阅读、搜索等）应依赖本接口，
 * 而不是直接依赖某个在线接口、离线库或表结构。
 *
 * <p>当前实现：{@link CachedDictionaryProvider}（{@code @Primary}）先查主库全局
 * 单词缓存表，命中直接返回，未命中交给 {@link FallbackDictionaryProvider}；
 * 后者优先 {@link YoudaoOnlineDictionaryProvider} 在线有道词典，
 * {@link YoudaoOfflineDictionaryProvider} 在断网或未收录时兜底。在线/离线结果
 * 返回后异步写入缓存表。</p>
 *
 * <p>实现方自行处理可用性：{@link #isAvailable()} 为 false 时，
 * 查询方法会抛出 503（{@code DICTIONARY_UNAVAILABLE}）。</p>
 */
public interface DictionaryProvider {

    /** 实现名称，会出现在详情响应里，例如 {@code youdao-offline}。 */
    String name();

    boolean isAvailable();

    /**
     * 按词头前缀联想。空查询返回空列表；结果按“完全匹配 → 词头更短 →
     * 字典序”排序，并保证同一词头只出现一次。
     *
     * @param query 用户输入，允许大小写和多余空白
     * @param limit 期望条数；<=0 时使用配置默认值，并受配置上限约束
     */
    List<DictionaryDtos.Suggestion> suggest(String query, int limit);

    /** 按词条主键查询；适合从联想结果跳转详情。 */
    Optional<DictionaryDtos.Entry> findById(long id);

    /** 按词头精确查询（大小写不敏感）；同一词头有多个条目时返回释义最多的一个。 */
    Optional<DictionaryDtos.Entry> findByWord(String word);

    /**
     * 按词性批量取词（词级 pos 集合含该词性的词条），常用词优先，供词形训练
     * 派生题库。词库不可用时返回空列表，调用方自行降级。
     *
     * @param pos   词性代码（n / adj / adv / vt / vi / v …）
     * @param limit 最多返回条数
     */
    List<DictionaryDtos.WordBrief> listByPos(String pos, int limit);
}
