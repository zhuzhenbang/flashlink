package com.flashlink.service;

import com.flashlink.dto.LinkStatsRespDTO;

public interface LinkStatsService {

    /**
     * 多维度并发查询短链访问统计报表
     */
    LinkStatsRespDTO getLinkStats(String shortCode, int days);
}
