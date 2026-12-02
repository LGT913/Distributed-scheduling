package com.lgt.scheduler.messaging.outbox;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.lgt.scheduler.config.OutboxProperties;
import com.lgt.scheduler.messaging.config.RabbitTopologyConfig;
import com.lgt.scheduler.monitor.metrics.TaskMetrics;
import com.lgt.scheduler.task.infrastructure.persistence.entity.OutboxEvent;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.OutboxEventMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Outbox Relay：把 PENDING 事件发布到 MQ。
 * 多实例安全靠「PENDING -> SENDING 条件更新」抢占，同一事件同一时刻只有一个实例在发布。
 * 语义为至少一次：确认成功后、标记 SENT 前崩溃会产生重复消息，由消费端唯一键幂等兜底。
 *
 * @author lgt
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
@SuppressWarnings("PMD.AvoidCatchingGenericException")
public class OutboxRelay {

    private static final int EXPECTED_UPDATE_ROWS = 1;
    private static final int MAX_BACKOFF_SHIFT = 16;

    private final OutboxEventMapper outboxEventMapper;
    private final RabbitTemplate rabbitTemplate;
    private final OutboxProperties outboxProperties;
    private final TaskMetrics taskMetrics;

    @Scheduled(fixedDelayString = "${app.outbox.relay-interval-ms:1000}")
    public void relay() {
        reclaimStuckSending();
        publishPending();
    }

    /**
     * 回收卡在 SENDING 的事件：覆盖「已发布但标记 SENT 前进程崩溃」的场景。
     */
    private void reclaimStuckSending() {
        LocalDateTime deadline = LocalDateTime.now().minusSeconds(outboxProperties.getSendingTimeoutSeconds());
        int reclaimed = outboxEventMapper.update(null, new LambdaUpdateWrapper<OutboxEvent>()
                .eq(OutboxEvent::getStatus, OutboxStatus.SENDING.name())
                .lt(OutboxEvent::getUpdatedAt, deadline)
                .set(OutboxEvent::getStatus, OutboxStatus.PENDING.name()));
        if (reclaimed > 0) {
            log.warn("回收卡在 SENDING 的 Outbox 事件 {} 条", reclaimed);
        }
    }

    private void publishPending() {
        List<OutboxEvent> events = outboxEventMapper.selectList(new LambdaQueryWrapper<OutboxEvent>()
                .eq(OutboxEvent::getStatus, OutboxStatus.PENDING.name())
                .and(wrapper -> wrapper.isNull(OutboxEvent::getNextRetryAt)
                        .or().le(OutboxEvent::getNextRetryAt, LocalDateTime.now()))
                .orderByAsc(OutboxEvent::getId)
                .last("LIMIT " + outboxProperties.getBatchSize()));
        for (OutboxEvent event : events) {
            publishOne(event);
        }
    }

    private void publishOne(OutboxEvent event) {
        if (!markSending(event.getId())) {
            return;
        }
        try {
            send(event);
            markSent(event.getId());
            log.info("Outbox 事件发布成功 eventId={}, taskId={}", event.getId(), event.getAggregateId());
        } catch (Exception e) {
            handlePublishFailure(event, e);
        }
    }

    /**
     * 条件抢占：只有仍为 PENDING 才能改成 SENDING，多实例下保证单实例发布。
     */
    private boolean markSending(Long eventId) {
        int updated = outboxEventMapper.update(null, new LambdaUpdateWrapper<OutboxEvent>()
                .eq(OutboxEvent::getId, eventId)
                .eq(OutboxEvent::getStatus, OutboxStatus.PENDING.name())
                .set(OutboxEvent::getStatus, OutboxStatus.SENDING.name()));
        return updated == EXPECTED_UPDATE_ROWS;
    }

    private void markSent(Long eventId) {
        outboxEventMapper.update(null, new LambdaUpdateWrapper<OutboxEvent>()
                .eq(OutboxEvent::getId, eventId)
                .eq(OutboxEvent::getStatus, OutboxStatus.SENDING.name())
                .set(OutboxEvent::getStatus, OutboxStatus.SENT.name()));
    }

    /**
     * 同步等待 broker 确认，并检查 mandatory 回退结果：路由不到队列视为发布失败。
     */
    private void send(OutboxEvent event) {
        Message message = MessageBuilder.withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(String.valueOf(event.getId()))
                .setCorrelationId(String.valueOf(event.getAggregateId()))
                .build();
        CorrelationData correlation = new CorrelationData(String.valueOf(event.getId()));
        rabbitTemplate.send(RabbitTopologyConfig.RESULT_EXCHANGE,
                RabbitTopologyConfig.RESULT_ROUTING_KEY, message, correlation);
        try {
            CorrelationData.Confirm confirm = correlation.getFuture()
                    .get(outboxProperties.getConfirmTimeoutMs(), TimeUnit.MILLISECONDS);
            if (!confirm.isAck()) {
                throw new AmqpException("broker 未确认: " + confirm.getReason());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AmqpException("等待发布确认被中断", e);
        } catch (TimeoutException | ExecutionException e) {
            throw new AmqpException("等待发布确认失败", e);
        }
        if (correlation.getReturned() != null) {
            throw new AmqpException("消息无法路由: " + correlation.getReturned().getReplyText());
        }
    }

    /**
     * 发布失败：递增重试次数，按指数退避回 PENDING；达到上限置 FAILED 并保留行，等人工重放。
     */
    private void handlePublishFailure(OutboxEvent event, Exception cause) {
        int retryCount = (event.getRetryCount() == null ? 0 : event.getRetryCount()) + 1;
        boolean exhausted = retryCount >= outboxProperties.getMaxRetry();
        LocalDateTime nextRetryAt = exhausted
                ? null
                : LocalDateTime.now().plusSeconds(backoffSeconds(retryCount));
        outboxEventMapper.update(null, new LambdaUpdateWrapper<OutboxEvent>()
                .eq(OutboxEvent::getId, event.getId())
                .eq(OutboxEvent::getStatus, OutboxStatus.SENDING.name())
                .set(OutboxEvent::getRetryCount, retryCount)
                .set(OutboxEvent::getNextRetryAt, nextRetryAt)
                .set(OutboxEvent::getStatus,
                        exhausted ? OutboxStatus.FAILED.name() : OutboxStatus.PENDING.name()));
        log.error("Outbox 事件发布失败 eventId={}, taskId={}, retryCount={}, exhausted={}",
                event.getId(), event.getAggregateId(), retryCount, exhausted, cause);
        taskMetrics.outboxPublishFailed();
    }

    private long backoffSeconds(int retryCount) {
        int shift = Math.min(retryCount - 1, MAX_BACKOFF_SHIFT);
        long backoff = outboxProperties.getBaseBackoffSeconds() * (1L << shift);
        return Math.min(backoff, outboxProperties.getMaxBackoffSeconds());
    }
}