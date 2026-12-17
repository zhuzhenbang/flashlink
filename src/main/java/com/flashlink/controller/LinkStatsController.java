package com.flashlink.controller;

import com.flashlink.common.result.Result;
import com.flashlink.dto.LinkStatsRespDTO;
import com.flashlink.service.LinkStatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class LinkStatsController {

    private final LinkStatsService linkStatsService;

    /**
     * 查询指定短链的多维度访问统计报表
     */
    @GetMapping("/{shortCode}")
    public Result<LinkStatsRespDTO> stats(@PathVariable String shortCode,
                                          @RequestParam(defaultValue = "7") int days) {
        return Result.success(linkStatsService.getLinkStats(shortCode, days));
    }
}
