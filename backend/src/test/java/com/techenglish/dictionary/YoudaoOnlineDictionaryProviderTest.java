package com.techenglish.dictionary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.techenglish.common.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * 在线词典实现的契约：解析 ec 词条与扩展分区（考试范围、词形变化、短语、
 * 同义词），结果缓存，以及网络失败后进入冷却而不是拖慢离线兜底。
 */
class YoudaoOnlineDictionaryProviderTest {

    private static final String FIXTURE = """
            {
              "ec": {
                "exam_type": ["初中", "高中", "CET4"],
                "word": [{
                  "usphone": "həˈloʊ",
                  "ukphone": "həˈləʊ",
                  "trs": [
                    {"tr": [{"l": {"i": ["int. 喂，你好（<非正式>喂）；<b>嘿</b>"]}}]},
                    {"tr": [
                      {"l": {"i": ["n. 招呼，问候"]}},
                      {"l": {"i": ["v. 打招呼"]}}
                    ]}
                  ],
                  "wfs": [
                    {"wf": {"name": "复数", "value": "hellos"}},
                    {"wf": {"name": "第三人称单数", "value": "helloes"}}
                  ],
                  "return-phrase": {"l": {"i": "hello"}}
                }]
              },
              "phrs": {
                "word": "hello",
                "phrs": [
                  {"phr": {"headword": {"l": {"i": "say hello"}},
                           "trs": [{"tr": {"l": {"i": "打招呼"}}}]}},
                  {"phr": {"headword": {"l": {"i": "hello there"}},
                           "trs": [{"tr": {"l": {"i": ["你好", "嗨"]}}}]}}
                ]
              },
              "syno": {
                "word": "hello",
                "synos": [
                  {"syno": {"pos": "int.", "tran": "你好",
                            "ws": [{"w": "hi"}, {"w": "greetings"}]}}
                ]
              }
            }
            """;

    private HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private volatile int responseStatus = 200;
    private volatile String responseBody = FIXTURE;
    private DictionaryProperties properties;
    private YoudaoOnlineDictionaryProvider provider;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/jsonapi", exchange -> {
            hits.incrementAndGet();
            byte[] payload = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(responseStatus, payload.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });
        server.start();

        properties = new DictionaryProperties();
        properties.getOnline().setBaseUrl(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/jsonapi");
        properties.getOnline().setConnectTimeoutMs(500);
        properties.getOnline().setReadTimeoutMs(1000);
        properties.getOnline().setCacheMinutes(5);
        provider = new YoudaoOnlineDictionaryProvider(properties, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void findByWordParsesEcAndExtraSections() {
        DictionaryDtos.Entry entry = provider.findByWord("  HELLO ").orElseThrow();

        assertThat(entry.provider()).isEqualTo(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        assertThat(entry.word()).isEqualTo("hello");
        assertThat(entry.direction()).isEqualTo("en2ch");
        assertThat(entry.phoneticUk()).isEqualTo("həˈləʊ");
        assertThat(entry.phoneticUs()).isEqualTo("həˈloʊ");
        assertThat(entry.phonetics()).containsExactly("həˈləʊ", "həˈloʊ");
        assertThat(entry.id()).isEqualTo(YoudaoOnlineDictionaryProvider.syntheticId("hello"))
                .isNegative();
        assertThat(entry.senses()).extracting(DictionaryDtos.Sense::text)
                .containsExactly(
                        "int. 喂，你好（<非正式>喂）；嘿",
                        "n. 招呼，问候",
                        "v. 打招呼");
        assertThat(entry.examTypes()).containsExactly("初中", "高中", "CET4");
        assertThat(entry.wordForms()).extracting(DictionaryDtos.WordForm::name)
                .containsExactly("复数", "第三人称单数");
        assertThat(entry.wordForms().get(0).value()).isEqualTo("hellos");
        assertThat(entry.phrases()).hasSize(2);
        assertThat(entry.phrases().get(0).phrase()).isEqualTo("say hello");
        assertThat(entry.phrases().get(0).translations()).containsExactly("打招呼");
        assertThat(entry.phrases().get(1).translations()).containsExactly("你好", "嗨");
        assertThat(entry.synonyms()).hasSize(1);
        assertThat(entry.synonyms().get(0).pos()).isEqualTo("int.");
        assertThat(entry.synonyms().get(0).translation()).isEqualTo("你好");
        assertThat(entry.synonyms().get(0).words()).containsExactly("hi", "greetings");
        assertThat(hits).hasValue(1);

        // 同一词头第二次查询命中内存缓存，不再请求在线接口。
        DictionaryDtos.Entry cached = provider.findByWord("hello").orElseThrow();
        assertThat(cached.id()).isEqualTo(entry.id());
        assertThat(hits).hasValue(1);

        // 缓存过的在线词条可以按合成的负数 id 反查。
        assertThat(provider.findById(entry.id())).isPresent();
        assertThat(hits).hasValue(1);
    }

    @Test
    void findByWordReturnsEmptyWhenEcIsMissing() {
        responseBody = "{\"web_trans\":{\"web-translation\":[]}}";

        assertThat(provider.findByWord("missing")).isEmpty();
        assertThat(provider.isAvailable()).isTrue();
    }

    @Test
    void networkFailureTriggersCooldownAnd503() {
        responseStatus = 500;

        ApiException error = catchThrowableOfType(
                () -> provider.findByWord("hello"), ApiException.class);
        assertThat(error.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(error.getCode()).isEqualTo("DICTIONARY_UNAVAILABLE");
        assertThat(provider.isAvailable()).isFalse();
        assertThat(hits).hasValue(1);

        // 冷却期内直接返回 503，不再发起 HTTP 请求。
        ApiException second = catchThrowableOfType(
                () -> provider.findByWord("hello"), ApiException.class);
        assertThat(second.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(hits).hasValue(1);
    }

    @Test
    void disabledOnlineProviderIsUnavailable() {
        properties.getOnline().setEnabled(false);

        assertThat(provider.isAvailable()).isFalse();
        ApiException error = catchThrowableOfType(
                () -> provider.findByWord("hello"), ApiException.class);
        assertThat(error.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(hits).hasValue(0);
        assertThat(provider.suggest("app", 5)).isEmpty();
        assertThat(provider.listByPos("n", 5)).isEmpty();
    }

    @Test
    void picksReturnPhraseMatchingQuery() {
        responseBody = """
                {"ec":{"word":[
                  {"trs":[{"tr":[{"l":{"i":["n. 错误的词条"]}}]}],
                   "return-phrase":{"l":{"i":"other"}}},
                  {"trs":[{"tr":[{"l":{"i":["n. 目标词条"]}}]}],
                   "return-phrase":{"l":{"i":"target"}}}
                ]}}
                """;

        DictionaryDtos.Entry entry = provider.findByWord("target").orElseThrow();

        assertThat(entry.word()).isEqualTo("target");
        assertThat(entry.senses()).extracting(DictionaryDtos.Sense::text)
                .containsExactly("n. 目标词条");
    }

    @Test
    void fallsBackToEeWordNetEntryWhenEcIsMissing() {
        responseBody = """
                {
                  "ee": {
                    "source": {"name": "WordNet"},
                    "word": {
                      "trs": [{
                        "pos": "n.",
                        "tr": [{"l": {"i": "good luck in making unexpected and fortunate discoveries"}}]
                      }],
                      "phone": ",serən'dipəti",
                      "return-phrase": {"l": {"i": "serendipity"}}
                    }
                  }
                }
                """;

        DictionaryDtos.Entry entry = provider.findByWord("serendipity").orElseThrow();

        assertThat(entry.word()).isEqualTo("serendipity");
        assertThat(entry.direction()).isEqualTo("en2en");
        assertThat(entry.provider()).isEqualTo(YoudaoOnlineDictionaryProvider.PROVIDER_NAME);
        assertThat(entry.phonetics()).containsExactly(",serən'dipəti");
        assertThat(entry.senses()).extracting(DictionaryDtos.Sense::text)
                .containsExactly("n. good luck in making unexpected and fortunate discoveries");
        assertThat(entry.id()).isEqualTo(YoudaoOnlineDictionaryProvider.syntheticId("serendipity"));
    }

    @Test
    void prefersEcOverEeWhenBothArePresent() {
        responseBody = """
                {
                  "ec": {"word": [{
                    "trs": [{"tr": [{"l": {"i": ["n. 意外发现珍奇事物的本领"]}}]}],
                    "return-phrase": {"l": {"i": "serendipity"}}
                  }]},
                  "ee": {"word": {
                    "trs": [{"pos": "n.", "tr": [{"l": {"i": "good luck"}}]}],
                    "return-phrase": {"l": {"i": "serendipity"}}
                  }}
                }
                """;

        DictionaryDtos.Entry entry = provider.findByWord("serendipity").orElseThrow();

        assertThat(entry.direction()).isEqualTo("en2ch");
        assertThat(entry.senses()).extracting(DictionaryDtos.Sense::text)
                .containsExactly("n. 意外发现珍奇事物的本领");
    }

    @Test
    void suggestAndListByPosAreEmptyOnOnlineProvider() {
        assertThat(provider.suggest("app", 10)).isEmpty();
        assertThat(provider.listByPos("n", 10)).isEmpty();
        assertThat(hits).hasValue(0);
    }
}
