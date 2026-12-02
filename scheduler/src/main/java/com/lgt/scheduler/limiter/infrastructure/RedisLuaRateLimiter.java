package com.lgt.scheduler.limiter.infrastructure;

import com.lgt.scheduler.common.RedisKeys;
import com.lgt.scheduler.config.LimiterProperties;
import com.lgt.scheduler.limiter.domain.DomainRateLimiter;
import com.lgt.scheduler.limiter.domain.RateLimitDecision;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.UUID;

/**
 * 基于 Redis ZSET 滑动窗口的域名限流器。
 * Redis 异常时降级放行：限流只做保护，不允许成为主链路的单点故障。
 *
 * @author lgt
 */
@Slf4j
@Component
public class RedisLuaRateLimiter implements DomainRateLimiter {

    /** DNS 域名最大长度，超长视为脏数据，不参与限流 */
    private static final int MAX_DOMAIN_LENGTH = 253;

    private static final long MILLIS_PER_SECOND = 1000L;
    private static final int ALLOWED_FLAG = 1;

    /** Lua 返回 {是否放行, 建议等待毫秒} 两个元素，长度不足说明脚本行为异常 */
    private static final int MIN_REPLY_SIZE = 2;

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<List> rateLimitScript;
    private final LimiterProperties limiterProperties;

    public RedisLuaRateLimiter(StringRedisTemplate stringRedisTemplate,
                               @Qualifier("rateLimitScript") RedisScript<List> rateLimitScript,
                               LimiterProperties limiterProperties) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.rateLimitScript = rateLimitScript;
        this.limiterProperties = limiterProperties;
    }

    @Override
    public RateLimitDecision tryAcquire(String domain) {
        if (!limiterProperties.isEnabled()) {
            return RateLimitDecision.allow();
        }
        if (!StringUtils.hasText(domain) || domain.length() > MAX_DOMAIN_LENGTH) {
            log.warn("限流跳过，域名非法 domain={}", domain);
            return RateLimitDecision.allow();
        }
        long now = System.currentTimeMillis();
        long windowMillis = limiterProperties.getWindowSeconds() * MILLIS_PER_SECOND;
        try {
            @SuppressWarnings("unchecked")
            List<Long> reply = (List<Long>) stringRedisTemplate.execute(rateLimitScript,
                    List.of(RedisKeys.domainLimitKey(domain)),
                    String.valueOf(now),
                    String.valueOf(windowMillis),
                    String.valueOf(limiterProperties.getDefaultPermitsPerSecond()),
                    UUID.randomUUID().toString());
            if (reply == null || reply.size() < MIN_REPLY_SIZE) {
                log.warn("限流脚本返回异常，按放行处理 domain={} reply={}", domain, reply);
                return RateLimitDecision.allow();
            }
            return reply.get(0) == ALLOWED_FLAG
                    ? RateLimitDecision.allow()
                    : RateLimitDecision.reject(reply.get(1));
        } catch (RuntimeException ex) {
            log.warn("限流降级，Redis 调用失败按放行处理 domain={}", domain, ex);
            return RateLimitDecision.allow();
        }
    }
}