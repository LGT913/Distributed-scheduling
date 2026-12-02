package com.lgt.scheduler.config;

import com.lgt.scheduler.common.BizException;
import com.lgt.scheduler.common.ErrorCode;
import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 带优雅停机的线程池：先 shutdown，等待在途任务，超时后 shutdownNow。
 *
 * @author lgt
 */
@Slf4j
public class CrawlThreadPoolExecutor extends ThreadPoolExecutor {

    private final long awaitTerminationSeconds;
    private static final int MIN_POOL_SIZE = 1;
    private static final int MAX_POOL_SIZE = 1024;

    public CrawlThreadPoolExecutor(int corePoolSize,
                                   int maximumPoolSize,
                                   long keepAliveSeconds,
                                   int queueCapacity,
                                   ThreadFactory threadFactory,
                                   RejectedExecutionHandler rejectedHandler,
                                   long awaitTerminationSeconds) {
        super(corePoolSize, maximumPoolSize, keepAliveSeconds, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queueCapacity), threadFactory, rejectedHandler);
        this.awaitTerminationSeconds = awaitTerminationSeconds;
    }

    public void shutdownGracefully() {
        shutdown();
        try {
            if (!awaitTermination(awaitTerminationSeconds, TimeUnit.SECONDS)) {
                log.warn("线程池 {}s 内未完成任务，强制关闭", awaitTerminationSeconds);
                shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            shutdownNow();
        }
    }

    public synchronized void adjustPoolSize(int core, int max) {
        if (core < MIN_POOL_SIZE || max < core || max > MAX_POOL_SIZE) {
            throw new BizException(ErrorCode.INVALID_PARAM, "线程池参数不合法: core=" + core + ", max=" + max);
        }
        if (max < getCorePoolSize()) {
            setCorePoolSize(core);
            setMaximumPoolSize(max);
        } else {
            setMaximumPoolSize(max);
            setCorePoolSize(core);
        }
        log.info("线程池参数已调整 core={}, max={}", core, max);
    }
}