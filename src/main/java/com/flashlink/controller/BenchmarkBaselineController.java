package com.flashlink.controller;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flashlink.common.result.Result;
import com.flashlink.common.util.RequestParseUtil;
import com.flashlink.dto.LinkStatsRespDTO;
import com.flashlink.dto.MetricCountDTO;
import com.flashlink.dto.PvUvSummaryDTO;
import com.flashlink.entity.LinkAccessLogDO;
import com.flashlink.entity.ShortLinkDO;
import com.flashlink.mapper.LinkAccessLogMapper;
import com.flashlink.mapper.ShortLinkMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RBloomFilter;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 压测基线对照 Controller（仅在 spring.profiles.active=bench 时生效，用于对比优化前后的 QPS 与耗时）
 */
@Profile("bench")
@RestController
@RequestMapping("/bench")
@RequiredArgsConstructor
public class BenchmarkBaselineController {

    private static final String SAMPLE_SHORT_CODE = "bench01";

    private final ShortLinkMapper shortLinkMapper;
    private final LinkAccessLogMapper linkAccessLogMapper;
    private final RBloomFilter<String> shortCodeBloomFilter;

    /**
     * 初始化压测样本短链 bench01 并加入布隆过滤器
     */
    @PostMapping("/init-sample")
    public Result<String> initSample() {
        ShortLinkDO existing = shortLinkMapper.selectOne(
                new LambdaQueryWrapper<ShortLinkDO>()
                        .eq(ShortLinkDO::getShortCode, SAMPLE_SHORT_CODE));
        if (existing == null) {
            ShortLinkDO entity = new ShortLinkDO();
            entity.setShortCode(SAMPLE_SHORT_CODE);
            entity.setOriginUrl("https://www.baidu.com");
            entity.setDomain("localhost:8080");
            entity.setGid("bench");
            entity.setValidType(0);
            entity.setEnableStatus(1);
            entity.setTotalPv(0L);
            entity.setDelFlag(0);
            shortLinkMapper.insert(entity);
        }
        shortCodeBloomFilter.add(SAMPLE_SHORT_CODE);
        return Result.success("bench01 ready");
    }

    /**
     * 优化前 V1 基线跳转：无 Redis 缓存，每次同步查 MySQL + 同步写明细日志 + 同步更新 PV
     */
    @GetMapping("/baseline/{shortCode}")
    @Transactional(rollbackFor = Exception.class)
    public void baselineRedirect(@PathVariable String shortCode,
                                 HttpServletRequest request,
                                 HttpServletResponse response) throws IOException {
        ShortLinkDO link = shortLinkMapper.selectOne(
                new LambdaQueryWrapper<ShortLinkDO>()
                        .eq(ShortLinkDO::getShortCode, shortCode)
                        .eq(ShortLinkDO::getEnableStatus, 1));
        if (link == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write("短链接不存在或已失效");
            return;
        }

        String userAgent = request.getHeader("User-Agent");
        LinkAccessLogDO logDO = new LinkAccessLogDO();
        logDO.setShortCode(shortCode);
        logDO.setMsgId(IdUtil.fastSimpleUUID());
        logDO.setIp(RequestParseUtil.getClientIp(request));
        logDO.setOs(RequestParseUtil.parseOs(userAgent));
        logDO.setBrowser(RequestParseUtil.parseBrowser(userAgent));
        logDO.setDevice(RequestParseUtil.parseDevice(userAgent));
        logDO.setAccessTime(LocalDateTime.now());
        linkAccessLogMapper.insert(logDO);

        shortLinkMapper.incrementPv(shortCode);
        response.sendRedirect(link.getOriginUrl());
    }

    /**
     * 优化前 V1 基线统计：单线程串行执行 4 条聚合 SQL，与 CompletableFuture 并发版本对比
     */
    @GetMapping("/stats-serial/{shortCode}")
    public Result<LinkStatsRespDTO> statsSerial(@PathVariable String shortCode,
                                                @RequestParam(defaultValue = "30") int days) {
        if (days < 1 || days > 30) {
            throw new IllegalArgumentException("统计天数必须在 1~30 天之间");
        }
        LocalDateTime startTime = LocalDateTime.now().minusDays(days);
        long startMs = System.currentTimeMillis();

        PvUvSummaryDTO pvUv = linkAccessLogMapper.selectPvUv(shortCode, startTime);
        List<MetricCountDTO> osStats = linkAccessLogMapper.selectOsStats(shortCode, startTime);
        List<MetricCountDTO> browserStats = linkAccessLogMapper.selectBrowserStats(shortCode, startTime);
        List<MetricCountDTO> topIps = linkAccessLogMapper.selectTopIps(shortCode, startTime);

        LinkStatsRespDTO resp = LinkStatsRespDTO.builder()
                .shortCode(shortCode)
                .days(days)
                .pv(pvUv != null && pvUv.getPv() != null ? pvUv.getPv() : 0L)
                .uv(pvUv != null && pvUv.getUv() != null ? pvUv.getUv() : 0L)
                .osStats(osStats)
                .browserStats(browserStats)
                .topIps(topIps)
                .costMs(System.currentTimeMillis() - startMs)
                .build();
        return Result.success(resp);
    }
}
