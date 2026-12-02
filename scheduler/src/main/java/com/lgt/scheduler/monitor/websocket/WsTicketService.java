package com.lgt.scheduler.monitor.websocket;

import com.lgt.scheduler.common.RedisKeys;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;

/**
 * WebSocket 一次性票据：30 秒有效，握手时删除，单次使用。
 *
 * @author lgt
 */
@Service
@RequiredArgsConstructor
public class WsTicketService {

    public static final long TICKET_TTL_SECONDS = 30;

    private static final int TICKET_BYTES = 32;
    private static final Duration TICKET_TTL = Duration.ofSeconds(TICKET_TTL_SECONDS);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 生成一次性票据并写入 Redis，返回给已认证管理员。
     */
    public String issue() {
        byte[] bytes = new byte[TICKET_BYTES];
        RANDOM.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        stringRedisTemplate.opsForValue()
                .set(RedisKeys.wsTicketKey(sha256(ticket)), "1", TICKET_TTL);
        return ticket;
    }

    /**
     * 消费票据。删除成功表示票据有效且未被使用过。
     */
    public boolean consume(String ticket) {
        if (!StringUtils.hasText(ticket)) {
            return false;
        }
        return Boolean.TRUE.equals(
                stringRedisTemplate.delete(RedisKeys.wsTicketKey(sha256(ticket))));
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
