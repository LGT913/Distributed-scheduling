package com.lgt.scheduler.config;

import jakarta.annotation.PreDestroy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.CustomizableThreadFactory;

/**
 * 抓取线程池装配。
 *
 * @author lgt
 */
@Configuration
public class ThreadPoolConfig {

    private CrawlThreadPoolExecutor executor;

    @Bean(name = "crawlExecutor", destroyMethod = "")
    public CrawlThreadPoolExecutor crawlExecutor(ExecutorProperties properties,
                                                 RejectedTaskHandler rejectedTaskHandler) {
        this.executor = new CrawlThreadPoolExecutor(
                properties.getCorePoolSize(),
                properties.getMaxPoolSize(),
                properties.getKeepAliveSeconds(),
                properties.getQueueCapacity(),
                new CustomizableThreadFactory(properties.getThreadNamePrefix()),
                rejectedTaskHandler,
                properties.getAwaitTerminationSeconds());
        return this.executor;
    }

    @PreDestroy
    public void shutdown() {
        if (executor != null) {
            executor.shutdownGracefully();
        }
    }
}