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
        // TODO (Day 4 - 请你亲手实现) 1. Redis 快速幂等拦截（第一道防线）：
        // 拼出 idempotentKey = String.format(RedisKeyConstant.MQ_IDEMPOTENT_KEY,
        // event.getMsgId());
        String idempotentKey = String.format(RedisKeyConstant.MQ_IDEMPOTENT_KEY, event.getMsgId());
        // 调用 stringRedisTemplate.opsForValue().setIfAbsent(idempotentKey, "1",
        // RedisKeyConstant.MQ_IDEMPOTENT_TTL_MINUTES, TimeUnit.MINUTES);
        Boolean acquired = stringRedisTemplate.opsForValue().setIfAbsent(idempotentKey, "1",
                RedisKeyConstant.MQ_IDEMPOTENT_TTL_MINUTES, TimeUnit.MINUTES);
        // 若 Boolean.FALSE.equals(acquired)，说明短时间内重复消费，打印日志直接 return！
        if (Boolean.FALSE.equals(acquired)) {
            log.warn("重复消费告警，msgId={}", event.getMsgId());
            return;
        }
        // TODO (Day 4 - 请你亲手实现) 2. 在 try { ... } 中落库并累加 PV：
        // 调用下方辅助方法 buildLogEntity(event) 构造 LinkAccessLogDO，执行
        // linkAccessLogMapper.insert(logEntity);
        try {
            LinkAccessLogDO logEntity = buildLogEntity(event);
            linkAccessLogMapper.insert(logEntity);
            // TODO (Day 4 - 请你亲手实现) 4. 插入成功后调用
            // shortLinkMapper.incrementPv(event.getShortCode()); 原子累加 PV；
            shortLinkMapper.incrementPv(event.getShortCode());
        } catch (DuplicateKeyException e) {
            // TODO (Day 4 - 请你亲手实现) 3. 捕获 DuplicateKeyException（第二道防线：MySQL 唯一索引
            // uk_msg_id）：
            // 若命中唯一索引冲突，说明历史已消费过（哪怕 Redis 幂等 Key 过期了），打印重复消费告警并直接 return（不要抛出异常，也不要累加 PV）！
            log.warn("重复消费告警，msgId={}", event.getMsgId());
            return;
        } catch (Exception e) {
            // 若捕获到其他异常 Exception e：
            // 务必先执行 stringRedisTemplate.delete(idempotentKey) 删除 Redis 幂等标记（否则 MQ 重试会被自己的幂等
            // Key 误拦截！），
            // 然后再 throw e 让 Spring 事务回滚并触发 RocketMQ 自动重试！
            stringRedisTemplate.delete(idempotentKey);
            throw e;
        }

        log.debug("收到短链访问事件（待实现幂等落库与 PV 累加）：{}", event);
    }

    /**
     * 辅助方法：将 MQ 事件对象转换为数据库实体（已帮你写好，Step 2 直接调用）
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
