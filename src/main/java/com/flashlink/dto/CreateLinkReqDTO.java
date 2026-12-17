package com.flashlink.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class CreateLinkReqDTO {

    @NotBlank(message = "原始长链接不能为空")
    @Pattern(regexp = "^https?://.+", message = "长链接必须以 http:// 或 https:// 开头")
    private String originUrl;

    /**
     * 业务分组（如 promotion / campus / sms）
     */
    private String gid = "default";

    /**
     * 有效期类型：0 永久有效，1 自定义过期时间
     */
    private Integer validType = 0;

    /**
     * 自定义过期时间（validType=1 时生效）
     */
    private LocalDateTime validDate;
}
