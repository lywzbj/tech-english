package com.techenglish.dictionary;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.techenglish.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 有道在线词典实现：调用 {@code https://dict.youdao.com/jsonapi?q=<word>&le=eng}
 * 解析 {@code ec} 词条，同时补充离线词库没有的考试范围、词形变化、短语和同义词。
 *
 * <p>在线接口不提供前缀联想和按词性批量取词，这两个方法返回空列表；联想与
 * 词形题库仍由离线实现负责。网络异常会触发短暂的冷却期，期间
 * {@link #isAvailable()} 返回 false，让上层直接走离线兜底，避免每次查词都等超时。</p>
 */
@Component
public class YoudaoOnlineDictionaryProvider implements DictionaryProvider {

    public static final String PROVIDER_NAME = "youdao-online";

    private static final Logger log = LoggerFactory.getLogger(YoudaoOnlineDictionaryProvider.class);
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00a0\\u200b]+");
    private static final Pattern BOLD_TAG = Pattern.compile("(?i)</?b>");
    private static final int MAX_QUERY_CHARS = 120;
    private static final int MAX_PHRASES = 40;
    private static final int MAX_SYNONYM_GROUPS = 30;

    private final DictionaryProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final Cache<String, Optional<DictionaryDtos.Entry>> entryCache;
    private final Cache<Long, String> idToWord;

    /** 最近一次网络失败的起点；成功后清回 Long.MIN_VALUE。 */
    private volatile long cooldownStartedAt = Long.MIN_VALUE;

    public YoudaoOnlineDictionaryProvider(DictionaryProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        DictionaryProperties.Online online = properties.getOnline();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(100, online.getConnectTimeoutMs())))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        if (online.getCacheMinutes() > 0 && online.getCacheMaxSize() > 0) {
            this.entryCache = Caffeine.newBuilder()
                    .maximumSize(online.getCacheMaxSize())
                    .expireAfterWrite(Duration.ofMinutes(online.getCacheMinutes()))
                    .build();
            this.idToWord = Caffeine.newBuilder()
                    .maximumSize(online.getCacheMaxSize())
                    .expireAfterWrite(Duration.ofMinutes(online.getCacheMinutes()))
                    .build();
        } else {
            this.entryCache = null;
            this.idToWord = null;
        }
        if (online.isEnabled()) {
            log.info("在线词典已启用：{}（连接超时 {}ms，读取超时 {}ms）。",
                    online.getBaseUrl(), online.getConnectTimeoutMs(), online.getReadTimeoutMs());
        } else {
            log.info("在线词典已关闭（app.dictionary.online.enabled=false）。");
        }
    }

    @Override
    public String name() {
        return PROVIDER_NAME;
    }

    @Override
    public boolean isAvailable() {
        return properties.getOnline().isEnabled() && !coolingDown();
    }

    /**
     * 在线 jsonapi 不提供前缀联想；由离线实现承担联想查询。
     */
    @Override
    public List<DictionaryDtos.Suggestion> suggest(String query, int limit) {
        return List.of();
    }

    /**
     * 在线词条没有数据库自增 id，使用由词头派生的负数稳定 id；
     * 只有本进程缓存过的词条才能按 id 反查。
     */
    @Override
    public Optional<DictionaryDtos.Entry> findById(long id) {
        if (id >= 0) {
            return Optional.empty();
        }
        if (!properties.getOnline().isEnabled()) {
            throw unavailable();
        }
        String word = idToWord == null ? null : idToWord.getIfPresent(id);
        if (word == null) {
            return Optional.empty();
        }
        return findByWord(word);
    }

    @Override
    public Optional<DictionaryDtos.Entry> findByWord(String word) {
        String cleaned = clean(word);
        if (cleaned.isEmpty()) {
            return Optional.empty();
        }
        if (!properties.getOnline().isEnabled()) {
            throw unavailable();
        }
        if (coolingDown()) {
            throw unavailable();
        }

        String cacheKey = cleaned.toLowerCase(Locale.ROOT);
        Optional<DictionaryDtos.Entry> cached = entryCache == null ? null : entryCache.getIfPresent(cacheKey);
        if (cached != null) {
            cached.ifPresent(this::rememberId);
            return cached;
        }

        try {
            Optional<DictionaryDtos.Entry> fetched = fetchEntry(cleaned);
            if (entryCache != null) {
                entryCache.put(cacheKey, fetched);
            }
            fetched.ifPresent(this::rememberId);
            cooldownStartedAt = Long.MIN_VALUE;
            return fetched;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            markFailure(cleaned, ex);
            throw unavailable();
        } catch (Exception ex) {
            markFailure(cleaned, ex);
            throw unavailable();
        }
    }

    /**
     * 在线接口不提供按词性批量取词；返回空列表由调用方走离线词库。
     */
    @Override
    public List<DictionaryDtos.WordBrief> listByPos(String pos, int limit) {
        return List.of();
    }

    private Optional<DictionaryDtos.Entry> fetchEntry(String query)
            throws IOException, InterruptedException {
        DictionaryProperties.Online online = properties.getOnline();
        String separator = online.getBaseUrl().contains("?") ? "&" : "?";
        String url = online.getBaseUrl() + separator
                + "q=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                + "&le=eng";
        log.debug("有道在线词典请求：word={} url={}", query, url);
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(Math.max(100, online.getReadTimeoutMs())))
                .header("Accept", "application/json")
                .header("Accept-Encoding", "identity")
                .header("User-Agent", "Mozilla/5.0 (compatible; TechEnglish/0.1)")
                .header("Referer", "https://dict.youdao.com/")
                .GET()
                .build();
        long started = System.currentTimeMillis();
        HttpResponse<String> response;
        try {
            response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            log.warn("有道在线词典调用中断：word={} latencyMs={} error={}",
                    query, System.currentTimeMillis() - started, ex.getMessage());
            throw ex;
        } catch (IOException ex) {
            log.warn("有道在线词典调用失败：word={} latencyMs={} error={}",
                    query, System.currentTimeMillis() - started, ex.getMessage());
            throw ex;
        }
        long latencyMs = System.currentTimeMillis() - started;
        int status = response.statusCode();
        String body = response.body();
        if (status < 200 || status >= 300) {
            log.warn("有道在线词典响应异常：word={} status={} latencyMs={}", query, status, latencyMs);
            throw new IOException("HTTP " + status);
        }
        if (body == null || body.isBlank()) {
            log.info("有道在线词典未收录：word={} status={} latencyMs={} bodyChars=0",
                    query, status, latencyMs);
            return Optional.empty();
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            Optional<DictionaryDtos.Entry> entry = parseEntry(root, query);
            if (entry.isPresent()) {
                log.info("有道在线词典调用成功：word={} status={} latencyMs={} bodyChars={} senses={}",
                        query, status, latencyMs, body.length(), entry.get().senses().size());
            } else {
                log.info("有道在线词典未收录：word={} status={} latencyMs={} bodyChars={}",
                        query, status, latencyMs, body.length());
            }
            return entry;
        } catch (JsonProcessingException ex) {
            log.warn("有道在线词典响应解析失败：word={} status={} latencyMs={} error={}",
                    query, status, latencyMs, ex.getMessage());
            throw ex;
        }
    }

    /**
     * 解析 jsonapi 响应：优先英中区 {@code ec}，没有时尝试英英区 {@code ee}；
     * 两者都没有（如响应里只有 web_trans）视为未收录，由上层切换离线词库。
     */
    Optional<DictionaryDtos.Entry> parseEntry(JsonNode root, String query) {
        if (root == null || !root.isObject()) {
            return Optional.empty();
        }
        Optional<DictionaryDtos.Entry> ecEntry = parseEcEntry(root, query);
        if (ecEntry.isPresent()) {
            return ecEntry;
        }
        return parseEeEntry(root, query);
    }

    /** 解析英中分区的 ec 词条（en2ch）。 */
    private Optional<DictionaryDtos.Entry> parseEcEntry(JsonNode root, String query) {
        JsonNode ec = root.path("ec");
        if (!ec.isObject()) {
            return Optional.empty();
        }
        JsonNode wordNode = pickWordNode(ec.path("word"), query);
        if (wordNode == null) {
            return Optional.empty();
        }

        String wordHead = cleanText(firstText(wordNode.path("return-phrase").path("l").path("i")));
        if (wordHead.isEmpty()) {
            wordHead = clean(query);
        }
        if (wordHead.isEmpty()) {
            return Optional.empty();
        }

        String uk = cleanText(firstText(wordNode.get("ukphone")));
        String us = cleanText(firstText(wordNode.get("usphone")));
        List<String> phonetics = new ArrayList<>(2);
        if (!uk.isEmpty()) {
            phonetics.add(uk);
        }
        if (!us.isEmpty() && !us.equals(uk)) {
            phonetics.add(us);
        }

        List<DictionaryDtos.Sense> senses = new ArrayList<>();
        JsonNode trs = wordNode.path("trs");
        if (trs.isArray()) {
            for (JsonNode trsItem : trs) {
                appendTranslationLines(senses, trsItem.path("tr"));
            }
        } else if (trs.isObject()) {
            appendTranslationLines(senses, trs.path("tr"));
        }

        long id = syntheticId(wordHead);
        return Optional.of(new DictionaryDtos.Entry(
                id,
                wordHead,
                "en",
                "en2ch",
                uk,
                us,
                phonetics,
                senses,
                PROVIDER_NAME,
                readExamTypes(ec),
                readWordForms(wordNode),
                readPhrases(root),
                readSynonyms(root)));
    }

    /**
     * 解析英英分区的 ee 词条（en2en，WordNet）。只在 ec 缺失时作为兜底返回；
     * 每条释义带词性前缀，和英中释义的展示格式保持一致。
     */
    private Optional<DictionaryDtos.Entry> parseEeEntry(JsonNode root, String query) {
        JsonNode ee = root.path("ee");
        if (!ee.isObject()) {
            return Optional.empty();
        }
        JsonNode wordNode = pickWordNode(ee.path("word"), query);
        if (wordNode == null) {
            return Optional.empty();
        }

        String wordHead = cleanText(firstText(wordNode.path("return-phrase").path("l").path("i")));
        if (wordHead.isEmpty()) {
            wordHead = cleanText(firstText(wordNode.get("return-phrase")));
        }
        if (wordHead.isEmpty()) {
            wordHead = clean(query);
        }
        if (wordHead.isEmpty()) {
            return Optional.empty();
        }

        String phone = cleanText(firstText(wordNode.get("phone")));
        List<String> phonetics = phone.isEmpty() ? List.of() : List.of(phone);
        List<DictionaryDtos.Sense> senses = new ArrayList<>();
        JsonNode trs = wordNode.path("trs");
        if (trs.isArray()) {
            for (JsonNode trsItem : trs) {
                String pos = cleanText(firstText(trsItem.path("pos")));
                List<String> lines = new ArrayList<>();
                JsonNode tr = trsItem.path("tr");
                if (tr.isArray()) {
                    for (JsonNode trItem : tr) {
                        if (trItem.isObject()) {
                            collectStrings(lines, trItem.path("l").path("i"));
                        } else {
                            collectStrings(lines, trItem);
                        }
                    }
                } else {
                    collectStrings(lines, tr.path("l").path("i"));
                }
                for (String line : lines) {
                    String text = pos.isEmpty() || line.startsWith(pos) ? line : pos + " " + line;
                    senses.add(new DictionaryDtos.Sense(senses.size(), text));
                }
            }
        }
        if (senses.isEmpty()) {
            return Optional.empty();
        }

        JsonNode ec = root.path("ec");
        return Optional.of(new DictionaryDtos.Entry(
                syntheticId(wordHead),
                wordHead,
                "en",
                "en2en",
                phone,
                "",
                phonetics,
                senses,
                PROVIDER_NAME,
                readExamTypes(ec),
                List.of(),
                readPhrases(root),
                readSynonyms(root)));
    }

    private JsonNode pickWordNode(JsonNode words, String query) {
        if (words == null || words.isNull() || words.isMissingNode()) {
            return null;
        }
        List<JsonNode> candidates = new ArrayList<>();
        if (words.isArray()) {
            words.forEach(candidates::add);
        } else if (words.isObject()) {
            candidates.add(words);
        }
        if (candidates.isEmpty()) {
            return null;
        }
        for (JsonNode candidate : candidates) {
            String phrase = cleanText(firstText(
                    candidate.path("return-phrase").path("l").path("i")));
            if (!phrase.isEmpty() && phrase.equalsIgnoreCase(query)) {
                return candidate;
            }
        }
        return candidates.get(0);
    }

    /** {@code tr} 在 ec 里是数组，在 phrases 等处可能是对象，统一兼容。 */
    private void appendTranslationLines(List<DictionaryDtos.Sense> senses, JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                appendTranslationLine(senses, item);
            }
        } else {
            appendTranslationLine(senses, node);
        }
    }

    private void appendTranslationLine(List<DictionaryDtos.Sense> senses, JsonNode tr) {
        if (tr == null || tr.isNull() || tr.isMissingNode()) {
            return;
        }
        JsonNode lines = tr.path("l").path("i");
        appendTextValues(senses, lines);
    }

    private void appendTextValues(List<DictionaryDtos.Sense> senses, JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                appendTextValue(senses, item);
            }
        } else {
            appendTextValue(senses, node);
        }
    }

    private void appendTextValue(List<DictionaryDtos.Sense> senses, JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray() || node.isObject()) {
            appendTextValues(senses, node);
            return;
        }
        String text = cleanText(node.asText());
        if (!text.isEmpty()) {
            senses.add(new DictionaryDtos.Sense(senses.size(), text));
        }
    }

    private List<String> readExamTypes(JsonNode ec) {
        Set<String> values = new LinkedHashSet<>();
        JsonNode node = ec.path("exam_type");
        if (node.isArray()) {
            for (JsonNode item : node) {
                String value = cleanText(firstText(item));
                if (!value.isEmpty()) {
                    values.add(value);
                }
            }
        } else if (node.isTextual()) {
            String value = cleanText(node.asText());
            if (!value.isEmpty()) {
                values.add(value);
            }
        }
        return List.copyOf(values);
    }

    private List<DictionaryDtos.WordForm> readWordForms(JsonNode wordNode) {
        JsonNode wfs = wordNode.path("wfs");
        if (!wfs.isArray()) {
            return List.of();
        }
        Map<String, String> forms = new LinkedHashMap<>();
        for (JsonNode item : wfs) {
            JsonNode wf = item.has("wf") ? item.get("wf") : item;
            String name = cleanText(firstText(wf.get("name")));
            String value = cleanText(firstText(wf.get("value")));
            if (!name.isEmpty() && !value.isEmpty()) {
                forms.putIfAbsent(name, value);
            }
        }
        List<DictionaryDtos.WordForm> result = new ArrayList<>(forms.size());
        forms.forEach((name, value) -> result.add(new DictionaryDtos.WordForm(name, value)));
        return result;
    }

    private List<DictionaryDtos.Phrase> readPhrases(JsonNode root) {
        JsonNode items = root.path("phrs").path("phrs");
        if (!items.isArray()) {
            return List.of();
        }
        List<DictionaryDtos.Phrase> phrases = new ArrayList<>();
        for (JsonNode item : items) {
            if (phrases.size() >= MAX_PHRASES) {
                break;
            }
            JsonNode phr = item.has("phr") ? item.get("phr") : item;
            String headword = cleanText(firstText(phr.path("headword").path("l").path("i")));
            if (headword.isEmpty()) {
                continue;
            }
            List<String> translations = new ArrayList<>();
            JsonNode trs = phr.path("trs");
            if (trs.isArray()) {
                for (JsonNode trsItem : trs) {
                    JsonNode tr = trsItem.path("tr");
                    if (tr.isArray()) {
                        for (JsonNode trItem : tr) {
                            collectStrings(translations, trItem.path("l").path("i"));
                        }
                    } else {
                        collectStrings(translations, tr.path("l").path("i"));
                    }
                }
            }
            if (!translations.isEmpty()) {
                phrases.add(new DictionaryDtos.Phrase(headword, List.copyOf(translations)));
            }
        }
        return List.copyOf(phrases);
    }

    private List<DictionaryDtos.Synonym> readSynonyms(JsonNode root) {
        JsonNode items = root.path("syno").path("synos");
        if (!items.isArray()) {
            return List.of();
        }
        List<DictionaryDtos.Synonym> synonyms = new ArrayList<>();
        for (JsonNode item : items) {
            if (synonyms.size() >= MAX_SYNONYM_GROUPS) {
                break;
            }
            JsonNode syno = item.has("syno") ? item.get("syno") : item;
            String pos = cleanText(firstText(syno.get("pos")));
            String translation = cleanText(firstText(syno.get("tran")));
            Set<String> words = new LinkedHashSet<>();
            JsonNode ws = syno.path("ws");
            if (ws.isArray()) {
                for (JsonNode wordItem : ws) {
                    String word = cleanText(firstText(
                            wordItem.isObject() ? wordItem.get("w") : wordItem));
                    if (!word.isEmpty()) {
                        words.add(word);
                    }
                }
            } else if (ws.isTextual()) {
                String word = cleanText(ws.asText());
                if (!word.isEmpty()) {
                    words.add(word);
                }
            }
            if (!words.isEmpty()) {
                synonyms.add(new DictionaryDtos.Synonym(
                        pos, translation, List.copyOf(words)));
            }
        }
        return List.copyOf(synonyms);
    }

    private void collectStrings(List<String> out, JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                collectStrings(out, item);
            }
            return;
        }
        if (node.isObject()) {
            return;
        }
        String value = cleanText(node.asText());
        if (!value.isEmpty()) {
            out.add(value);
        }
    }

    private static String firstText(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return "";
        }
        if (node.isArray()) {
            return node.isEmpty() ? "" : firstText(node.get(0));
        }
        if (node.isObject()) {
            return firstText(node.path("i"));
        }
        return node.asText("");
    }

    /** 只去掉在线释义里偶发的加粗标签；保留 {@code <非正式>} 这类语域标注。 */
    private static String cleanText(String value) {
        if (value == null) {
            return "";
        }
        String text = BOLD_TAG.matcher(value).replaceAll("");
        text = text.replace("&nbsp;", " ").replace('\u00a0', ' ');
        return WHITESPACE.matcher(text).replaceAll(" ").trim();
    }

    /** 与离线实现一致的词头清洗：折叠空白、去首尾、限制长度。 */
    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        String cleaned = WHITESPACE.matcher(value).replaceAll(" ").trim();
        int codePoints = cleaned.codePointCount(0, cleaned.length());
        if (codePoints > MAX_QUERY_CHARS) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, MAX_QUERY_CHARS));
        }
        return cleaned;
    }

    /**
     * 在线词条没有数据库 id，用词头的小写 SHA-256 前 48 位生成负数稳定 id，
     * 既不与离线正数 id 冲突，也落在 JS 安全整数范围内。
     */
    public static long syntheticId(String word) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(
                    word.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            long value = 0;
            for (int i = 0; i < 6; i++) {
                value = (value << 8) | (hash[i] & 0xFFL);
            }
            return -(value + 1);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    private void rememberId(DictionaryDtos.Entry entry) {
        if (idToWord != null) {
            idToWord.put(entry.id(), entry.word());
        }
    }

    private boolean coolingDown() {
        long start = cooldownStartedAt;
        if (start == Long.MIN_VALUE) {
            return false;
        }
        long cooldownSeconds = Math.max(0, properties.getOnline().getFailureCooldownSeconds());
        return System.nanoTime() - start < TimeUnit.SECONDS.toNanos(cooldownSeconds);
    }

    private void markFailure(String query, Exception ex) {
        cooldownStartedAt = System.nanoTime();
        log.warn("在线词典查询失败（{}），进入冷却并改用离线兜底：{}", query, ex.getMessage());
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DICTIONARY_UNAVAILABLE",
                "在线词典暂时不可用，请稍后重试");
    }
}
