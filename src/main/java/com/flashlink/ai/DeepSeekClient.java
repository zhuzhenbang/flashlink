package com.flashlink.ai;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashlink.config.AiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 底层大模型 HTTP / SSE 客户端（使用 JDK 21 原生 HttpClient，零第三方 SDK 冲突，带严格超时控制）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeepSeekClient {

    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /**
     * 非流式请求（用于第一阶段 Tool Calling 决策，带 15 秒读取超时）
     */
    public JsonNode chatWithTools(List<Map<String, Object>> messages, List<Map<String, Object>> tools) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", aiProperties.getModel());
        body.put("messages", messages);
        body.put("tools", tools);
        body.put("tool_choice", "auto");
        body.put("temperature", 0.3);
        body.put("stream", false);

        String payload = objectMapper.writeValueAsString(body);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(resolveEndpoint()))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + aiProperties.getApiKey())
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IllegalStateException("大模型接口异常，HTTP " + response.statusCode() + ": " + response.body());
        }
        return objectMapper.readTree(response.body());
    }

    /**
     * 流式 SSE 请求（用于第二阶段实时逐字推送最终分析结果，带 25 秒读取超时）
     */
    public String streamChat(List<Map<String, Object>> messages, Consumer<String> onDelta) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", aiProperties.getModel());
        body.put("messages", messages);
        body.put("temperature", 0.5);
        body.put("stream", true);

        String payload = objectMapper.writeValueAsString(body);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(resolveEndpoint()))
                .timeout(Duration.ofSeconds(25))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + aiProperties.getApiKey())
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();

        HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            String err = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
            throw new IllegalStateException("大模型流式接口异常，HTTP " + response.statusCode() + ": " + err);
        }

        StringBuilder fullAnswer = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                String data = line.substring(5).trim();
                if ("[DONE]".equals(data) || StrUtil.isBlank(data)) {
                    break;
                }
                JsonNode chunk = objectMapper.readTree(data);
                JsonNode deltaContent = chunk.path("choices").path(0).path("delta").path("content");
                if (!deltaContent.isMissingNode() && !deltaContent.isNull()) {
                    String text = deltaContent.asText();
                    if (!text.isEmpty()) {
                        fullAnswer.append(text);
                        onDelta.accept(text);
                    }
                }
            }
        }
        return fullAnswer.toString();
    }

    public boolean isConfigured() {
        return StrUtil.isNotBlank(aiProperties.getApiKey());
    }

    private String resolveEndpoint() {
        String base = StrUtil.removeSuffix(aiProperties.getBaseUrl().trim(), "/");
        return base.endsWith("/chat/completions") ? base : base + "/chat/completions";
    }
}
