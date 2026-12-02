package com.lgt.scheduler.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 拒绝策略：记录结构化日志与计数，并抛出异常让消费者感知背压。
 * 不静默丢弃任务。
 *
 * @author lgt
 */
@Slf4j
@Component
public class RejectedTaskHandler implements RejectedExecutionHandler {

    private final AtomicLong rejectedCount = new AtomicLong();

    @Override
    public void rejectedExecution(Runnable runnable, ThreadPoolExecutor executor) {
        long total = rejectedCount.incrementAndGet();
        log.warn("crawl executor rejected: activeCount={}, poolSize={}, queueSize={}, rejectedTotal={}",
                executor.getActiveCount(), executor.getPoolSize(), executor.getQueue().size(), total);
        throw new RejectedExecutionException("crawl executor saturated, rejectedTotal=" + total);
    }

    public long getRejectedCount() {
        return rejectedCount.get();
    }
}