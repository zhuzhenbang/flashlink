package com.flashlink.dto;

import lombok.Data;

/**
 * 维度聚合统计单项（如操作系统/浏览器/IP 分布）
 */
@Data
public class MetricCountDTO {

    private String name;
    private Long count;
}
