package com.lgt.scheduler.monitor.dto;

/**
 * WebSocket 一次性票据响应。
 *
 * @author lgt
 * @param ticket 一次性票据
 * @param expiresInSeconds 有效期秒数
 */
public record WsTicketResponse(String ticket, long expiresInSeconds) {
}
