package com.flashlink.mq;

import com.flashlink.common.constant.MqConstant;
import com.flashlink.dto.LinkAccessEventDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.stereotype.Component;

/**
 * 短链访问事件 RocketMQ 异步生产者
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LinkAccessEventProducer {

    private final RocketMQTemplate rocketMQTemplate;

    public void sendAccessEvent(LinkAccessEventDTO event) {
        try {
            rocketMQTemplate.asyncSend(MqConstant.LINK_ACCESS_TOPIC, event, new SendCallback() {
                @Override
                public void onSuccess(SendResult sendResult) {
                    log.debug("短链访问事件异步发送成功：shortCode={}, msgId={}, {} ", event.getShortCode(), event.getMsgId(),
                            sendResult);
                }

                @Override
                public void onException(Throwable e) {
                    log.error("短链访问事件异步发送失败：shortCode={}, msgId={} ", event.getShortCode(), event.getMsgId(), e);
                }
            });
        } catch (Exception e) {
            // 非核心统计链路异常（如 MQ 临时不可用）绝不能抛出并阻断核心 302 跳转！捕获后记录 error 日志即可。
            log.error("短链访问事件异步发送失败：shortCode={}, msgId={} ", event.getShortCode(), event.getMsgId(), e);
        }
    }
}
