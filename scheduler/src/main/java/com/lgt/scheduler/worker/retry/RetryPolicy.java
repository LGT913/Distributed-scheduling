package com.lgt.scheduler.worker.retry;

import com.lgt.scheduler.config.RetryProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 退避策略：指数增长 + 上限 + 双向抖动，防止重试风暴。
 *
 * @author lgt
 */
@Component
@RequiredArgsConstructor
public class RetryPolicy {

    private static final int MAX_SHIFT = 6;
    private static final long MIN_DELAY_SECONDS = 1L;

    private final RetryProperties retryProperties;

    public long delaySeconds(int nextAttempt) {
        int shift = Math.min(Math.max(nextAttempt - 1, 0), MAX_SHIFT);
        long base = retryProperties.getBaseBackoffSeconds() << shift;
        long capped = Math.min(base, retryProperties.getMaxBackoffSeconds());
        double jitter = capped * retryProperties.getJitterRatio();
        double offset = jitter > 0.0D ? ThreadLocalRandom.current().nextDouble(-jitter, jitter) : 0.0D;
        return Math.max(MIN_DELAY_SECONDS, Math.round(capped + offset));
    }
}