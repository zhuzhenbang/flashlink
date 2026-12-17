package com.flashlink.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 短链访问统计 MQ 消息体（使用时间戳毫秒值，避免跨框架时间反序列化兼容性问题）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LinkAccessEventDTO {

    private String msgId;
    private String shortCode;
    private String ip;
    private String os;
    private String browser;
    private String device;
    private Long accessTimestamp;
}
