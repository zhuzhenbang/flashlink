package com.flashlink.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;

/**
 * FlashLink 企业级 AI 运营分析 Agent（Function Calling + 滑窗记忆 + SSE 流式输出 + 超时降级）
 */
@Slf4j
@Service
public class AiOpsAgentService {

    private static final String SYSTEM_PROMPT = """
            你是 FlashLink 高并发短链平台的专业运营分析与运维助手。
            你的职责：
            1. 当用户询问某条短链的访问量、设备分布或是否存在刷量风险时，必须调用 query_link_stats 工具获取真实数据库统计结果，严禁编造数字。
            2. 当用户希望将长链接生成短链时，必须调用 create_short_link 工具完成创建，并将生成的短链接清晰展示给用户。
            3. 回答请条理清晰、精炼专业，重点指出异常高频 IP 或渠道优化建议。
            """;

    private final DeepSeekClient deepSeekClient;
    private final AiAgentToolExecutor toolExecutor;
    private final AiMemoryService aiMemoryService;
    private final ObjectMapper objectMapper;
    private final ExecutorService statsExecutor;

    public AiOpsAgentService(DeepSeekClient deepSeekClient,
                             AiAgentToolExecutor toolExecutor,
                             AiMemoryService aiMemoryService,
                             ObjectMapper objectMapper,
                             @Qualifier("statsExecutor") ExecutorService statsExecutor) {
        this.deepSeekClient = deepSeekClient;
        this.toolExecutor = toolExecutor;
        this.aiMemoryService = aiMemoryService;
        this.objectMapper = objectMapper;
        this.statsExecutor = statsExecutor;
    }

    /**
     * 异步执行 Agent 推理与工具调用，并通过 SSE 实时流式推送
     */
    public SseEmitter streamChat(String sessionId, String userMessage) {
        SseEmitter emitter = new SseEmitter(60_000L);

        statsExecutor.execute(() -> {
            long startMs = System.currentTimeMillis();
            try {
                if (!deepSeekClient.isConfigured()) {
                    sendSse(emitter, "token", "⚠️ 尚未配置大模型 API Key，请在 application-local.yml 中填入 flashlink.ai.api-key 后重试。");
                    sendSse(emitter, "done", "[DONE]");
                    emitter.complete();
                    return;
                }

                // 1. 组装上下文：System Prompt + Redis 滑窗历史记忆 + 当前用户提问
                List<Map<String, Object>> messages = new ArrayList<>();
                messages.add(Map.of("role", "system", "content", SYSTEM_PROMPT));
                messages.addAll(aiMemoryService.loadHistory(sessionId));
                messages.add(Map.of("role", "user", "content", userMessage));

                // 2. 第一阶段：让大模型决定是否调用业务工具（Function Calling）
                JsonNode firstResp = deepSeekClient.chatWithTools(messages, toolExecutor.getToolDefinitions());
                JsonNode assistantMsg = firstResp.path("choices").path(0).path("message");
                JsonNode toolCalls = assistantMsg.path("tool_calls");

                String finalAnswer;
                if (toolCalls.isArray() && !toolCalls.isEmpty()) {
                    Map<String, Object> assistantTurn = objectMapper.convertValue(
                            assistantMsg, new TypeReference<Map<String, Object>>() {});
                    messages.add(assistantTurn);

                    // 依次执行工具并把真实结果塞回对话上下文
                    for (JsonNode call : toolCalls) {
                        String toolCallId = call.path("id").asText();
                        String toolName = call.path("function").path("name").asText();
                        String rawArgs = call.path("function").path("arguments").asText("{}");
                        JsonNode parsedArgs = objectMapper.readTree(rawArgs);

                        sendSse(emitter, "tool", "正在调用工具 [" + toolName + "] 获取实时业务数据...\n");
                        String toolResult = toolExecutor.executeTool(toolName, parsedArgs);

                        Map<String, Object> toolMsg = new LinkedHashMap<>();
                        toolMsg.put("role", "tool");
                        toolMsg.put("tool_call_id", toolCallId);
                        toolMsg.put("content", toolResult);
                        messages.add(toolMsg);
                    }

                    // 3. 第二阶段：携带真实业务数据，开启 SSE 流式输出最终分析报告
                    finalAnswer = deepSeekClient.streamChat(messages, delta -> sendSseSilent(emitter, "token", delta));
                } else {
                    finalAnswer = assistantMsg.path("content").asText("");
                    sendSse(emitter, "token", finalAnswer);
                }

                // 4. 写入 Redis 滑窗多轮对话记忆
                aiMemoryService.appendMessage(sessionId, "user", userMessage);
                aiMemoryService.appendMessage(sessionId, "assistant", finalAnswer);

                long costMs = System.currentTimeMillis() - startMs;
                log.info("【AI Agent 审计】sessionId={}, costMs={}ms, answerLength={}", sessionId, costMs, finalAnswer.length());
                sendSse(emitter, "done", "[DONE]");
                emitter.complete();
            } catch (Exception e) {
                log.error("AI Agent 调用异常，触发优雅降级：sessionId={}", sessionId, e);
                sendSseSilent(emitter, "token", "\n[降级提示] 当前智能分析服务繁忙或超时，请稍后再试（您仍可直接访问 /api/stats 接口查看原始统计数据）。");
                sendSseSilent(emitter, "done", "[DONE]");
                emitter.complete();
            }
        });

        return emitter;
    }

    private void sendSse(SseEmitter emitter, String eventName, String data) throws IOException {
        emitter.send(SseEmitter.event().name(eventName).data(data));
    }

    private void sendSseSilent(SseEmitter emitter, String eventName, String data) {
        try {
            sendSse(emitter, eventName, data);
        } catch (IOException ex) {
            log.warn("SSE 客户端连接已断开：{}", ex.getMessage());
        }
    }
}
