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
        // TODO (Day 6 - 请你亲手实现) 1. 准备 Redis Key 与 5 个 Lua 脚本参数：
        // - redisKey = String.format(RedisKeyConstant.RATE_LIMIT_KEY, biz, identifier)
        // - nowMs = System.currentTimeMillis()
        // - windowMs = windowSeconds * 1000L
        // - windowStartMs = nowMs - windowMs
        // - member = nowMs + "-" + IdUtil.fastSimpleUUID()（思考：为什么 member 不能只传 nowMs？）
        String redisKey = String.format(RedisKeyConstant.RATE_LIMIT_KEY, biz, identifier);
        long nowMs = System.currentTimeMillis();
        long windowMs = windowSeconds * 1000L;
        long windowStartMs = nowMs - windowMs;
        String member = nowMs + "-" + IdUtil.fastSimpleUUID();
        // 2. 执行 Lua 脚本并返回是否放行：
        // 注意：StringRedisTemplate 传入的所有 ARGV 参数都必须用 String.valueOf(...) 转成 String，
        // 否则序列化时会报 ClassCastException！
        // 参数顺序对应 sliding_window_rate_limit.lua：now, windowStart, limit, windowMs,
        // member
        // Long allowed = stringRedisTemplate.execute(LIMIT_SCRIPT,
        // Collections.singletonList(redisKey), ...);
        // return Long.valueOf(1L).equals(allowed);
        Long allowed = stringRedisTemplate.execute(LIMIT_SCRIPT, Collections.singletonList(redisKey),
                String.valueOf(nowMs), String.valueOf(windowStartMs), String.valueOf(maxRequests),
                String.valueOf(windowMs), member);
        return Long.valueOf(1L).equals(allowed);
    }
}
