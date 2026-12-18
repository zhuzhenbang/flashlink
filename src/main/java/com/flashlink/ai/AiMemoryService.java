package com.flashlink.ai;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashlink.common.constant.RedisKeyConstant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 基于 Redis List 的滑窗多轮对话记忆服务（控制上下文长度，防止 Token 成本爆炸）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiMemoryService {

    /**
     * 最多保留最近 6 条消息（即 3 轮 user + assistant 对话）
     */
    private static final int MAX_MEMORY_MESSAGES = 6;

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    /**
     * 读取指定会话最近的历史消息
     */
    public List<Map<String, Object>> loadHistory(String sessionId) {
        if (StrUtil.isBlank(sessionId)) {
            return new ArrayList<>();
        }
        String key = String.format(RedisKeyConstant.AI_MEMORY_KEY, sessionId);
        List<String> rawList = stringRedisTemplate.opsForList().range(key, 0, -1);
        List<Map<String, Object>> history = new ArrayList<>();
        if (rawList == null || rawList.isEmpty()) {
            return history;
        }
        for (String json : rawList) {
            try {
                Map<String, Object> msg = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
                });
                history.add(msg);
            } catch (Exception e) {
                log.warn("反序列化历史对话失败，已跳过：sessionId={}, raw={}", sessionId, json, e);
            }
        }
        return history;
    }

    /**
     * 追加一条对话记录，并用 Redis LTRIM 裁剪滑窗（只留最近 MAX_MEMORY_MESSAGES 条）+ 刷新 30 分钟过期时间
     */
    public void appendMessage(String sessionId, String role, String content) {
        if (StrUtil.isBlank(sessionId) || StrUtil.isBlank(content)) {
            return;
        }
        String key = String.format(RedisKeyConstant.AI_MEMORY_KEY, sessionId);
        Map<String, Object> msg = new HashMap<>();
        msg.put("role", role);
        msg.put("content", content);
        try {
            String json = objectMapper.writeValueAsString(msg);
            stringRedisTemplate.opsForList().rightPush(key, json);
            stringRedisTemplate.opsForList().trim(key, -MAX_MEMORY_MESSAGES, -1);
            stringRedisTemplate.expire(key, RedisKeyConstant.AI_MEMORY_TTL_MINUTES, TimeUnit.MINUTES);
        } catch (Exception e) {
            log.warn("序列化对话记录失败，已跳过：sessionId={}, msg={}", sessionId, msg, e);
        }
    }
}
