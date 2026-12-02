package com.lgt.scheduler.messaging.outbox;

/**
 * Outbox 发布状态：PENDING -> SENDING -> SENT；发布失败回 PENDING 并按退避重试，超过上限置 FAILED。
 *
 * @author lgt
 */
public enum OutboxStatus {

    /** 待发布 */
    PENDING,

    /** 已被某个 Relay 实例条件抢占，等待 broker 确认 */
    SENDING,

    /** broker 已确认 */
    SENT,

    /** 超过重试上限，保留记录等人工重放 */
    FAILED
}