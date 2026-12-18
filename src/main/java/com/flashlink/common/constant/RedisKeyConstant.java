package com.flashlink.common.constant;

/**
 * Redis 缓存与分布式锁 Key 常量
 */
public class RedisKeyConstant {

    private RedisKeyConstant() {
    }

    /**
     * 短链正常跳转缓存 Key：flashlink:goto:{shortCode}
     */
    public static final String SHORT_LINK_GOTO_KEY = "flashlink:goto:%s";

    /**
     * 短链空值占位缓存 Key：flashlink:is_null:{shortCode}（防布隆过滤器误判后的缓存穿透）
     */
    public static final String SHORT_LINK_IS_NULL_KEY = "flashlink:is_null:%s";

    /**
     * Redisson 分布式锁 Key：flashlink:lock:goto:{shortCode}（防热点 Key 失效时的缓存击穿）
     */
    public static final String SHORT_LINK_LOCK_KEY = "flashlink:lock:goto:%s";

    /**
     * 正常缓存基础过期时间（分钟），使用时建议叠加随机偏移量防雪崩
     */
    public static final long CACHE_BASE_TTL_MINUTES = 30L;

    /**
     * 空值缓存过期时间（分钟）
     */
    public static final long CACHE_NULL_TTL_MINUTES = 2L;

    /**
     * MQ 消费幂等去重 Key：flashlink:mq:idempotent:{msgId}
     */
    public static final String MQ_IDEMPOTENT_KEY = "flashlink:mq:idempotent:%s";

    /**
     * MQ 消费幂等 Key 过期时间（分钟）
     */
    public static final long MQ_IDEMPOTENT_TTL_MINUTES = 10L;

    /**
     * 滑动窗口限流 Key：flashlink:ratelimit:{biz}:{identifier}
     */
    public static final String RATE_LIMIT_KEY = "flashlink:ratelimit:%s:%s";

    /**
     * AI 多轮对话滑窗记忆 Key：flashlink:ai:memory:{sessionId}
     */
    public static final String AI_MEMORY_KEY = "flashlink:ai:memory:%s";

    /**
     * AI 对话记忆过期时间（分钟）
     */
    public static final long AI_MEMORY_TTL_MINUTES = 30L;
}
