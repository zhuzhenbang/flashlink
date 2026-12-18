package com.flashlink.common.ratelimit;

import cn.hutool.core.util.IdUtil;
import com.flashlink.common.constant.RedisKeyConstant;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.Collections;

/**
 * 基于 Redis ZSet + Lua 脚本的分布式滑动窗口限流器
 */
@Component
@RequiredArgsConstructor
public class SlidingWindowRateLimiter {

    private static final DefaultRedisScript<Long> LIMIT_SCRIPT = new DefaultRedisScript<>();

    static {
        LIMIT_SCRIPT.setLocation(new ClassPathResource("lua/sliding_window_rate_limit.lua"));
        LIMIT_SCRIPT.setResultType(Long.class);
    }

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 尝试获取限流令牌
     *
     * @param biz           业务标识（如 create / ai）
     * @param identifier    限流维度（如客户端 IP / 用户 ID）
     * @param maxRequests   时间窗口内允许的最大请求数
     * @param windowSeconds 时间窗口长度（秒）
     * @return true=放行，false=触发限流拒绝
     */
    public boolean tryAcquire(String biz, String identifier, int maxRequests, long windowSeconds) {
        String redisKey = String.format(RedisKeyConstant.RATE_LIMIT_KEY, biz, identifier);
        long nowMs = System.currentTimeMillis();
        long windowMs = windowSeconds * 1000L;
        long windowStartMs = nowMs - windowMs;
        String member = nowMs + "-" + IdUtil.fastSimpleUUID();
        // StringRedisTemplate 传参需统一转为 String，否则 Lua 参数序列化会报 ClassCastException
        Long allowed = stringRedisTemplate.execute(LIMIT_SCRIPT, Collections.singletonList(redisKey),
                String.valueOf(nowMs), String.valueOf(windowStartMs), String.valueOf(maxRequests),
                String.valueOf(windowMs), member);
        return Long.valueOf(1L).equals(allowed);
    }
}
