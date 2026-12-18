package com.flashlink.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 大模型 API 配置（兼容 DeepSeek / 通义千问 DashScope / OpenAI 格式）
 */
@Data
@Component
@ConfigurationProperties(prefix = "flashlink.ai")
public class AiProperties {

    private String baseUrl = "https://api.deepseek.com";
    private String apiKey = "";
    private String model = "deepseek-chat";
}
