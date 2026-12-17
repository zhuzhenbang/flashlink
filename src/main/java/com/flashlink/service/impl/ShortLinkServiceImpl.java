package com.flashlink.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flashlink.common.constant.RedisKeyConstant;
import com.flashlink.common.util.ShortCodeUtil;
import com.flashlink.dto.CreateLinkReqDTO;
import com.flashlink.dto.CreateLinkRespDTO;
import com.flashlink.entity.ShortLinkDO;
import com.flashlink.mapper.ShortLinkMapper;
import com.flashlink.service.ShortLinkService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class ShortLinkServiceImpl implements ShortLinkService {

    private static final int MAX_GENERATE_RETRY = 5;
    private static final String DEFAULT_DOMAIN = "localhost:8080";

    private final ShortLinkMapper shortLinkMapper;
    private final RBloomFilter<String> shortCodeBloomFilter;
    private final StringRedisTemplate stringRedisTemplate;
    private final RedissonClient redissonClient;

    @Override
    public CreateLinkRespDTO createShortLink(CreateLinkReqDTO req) {
        String shortCode = generateUniqueCodeAndInsert(req);

        // 入库成功后再写入布隆过滤器，避免插入失败产生脏位
        shortCodeBloomFilter.add(shortCode);
        long defaultTtlMs = TimeUnit.MINUTES.toMillis(
                RedisKeyConstant.CACHE_BASE_TTL_MINUTES + RandomUtil.randomLong(0, 6));
        if (Integer.valueOf(1).equals(req.getValidType()) && req.getValidDate() != null) {
            long remainMs = Duration.between(LocalDateTime.now(), req.getValidDate()).toMillis();
            defaultTtlMs = Math.min(defaultTtlMs, remainMs);
        }
        stringRedisTemplate.opsForValue().set(String.format(RedisKeyConstant.SHORT_LINK_GOTO_KEY, shortCode),
                req.getOriginUrl(), defaultTtlMs, TimeUnit.MILLISECONDS);

        return CreateLinkRespDTO.builder()
                .shortCode(shortCode)
                .fullShortUrl("http://" + DEFAULT_DOMAIN + "/" + shortCode)
                .originUrl(req.getOriginUrl())
                .gid(StrUtil.blankToDefault(req.getGid(), "default"))
                .build();
    }

    /**
     * 生成短码并依赖数据库唯一索引 uk_short_code 解决高并发哈希冲突
     */
    private String generateUniqueCodeAndInsert(CreateLinkReqDTO req) {
        String candidateSource = req.getOriginUrl();
        for (int attempt = 1; attempt <= MAX_GENERATE_RETRY; attempt++) {
            String shortCode = ShortCodeUtil.generateShortCode(candidateSource);

            ShortLinkDO entity = new ShortLinkDO();
            entity.setShortCode(shortCode);
            entity.setOriginUrl(req.getOriginUrl());
            entity.setDomain(DEFAULT_DOMAIN);
            entity.setGid(StrUtil.blankToDefault(req.getGid(), "default"));
            entity.setValidType(req.getValidType() == null ? 0 : req.getValidType());
            entity.setValidDate(req.getValidDate());
            entity.setEnableStatus(1);
            entity.setTotalPv(0L);
            entity.setDelFlag(0);

            try {
                shortLinkMapper.insert(entity);
                log.info("短链创建成功：shortCode={}, attempt={}", shortCode, attempt);
                return shortCode;
            } catch (DuplicateKeyException e) {
                // 并发下依赖数据库唯一索引 uk_short_code 兜底，加盐重算后重试
                log.warn("短链编码哈希冲突，触发加盐重试：shortCode={}, attempt={}", shortCode, attempt);
                candidateSource = req.getOriginUrl() + "#" + IdUtil.fastSimpleUUID();
            }
        }
        throw new IllegalStateException("短链生成冲突次数超过上限，请重试");
    }

    @Override
    public String resolveOriginUrl(String shortCode) {
        // 1. 第一道防线：布隆过滤器拦截绝对不存在的短链，防止缓存穿透打死 MySQL
        if (!shortCodeBloomFilter.contains(shortCode)) {
            log.info("【布隆过滤器拦截】短链不存在，直接拦截不查库：shortCode={}", shortCode);
            return null;
        }

        // 2. 查询正常跳转缓存
        String cacheKey = String.format(RedisKeyConstant.SHORT_LINK_GOTO_KEY, shortCode);
        String cachedOriginUrl = stringRedisTemplate.opsForValue().get(cacheKey);
        if (StrUtil.isNotBlank(cachedOriginUrl)) {
            return cachedOriginUrl;
        }

        // 3. 查询空值占位缓存，防止布隆过滤器误判时请求仍穿透到 MySQL
        String nullKey = String.format(RedisKeyConstant.SHORT_LINK_IS_NULL_KEY, shortCode);
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(nullKey))) {
            return null;
        }

        // 4. 获取 Redisson 分布式锁，防止热点 Key 失效瞬间大量请求击穿数据库
        RLock lock = redissonClient.getLock(String.format(RedisKeyConstant.SHORT_LINK_LOCK_KEY, shortCode));
        lock.lock();
        try {
            // 5. 锁内 Double Check（双检），避免排队线程重复回源查库
            cachedOriginUrl = stringRedisTemplate.opsForValue().get(cacheKey);
            if (StrUtil.isNotBlank(cachedOriginUrl)) {
                return cachedOriginUrl;
            }
            if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(nullKey))) {
                return null;
            }

            // 6. 查库并按短链实际剩余有效期回写缓存（防过期短链超期跳转 & 随机 TTL 防雪崩）
            ShortLinkDO link = queryDbAndValidate(shortCode);
            if (link == null) {
                stringRedisTemplate.opsForValue().set(nullKey, "-", RedisKeyConstant.CACHE_NULL_TTL_MINUTES,
                        TimeUnit.MINUTES);
                return null;
            }

            long actualTtlMs = calculateCacheTtlMs(link);
            if (actualTtlMs <= 0) {
                stringRedisTemplate.opsForValue().set(nullKey, "-", RedisKeyConstant.CACHE_NULL_TTL_MINUTES,
                        TimeUnit.MINUTES);
                return null;
            }

            stringRedisTemplate.opsForValue().set(cacheKey, link.getOriginUrl(), actualTtlMs, TimeUnit.MILLISECONDS);
            return link.getOriginUrl();
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 计算缓存实际 TTL（毫秒）：取“默认随机 TTL”与“短链剩余有效期”的较小值
     */
    private long calculateCacheTtlMs(ShortLinkDO link) {
        long defaultTtlMs = TimeUnit.MINUTES.toMillis(
                RedisKeyConstant.CACHE_BASE_TTL_MINUTES + RandomUtil.randomLong(0, 6));
        if (Integer.valueOf(1).equals(link.getValidType()) && link.getValidDate() != null) {
            long remainMs = Duration.between(LocalDateTime.now(), link.getValidDate()).toMillis();
            return Math.min(defaultTtlMs, remainMs);
        }
        return defaultTtlMs;
    }

    /**
     * 查库并校验短链是否有效
     */
    private ShortLinkDO queryDbAndValidate(String shortCode) {
        ShortLinkDO link = shortLinkMapper.selectOne(
                new LambdaQueryWrapper<ShortLinkDO>()
                        .eq(ShortLinkDO::getShortCode, shortCode)
                        .eq(ShortLinkDO::getEnableStatus, 1));
        if (link == null) {
            return null;
        }
        if (Integer.valueOf(1).equals(link.getValidType())
                && link.getValidDate() != null
                && link.getValidDate().isBefore(LocalDateTime.now())) {
            log.info("短链已过期：shortCode={}", shortCode);
            return null;
        }
        return link;
    }
}
