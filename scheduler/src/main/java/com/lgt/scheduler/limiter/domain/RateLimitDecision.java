package com.lgt.scheduler.limiter.domain;

/**
 * 限流判定结果。retryAfterMillis 仅在拒绝时有意义，表示建议的最早重试等待时长。
 *
 * @author lgt
 */
public final class RateLimitDecision {

    private static final long NO_WAIT_MILLIS = 0L;
    private static final RateLimitDecision ALLOWED = new RateLimitDecision(true, NO_WAIT_MILLIS);

    private final boolean allowed;
    private final long retryAfterMillis;

    private RateLimitDecision(boolean allowed, long retryAfterMillis) {
        this.allowed = allowed;
        this.retryAfterMillis = retryAfterMillis;
    }

    public static RateLimitDecision allow() {
        return ALLOWED;
    }

    public static RateLimitDecision reject(long retryAfterMillis) {
        return new RateLimitDecision(false, retryAfterMillis);
    }

    public boolean isAllowed() {
        return allowed;
    }

    public long getRetryAfterMillis() {
        return retryAfterMillis;
    }
}