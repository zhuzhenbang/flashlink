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
        // TODO (Day 4 - 请你亲手实现) 1. 使用
        // rocketMQTemplate.asyncSend(MqConstant.LINK_ACCESS_TOPIC, event, new
        // SendCallback() { ... })
        // 异步发送访问日志（不阻塞 302 跳转主线程）：

        // TODO (Day 4 - 请你亲手实现) 2. 外层用 try { ... } catch (Exception e) 包裹：
        try {
            rocketMQTemplate.asyncSend(MqConstant.LINK_ACCESS_TOPIC, event, new SendCallback() {
                // - onSuccess(SendResult sendResult): 打印 debug/info 成功日志
                @Override
                public void onSuccess(SendResult sendResult) {
                    log.debug("短链访问事件异步发送成功：shortCode={}, msgId={}, {} ", event.getShortCode(), event.getMsgId(),
                            sendResult);
                }

                // - onException(Throwable e): 打印 warn/error 失败告警日志
                @Override
                public void onException(Throwable e) {
                    log.error("短链访问事件异步发送失败：shortCode={}, msgId={} ", event.getShortCode(), event.getMsgId(), e);
                }
            });
        } catch (Exception e) {
            // 非核心统计链路异常（如 MQ 临时不可用）绝不能抛出并阻断核心 302 跳转！捕获后记录 error 日志即可。
            log.error("短链访问事件异步发送失败：shortCode={}, msgId={} ", event.getShortCode(), event.getMsgId(), e);
        }

        log.debug("准备异步发送短链访问事件（待实现 RocketMQ asyncSend）：shortCode={}, msgId={}",
                event.getShortCode(), event.getMsgId());
    }
}
