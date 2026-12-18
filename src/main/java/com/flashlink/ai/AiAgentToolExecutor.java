package com.flashlink.ai;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashlink.dto.CreateLinkReqDTO;
import com.flashlink.dto.CreateLinkRespDTO;
import com.flashlink.dto.LinkStatsRespDTO;
import com.flashlink.service.LinkStatsService;
import com.flashlink.service.ShortLinkService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI Agent 工具注册与安全护栏执行器（Function Calling 协议）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiAgentToolExecutor {

    private final LinkStatsService linkStatsService;
    private final ShortLinkService shortLinkService;
    private final ObjectMapper objectMapper;

    /**
     * 提供给大模型的 Tool Schema 定义（告诉模型系统里有哪些工具及参数格式）
     */
    public List<Map<String, Object>> getToolDefinitions() {
        Map<String, Object> queryStatsTool = buildFunctionTool(
                "query_link_stats",
                "查询指定短链在最近 N 天（1~30天）内的 PV、UV、操作系统分布、浏览器分布以及 Top 5 活跃访问 IP（可用于排查异常刷量）",
                Map.of(
                        "shortCode", Map.of("type", "string", "description", "短链编码，例如 code0088 或 3GJLg0"),
                        "days", Map.of("type", "integer", "description", "统计天数，必须在 1 到 30 之间，默认 7")),
                List.of("shortCode"));

        Map<String, Object> createLinkTool = buildFunctionTool(
                "create_short_link",
                "将一条以 http:// 或 https:// 开头的原始长链接生成为 FlashLink 6位短链接",
                Map.of(
                        "originUrl", Map.of("type", "string", "description", "原始长链接，必须以 http:// 或 https:// 开头"),
                        "gid", Map.of("type", "string", "description", "业务分组名称，例如 ai-ops 或 marketing")),
                List.of("originUrl"));
        return List.of(queryStatsTool, createLinkTool);
    }

    /**
     * 执行大模型请求调用的工具（带生产级参数校验护栏，绝不盲目信任模型输出的参数！）
     */
    public String executeTool(String toolName, JsonNode args) {
        log.info("【AI Agent 触发工具调用】toolName={}, args={}", toolName, args);
        try {
            if ("query_link_stats".equals(toolName)) {
                String shortCode = args.path("shortCode").asText("").trim();
                int days = args.path("days").asInt(7);
                if (StrUtil.isBlank(shortCode)) {
                    return "{\"error\":\"shortCode 不能为空\"}";
                }
                days = Math.max(1, Math.min(30, days));
                LinkStatsRespDTO stats = linkStatsService.getLinkStats(shortCode, days);
                return objectMapper.writeValueAsString(stats);
            }
            if ("create_short_link".equals(toolName)) {
                String originUrl = args.path("originUrl").asText("");
                String gid = StrUtil.blankToDefault(args.path("gid").asText("ai-ops"), "ai-ops");
                originUrl = originUrl.trim();
                if (StrUtil.isBlank(originUrl)
                        || (!originUrl.startsWith("http://") && !originUrl.startsWith("https://"))) {
                    return "{\"error\":\"originUrl 必须以 http:// 或 https:// 开头\"}";
                }
                CreateLinkReqDTO req = new CreateLinkReqDTO();
                req.setGid(gid);
                req.setOriginUrl(originUrl);
                CreateLinkRespDTO resp = shortLinkService.createShortLink(req);
                return objectMapper.writeValueAsString(resp);
            }
            return "{\"error\":\"不支持的工具名称\"}";
        } catch (Exception e) {
            log.error("AI 工具执行失败：toolName={}", toolName, e);
            return "{\"error\":\"工具执行异常: " + e.getMessage() + "\"}";
        }
    }

    private Map<String, Object> buildFunctionTool(String name,
            String description,
            Map<String, Object> properties,
            List<String> required) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("type", "object");
        parameters.put("properties", properties);
        parameters.put("required", required);

        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", name);
        function.put("description", description);
        function.put("parameters", parameters);

        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("type", "function");
        tool.put("function", function);
        return tool;
    }
}
