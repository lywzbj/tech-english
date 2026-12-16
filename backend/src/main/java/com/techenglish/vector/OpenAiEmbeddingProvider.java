package com.techenglish.vector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class OpenAiEmbeddingProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiEmbeddingProvider.class);

    private final VectorProperties properties;
    private final ObjectMapper objectMapper;

    public boolean configured() {
        return properties.getApiKey() != null && !properties.getApiKey().isBlank();
    }

    public float[] embed(String text) {
        if (!configured()) {
            throw ApiException.unavailable("未配置 EMBEDDING_API_KEY");
        }
        String baseUrl = properties.getBaseUrl().replaceAll("/+$", "");
        WebClient client = WebClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("input", text);
        if (properties.getModel().startsWith("text-embedding-3")) {
            body.put("dimensions", properties.getDimension());
        }

        int inputChars = text == null ? 0 : text.length();
        long started = System.currentTimeMillis();
        log.debug("Embedding 请求：model={} baseUrl={} inputChars={}",
                properties.getModel(), baseUrl, inputChars);
        try {
            String raw = client.post()
                    .uri("/embeddings")
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .block(Duration.ofSeconds(properties.getTimeoutSeconds()));
            long latencyMs = System.currentTimeMillis() - started;
            if (raw == null) {
                log.warn("Embedding 调用失败：model={} latencyMs={} error=empty response",
                        properties.getModel(), latencyMs);
                throw ApiException.unavailable("Embedding 服务没有返回内容");
            }
            JsonNode values = objectMapper.readTree(raw).path("data").path(0).path("embedding");
            if (!values.isArray() || values.isEmpty()) {
                log.warn("Embedding 调用失败：model={} latencyMs={} error=empty embedding",
                        properties.getModel(), latencyMs);
                throw ApiException.unavailable("Embedding 返回内容为空");
            }
            float[] vector = new float[values.size()];
            for (int i = 0; i < values.size(); i++) {
                vector[i] = (float) values.get(i).asDouble();
            }
            log.info("Embedding 调用成功：model={} latencyMs={} inputChars={} dimensions={}",
                    properties.getModel(), latencyMs, inputChars, vector.length);
            return vector;
        } catch (ApiException ex) {
            throw ex;
        } catch (WebClientResponseException ex) {
            log.warn("Embedding 调用失败：model={} status={} latencyMs={} error={}",
                    properties.getModel(), ex.getStatusCode().value(),
                    System.currentTimeMillis() - started, ex.getStatusText());
            throw ApiException.unavailable("Embedding 服务返回错误：" + ex.getStatusCode().value());
        } catch (Exception ex) {
            log.warn("Embedding 调用失败：model={} latencyMs={} error={}",
                    properties.getModel(), System.currentTimeMillis() - started, ex.toString());
            throw ApiException.unavailable("Embedding 服务暂时不可用，请稍后重试");
        }
    }
}
