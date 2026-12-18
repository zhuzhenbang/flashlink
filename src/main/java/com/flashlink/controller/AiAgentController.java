package com.flashlink.controller;

import com.flashlink.ai.AiOpsAgentService;
import com.flashlink.common.ratelimit.SlidingWindowRateLimiter;
import com.flashlink.common.util.RequestParseUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiAgentController {

    private final AiOpsAgentService aiOpsAgentService;
    private final SlidingWindowRateLimiter slidingWindowRateLimiter;

    /**
     * AI 运营分析 Agent 流式对话接口（复用 Redis Lua 限流：单 IP 每 60 秒最多 5 次，保护大模型 Token 成本）
     */
    @GetMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(@RequestParam(defaultValue = "demo-session") String sessionId,
                                 @RequestParam String message,
                                 HttpServletRequest request) throws IOException {
        String clientIp = RequestParseUtil.getClientIp(request);
        if (!slidingWindowRateLimiter.tryAcquire("ai", clientIp, 5, 60)) {
            SseEmitter rejected = new SseEmitter(5_000L);
            rejected.send(SseEmitter.event().name("token").data("请求过于频繁（单 IP 每分钟限 5 次），请稍后再试。"));
            rejected.send(SseEmitter.event().name("done").data("[DONE]"));
            rejected.complete();
            return rejected;
        }
        return aiOpsAgentService.streamChat(sessionId, message);
    }
}
