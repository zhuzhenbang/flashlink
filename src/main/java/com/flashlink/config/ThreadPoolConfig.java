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
        // IO 密集型多路统计查询：有界队列防 OOM，自定义线程名便于排查，队列满时 CallerRuns 兜底
        int corePoolSize = Runtime.getRuntime().availableProcessors() * 2;
        AtomicInteger threadIdx = new AtomicInteger(1);
        ThreadFactory threadFactory = runnable -> new Thread(runnable,
                "flashlink-stats-" + threadIdx.getAndIncrement());

        return new ThreadPoolExecutor(corePoolSize, corePoolSize * 2, 60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(200), threadFactory,
                new ThreadPoolExecutor.CallerRunsPolicy());
    }
}
