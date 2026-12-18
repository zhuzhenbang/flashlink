package com.flashlink.mq;

import cn.hutool.core.util.StrUtil;
import com.flashlink.common.constant.MqConstant;
import com.flashlink.common.constant.RedisKeyConstant;
import com.flashlink.dto.LinkAccessEventDTO;
import com.flashlink.entity.LinkAccessLogDO;
import com.flashlink.mapper.LinkAccessLogMapper;
import com.flashlink.mapper.ShortLinkMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.TimeUnit;

/**
 * 短链访问事件 RocketMQ 消费者（Redis + MySQL 唯一索引双层消费幂等）
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(topic = MqConstant.LINK_ACCESS_TOPIC, consumerGroup = MqConstant.LINK_ACCESS_CONSUMER_GROUP)
public class LinkAccessEventConsumer implements RocketMQListener<LinkAccessEventDTO> {

    private final StringRedisTemplate stringRedisTemplate;
    private final LinkAccessLogMapper linkAccessLogMapper;
    private final ShortLinkMapper shortLinkMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void onMessage(LinkAccessEventDTO event) {
        // 1. Redis 快速幂等拦截
        String idempotentKey = String.format(RedisKeyConstant.MQ_IDEMPOTENT_KEY, event.getMsgId());
        Boolean acquired = stringRedisTemplate.opsForValue().setIfAbsent(idempotentKey, "1",
                RedisKeyConstant.MQ_IDEMPOTENT_TTL_MINUTES, TimeUnit.MINUTES);
        if (Boolean.FALSE.equals(acquired)) {
            log.warn("重复消费告警，msgId={}", event.getMsgId());
            return;
        }
        // 2. 落库并原子累加 PV
        try {
            LinkAccessLogDO logEntity = buildLogEntity(event);
            linkAccessLogMapper.insert(logEntity);
            shortLinkMapper.incrementPv(event.getShortCode());
        } catch (DuplicateKeyException e) {
            // MySQL 唯一索引兜底幂等
            log.warn("重复消费告警，msgId={}", event.getMsgId());
            return;
        } catch (Exception e) {
            // 非幂等异常删除 Redis 标记，避免阻塞 MQ 重试
            stringRedisTemplate.delete(idempotentKey);
            throw e;
        }

        log.debug("短链访问事件消费完成：shortCode={}, msgId={}", event.getShortCode(), event.getMsgId());
    }

    /**
     * 辅助方法：将 MQ 事件对象转换为数据库实体
     */
    private LinkAccessLogDO buildLogEntity(LinkAccessEventDTO event) {
        LocalDateTime accessTime = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(event.getAccessTimestamp()),
                ZoneId.systemDefault());
        LinkAccessLogDO logEntity = new LinkAccessLogDO();
        logEntity.setShortCode(event.getShortCode());
        logEntity.setMsgId(event.getMsgId());
        logEntity.setIp(StrUtil.subPre(event.getIp(), 64));
        logEntity.setOs(StrUtil.subPre(event.getOs(), 32));
        logEntity.setBrowser(StrUtil.subPre(event.getBrowser(), 32));
        logEntity.setDevice(StrUtil.subPre(event.getDevice(), 16));
        logEntity.setAccessTime(accessTime);
        return logEntity;
    }
}
