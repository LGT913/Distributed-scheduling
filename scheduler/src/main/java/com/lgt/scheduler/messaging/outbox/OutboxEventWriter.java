package com.lgt.scheduler.messaging.outbox;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lgt.scheduler.common.TraceIds;
import com.lgt.scheduler.crawler.CrawledPage;
import com.lgt.scheduler.messaging.event.CrawlResultReadyEvent;
import com.lgt.scheduler.task.domain.TaskStatus;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlTask;
import com.lgt.scheduler.task.infrastructure.persistence.entity.OutboxEvent;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.CrawlTaskMapper;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.OutboxEventMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

/**
 * Outbox 写入端：任务终态与事件记录必须同事务提交，避免「状态已成功但消息丢失」。
 * 必须是独立 Bean，执行器自调用 @Transactional 不经过代理，事务不会生效。
 *
 * @author lgt
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxEventWriter {

    /** 单条事件载荷上限，超过则丢弃正文只发元信息，避免大消息压垮 MQ */
    private static final int MAX_PAYLOAD_BYTES = 128 * 1024;
    private static final int EXPECTED_UPDATE_ROWS = 1;
    private static final int INITIAL_RETRY_COUNT = 0;
    private static final String EVENT_TYPE_CRAWL_RESULT_READY = "CRAWL_RESULT_READY";

    private final CrawlTaskMapper crawlTaskMapper;
    private final OutboxEventMapper outboxEventMapper;
    private final ObjectMapper objectMapper;

    /**
     * RUNNING -> SUCCESS 并写入结果事件，二者同事务。
     *
     * @return false 表示状态已被并发修改（如取消），本次未写任何数据
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean saveSuccess(CrawlTask task, CrawledPage page, int durationMs) {
        int updated = crawlTaskMapper.update(null, new LambdaUpdateWrapper<CrawlTask>()
                .eq(CrawlTask::getId, task.getId())
                .eq(CrawlTask::getStatus, TaskStatus.RUNNING.name())
                .set(CrawlTask::getStatus, TaskStatus.SUCCESS.name())
                .set(CrawlTask::getWorkerId, null)
                .set(CrawlTask::getLeaseUntil, null)
                .set(CrawlTask::getNextRunAt, null)
                .set(CrawlTask::getLastError, null));
        if (updated != EXPECTED_UPDATE_ROWS) {
            log.info("任务状态已变化，放弃写入结果事件 taskId={}", task.getId());
            return false;
        }

        OutboxEvent event = new OutboxEvent();
        event.setAggregateId(task.getId());
        event.setEventType(EVENT_TYPE_CRAWL_RESULT_READY);
        event.setPayload(toPayload(buildEvent(task, page, durationMs)));
        event.setStatus(OutboxStatus.PENDING.name());
        event.setRetryCount(INITIAL_RETRY_COUNT);
        try {
            outboxEventMapper.insert(event);
        } catch (DuplicateKeyException e) {
            // uk_aggregate_event 兜底：同一任务同一事件只保留一条，重复成功不视为失败
            log.warn("结果事件已存在，幂等跳过 taskId={}", task.getId());
        }
        return true;
    }

    private CrawlResultReadyEvent buildEvent(CrawlTask task, CrawledPage page, int durationMs) {
        return new CrawlResultReadyEvent(task.getId(),
                MDC.get(TraceIds.MDC_TRACE_ID),
                task.getCanonicalUrl(),
                page.title(),
                page.text(),
                page.httpStatus(),
                page.contentType(),
                durationMs,
                LocalDateTime.now());
    }

    private String toPayload(CrawlResultReadyEvent event) {
        String payload = writeJson(event);
        int bytes = payload.getBytes(StandardCharsets.UTF_8).length;
        if (bytes <= MAX_PAYLOAD_BYTES) {
            return payload;
        }
        log.warn("结果事件载荷超限，丢弃正文 taskId={}, bytes={}", event.taskId(), bytes);
        return writeJson(event.withoutContent());
    }

    private String writeJson(CrawlResultReadyEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("结果事件序列化失败 taskId=" + event.taskId(), e);
        }
    }
}