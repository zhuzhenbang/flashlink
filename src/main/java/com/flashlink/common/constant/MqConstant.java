package com.flashlink.common.constant;

/**
 * RocketMQ Topic 与消费组常量
 */
public class MqConstant {

    private MqConstant() {
    }

    /**
     * 短链访问统计事件 Topic
     */
    public static final String LINK_ACCESS_TOPIC = "flashlink-access-topic";

    /**
     * 短链访问统计消费者组
     */
    public static final String LINK_ACCESS_CONSUMER_GROUP = "flashlink-access-consumer-group";
}
