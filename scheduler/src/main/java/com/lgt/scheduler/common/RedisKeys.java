package com.lgt.scheduler.common;

/**
 * Redis 键统一入口，禁止业务代码拼写魔法键。
 *
 * @author lgt
 */
public final class RedisKeys {

    public static final String TASK_STREAM = "crawler:stream:task";
    public static final String TASK_CONSUMER_GROUP = "crawler-workers";
    public static final String URL_BLOOM = "crawler:bloom:url";
    public static final String DELAY_TASK_ZSET = "crawler:delay:task";
    public static final String RECOVER_LOCK = "crawler:lock:recover";
    private static final String DOMAIN_LIMIT_PREFIX = "crawler:limit:domain:";
    private static final String WS_TICKET_PREFIX = "crawler:ws:ticket:";
    private static final String ADMIN_RATE_LIMIT_PREFIX = "crawler:limit:admin:";

    /** 域名限流键前缀，只允许通过 domainLimitKey 访问 */
    private RedisKeys() {
    }

    /**
     * 域名限流键。domain 必须是规范化后的域名（crawl_task.domain），
     * 禁止传原始 URL、带端口或路径的字符串，否则键空间会被无意义放大。
     */
    public static String domainLimitKey(String domain) {
        return DOMAIN_LIMIT_PREFIX + domain;
    }

    /**
     * WebSocket 一次性票据键。ticketHash 必须是 SHA-256 十六进制，
     * 禁止把原始 ticket 直接拼进 Redis key。
     */
    public static String wsTicketKey(String ticketHash) {
        return WS_TICKET_PREFIX + ticketHash;
    }

    public static String adminRateLimitKey(String tokenHash) {
        return ADMIN_RATE_LIMIT_PREFIX + tokenHash;
    }
}