package com.lgt.scheduler.messaging.event;

import java.time.LocalDateTime;

/**
 * 结果就绪事件载荷，由 Worker 写入 Outbox，T5 消费后落 crawl_result。
 *
 * @author lgt
 */
public record CrawlResultReadyEvent(
        Long taskId,
        String traceId,
        String url,
        String title,
        String contentText,
        Integer httpStatus,
        String contentType,
        Integer durationMs,
        LocalDateTime fetchedAt) {

    /** 载荷超限时丢弃正文的副本，元信息保持完整，便于定位与人工补偿 */
    public CrawlResultReadyEvent withoutContent() {
        return new CrawlResultReadyEvent(taskId, traceId, url, title, null,
                httpStatus, contentType, durationMs, fetchedAt);
    }
}