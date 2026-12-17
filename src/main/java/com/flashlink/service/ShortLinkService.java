package com.flashlink.service;

import com.flashlink.dto.CreateLinkReqDTO;
import com.flashlink.dto.CreateLinkRespDTO;

public interface ShortLinkService {

    /**
     * 创建短链（MurmurHash + Base62 + 唯一索引冲突重试 + 写入布隆过滤器）
     */
    CreateLinkRespDTO createShortLink(CreateLinkReqDTO req);

    /**
     * 根据短链编码解析原始长链接（Day 2 先落地布隆过滤器防穿透，Day 3 再叠加 Redis 缓存与分布式锁防击穿）
     */
    String resolveOriginUrl(String shortCode);
}
