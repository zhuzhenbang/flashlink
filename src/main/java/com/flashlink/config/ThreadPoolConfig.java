package com.flashlink.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * JUC 自定义业务线程池配置
 */
@Configuration
public class ThreadPoolConfig {

    @Bean(name = "statsExecutor", destroyMethod = "shutdown")
    public ExecutorService statsExecutor() {
        // TODO (Day 5 - 请你亲手实现) 1. 请用 new ThreadPoolExecutor(...) 显式指定 7
        // 大核心参数（替换掉下面临时占位代码）：
        // - corePoolSize：IO 密集型任务（多路查 MySQL），设为
        // Runtime.getRuntime().availableProcessors() * 2
        int corePoolSize = Runtime.getRuntime().availableProcessors() * 2;
        // - maximumPoolSize：corePoolSize * 2
        // - keepAliveTime：60L，单位 TimeUnit.SECONDS
        // - workQueue：有界阻塞队列 new ArrayBlockingQueue<>(200)（思考：为什么不用 Executors 自带的
        // LinkedBlockingQueue 无界队列？）
        // - threadFactory：自定义线程工厂，用 AtomicInteger 将线程命名为 "flashlink-stats-" + idx，方便线上
        // jstack 排查
        AtomicInteger threadIdx = new AtomicInteger(1);
        ThreadFactory threadFactory = runnable -> new Thread(runnable,
                "flashlink-stats-" + threadIdx.getAndIncrement());
        // - handler：拒绝策略 new
        // ThreadPoolExecutor.CallerRunsPolicy()（队列满时由调用方线程兜底执行，不丢统计查询）

        return new ThreadPoolExecutor(corePoolSize, corePoolSize * 2, 60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(200), threadFactory,
                new ThreadPoolExecutor.CallerRunsPolicy());
    }
}
