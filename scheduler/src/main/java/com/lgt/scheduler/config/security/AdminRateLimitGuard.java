package com.lgt.scheduler.config.security;

import com.lgt.scheduler.common.RedisKeys;
import com.lgt.scheduler.limiter.domain.RateLimitDecision;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * 管理接口限流：按令牌哈希计数，复用域名限流的 Lua 滑动窗口。
 * Redis 异常时降级放行，限流只做保护，不能成为单点故障。
 *
 * @author lgt
 */
@Slf4j
@Component
public class AdminRateLimitGuard {

    private static final long WINDOW_MILLIS = 60_000L;
    private static final int ALLOWED_FLAG = 1;
    private static final int MIN_REPLY_SIZE = 2;
    private static final String SHA_256 = "SHA-256";

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<List> rateLimitScript;
    private final SecurityProperties securityProperties;

    public AdminRateLimitGuard(StringRedisTemplate stringRedisTemplate,
                               @Qualifier("rateLimitScript") RedisScript<List> rateLimitScript,
                               SecurityProperties securityProperties) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.rateLimitScript = rateLimitScript;
        this.securityProperties = securityProperties;
    }

    /**
     * 尝试获取一次配额。limit <= 0 表示关闭限流。
     */
    public RateLimitDecision tryAcquire(String token) {
        int limit = securityProperties.getAdminRateLimitPerMinute();
        if (limit <= 0 || token == null || token.isBlank()) {
            return RateLimitDecision.allow();
        }
        try {
            @SuppressWarnings("unchecked")
            List<Long> reply = (List<Long>) stringRedisTemplate.execute(rateLimitScript,
                    List.of(RedisKeys.adminRateLimitKey(sha256Hex(token))),
                    String.valueOf(System.currentTimeMillis()),
                    String.valueOf(WINDOW_MILLIS),
                    String.valueOf(limit),
                    UUID.randomUUID().toString());
            if (reply == null || reply.size() < MIN_REPLY_SIZE) {
                log.warn("管理限流脚本返回异常，按放行处理");
                return RateLimitDecision.allow();
            }
            return reply.get(0) == ALLOWED_FLAG
                    ? RateLimitDecision.allow()
                    : RateLimitDecision.reject(reply.get(1));
        } catch (RuntimeException e) {
            log.warn("管理限流降级，Redis 调用失败按放行处理", e);
            return RateLimitDecision.allow();
        }
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance(SHA_256);
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
