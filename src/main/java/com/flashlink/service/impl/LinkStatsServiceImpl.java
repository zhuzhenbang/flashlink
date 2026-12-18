package com.flashlink.service.impl;

import com.flashlink.dto.LinkStatsRespDTO;
import com.flashlink.dto.MetricCountDTO;
import com.flashlink.dto.PvUvSummaryDTO;
import com.flashlink.mapper.LinkAccessLogMapper;
import com.flashlink.service.LinkStatsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 短链访问统计服务（JUC CompletableFuture 多路并发聚合）
 */
@Slf4j
@Service
public class LinkStatsServiceImpl implements LinkStatsService {

    private final LinkAccessLogMapper linkAccessLogMapper;
    private final ExecutorService statsExecutor;

    // 显式构造器配 @Qualifier，避免 Spring 容器内存在多个 Executor Bean 时注入冲突
    public LinkStatsServiceImpl(LinkAccessLogMapper linkAccessLogMapper,
            @Qualifier("statsExecutor") ExecutorService statsExecutor) {
        this.linkAccessLogMapper = linkAccessLogMapper;
        this.statsExecutor = statsExecutor;
    }

    @Override
    public LinkStatsRespDTO getLinkStats(String shortCode, int days) {
        // 生产级参数护栏：限制最大查询跨度，防止大时间范围扫库拖垮 MySQL（后续 AI Agent 工具也会复用此护栏）
        if (days < 1 || days > 30) {
            throw new IllegalArgumentException("统计天数必须在 1~30 天之间");
        }
        LocalDateTime startTime = LocalDateTime.now().minusDays(days);
        long startMs = System.currentTimeMillis();

        // 1. 并行发起 4 个统计查询
        CompletableFuture<PvUvSummaryDTO> pvUvFuture = CompletableFuture.supplyAsync(() -> {
            log.info("并行查询 PV/UV 汇总，当前线程={}", Thread.currentThread().getName());
            return linkAccessLogMapper.selectPvUv(shortCode, startTime);
        }, statsExecutor);
        CompletableFuture<List<MetricCountDTO>> osFuture = CompletableFuture.supplyAsync(() -> {
            log.info("并行查询操作系统分布，当前线程={}", Thread.currentThread().getName());
            return linkAccessLogMapper.selectOsStats(shortCode, startTime);
        }, statsExecutor);
        CompletableFuture<List<MetricCountDTO>> browserFuture = CompletableFuture.supplyAsync(() -> {
            log.info("并行查询浏览器分布，当前线程={}", Thread.currentThread().getName());
            return linkAccessLogMapper.selectBrowserStats(shortCode, startTime);
        }, statsExecutor);
        CompletableFuture<List<MetricCountDTO>> topIpsFuture = CompletableFuture.supplyAsync(() -> {
            log.info("并行查询 Top IP 分布，当前线程={}", Thread.currentThread().getName());
            return linkAccessLogMapper.selectTopIps(shortCode, startTime);
        }, statsExecutor);
        // 2. 等待全部完成并做超时控制
        try {
            CompletableFuture.allOf(pvUvFuture, osFuture, browserFuture, topIpsFuture)
                    .get(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("统计查询被中断", e);
        } catch (TimeoutException | ExecutionException e) {
            log.error("并发统计查询异常：shortCode={}", shortCode, e);
            throw new RuntimeException("统计查询超时或异常", e);
        }

        // 3. 汇总结果并返回
        PvUvSummaryDTO pvUv = pvUvFuture.join();
        List<MetricCountDTO> osStats = osFuture.join();
        List<MetricCountDTO> browserStats = browserFuture.join();
        List<MetricCountDTO> topIps = topIpsFuture.join();

        return LinkStatsRespDTO.builder()
                .shortCode(shortCode)
                .days(days)
                .pv(pvUv != null && pvUv.getPv() != null ? pvUv.getPv() : 0L)
                .uv(pvUv != null && pvUv.getUv() != null ? pvUv.getUv() : 0L)
                .osStats(osStats)
                .browserStats(browserStats)
                .topIps(topIps)
                .costMs(System.currentTimeMillis() - startMs)
                .build();
    }
}
