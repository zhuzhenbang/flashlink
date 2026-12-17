package com.flashlink.config;

import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redisson 分布式布隆过滤器配置（用于防缓存穿透）
 */
@Slf4j
@Configuration
public class BloomFilterConfig {

    public static final String SHORT_CODE_BLOOM_KEY = "flashlink:bloom:short_code";

    @Bean
    public RBloomFilter<String> shortCodeBloomFilter(RedissonClient redissonClient) {
        RBloomFilter<String> bloomFilter = redissonClient.getBloomFilter(SHORT_CODE_BLOOM_KEY);
        // 预期插入 100 万条短链，容忍误判率 1%
        boolean initialized = bloomFilter.tryInit(1_000_000L, 0.01);
        log.info("短链布隆过滤器加载完成，key={}, 是否首次初始化={}", SHORT_CODE_BLOOM_KEY, initialized);
        return bloomFilter;
    }
}
