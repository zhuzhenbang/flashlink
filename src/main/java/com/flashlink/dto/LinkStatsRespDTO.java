package com.flashlink.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 短链多维度统计报表响应体
 */
@Data
@Builder
public class LinkStatsRespDTO {

    private String shortCode;
    private Integer days;
    private Long pv;
    private Long uv;
    private List<MetricCountDTO> osStats;
    private List<MetricCountDTO> browserStats;
    private List<MetricCountDTO> topIps;
    private Long costMs;
}
