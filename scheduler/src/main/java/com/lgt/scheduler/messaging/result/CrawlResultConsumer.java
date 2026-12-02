package com.lgt.scheduler.messaging.result;

import com.lgt.scheduler.common.TraceIds;
import com.lgt.scheduler.messaging.config.RabbitTopologyConfig;
import com.lgt.scheduler.messaging.event.CrawlResultReadyEvent;
import com.lgt.scheduler.monitor.metrics.TaskMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 结果事件消费者：AUTO ACK 模式。
 * <p>方法正常返回即 ACK（事务已在 save 内提交）；抛异常则由容器重试，
 * 重试耗尽后因 default-requeue-rejected=false 被拒绝且不重投，进入死信队列。
 * ACK 前崩溃由消息重投 + 唯一键幂等兜底。
 *
 * @author lgt
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class CrawlResultConsumer {

    private final TaskMetrics taskMetrics;
    private final CrawlResultPersistence crawlResultPersistence;

    @RabbitListener(queues = RabbitTopologyConfig.RESULT_QUEUE)
    public void onMessage(CrawlResultReadyEvent event) {
        if (event == null || event.taskId() == null) {
            throw new AmqpRejectAndDontRequeueException("结果事件缺少 taskId，直接拒绝");
        }
        if (event.traceId() != null) {
            MDC.put(TraceIds.MDC_TRACE_ID, event.traceId());
        }
        try {
            try {
                crawlResultPersistence.save(event);
            } catch (RuntimeException e) {
                taskMetrics.resultConsumeFailed();
                throw e;
            }
            log.info("结果落库成功 taskId={}, httpStatus={}", event.taskId(), event.httpStatus());
        } finally {
            MDC.remove(TraceIds.MDC_TRACE_ID);
        }
    }
}