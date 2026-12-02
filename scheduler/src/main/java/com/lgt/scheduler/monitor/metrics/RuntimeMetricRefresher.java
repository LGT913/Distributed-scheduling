package com.lgt.scheduler.monitor.metrics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lgt.scheduler.common.RedisKeys;
import com.lgt.scheduler.messaging.outbox.OutboxStatus;
import com.lgt.scheduler.task.infrastructure.persistence.entity.OutboxEvent;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.OutboxEventMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.PendingMessagesSummary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 运行态积压指标：不在抓取时实时查询，改为定时采样写入 Gauge。
 * 否则每次 Prometheus 抓取都会打一次 Redis 和一次全表 COUNT，监控本身变成压力源。
 *
 * @author lgt
 */
@Slf4j
@Component
@Profile("!test")
public class RuntimeMetricRefresher {

    private static final long REFRESH_INTERVAL_MS = 15000L;

    private final StringRedisTemplate stringRedisTemplate;
    private final OutboxEventMapper outboxEventMapper;
    private final AtomicLong streamPending = new AtomicLong();
    private final AtomicLong outboxPending = new AtomicLong();

    public RuntimeMetricRefresher(StringRedisTemplate stringRedisTemplate,
                                  OutboxEventMapper outboxEventMapper,
                                  MeterRegistry registry) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.outboxEventMapper = outboxEventMapper;
        Gauge.builder("stream.pending.count", streamPending, AtomicLong::doubleValue)
                .description("任务 Stream 中未确认的消息数").register(registry);
        Gauge.builder("outbox.pending.count", outboxPending, AtomicLong::doubleValue)
                .description("待发布与发布中的 Outbox 事件数").register(registry);
    }

    @Scheduled(fixedDelay = REFRESH_INTERVAL_MS)
    public void refresh() {
        try {
            PendingMessagesSummary summary = stringRedisTemplate.opsForStream()
                    .pending(RedisKeys.TASK_STREAM, RedisKeys.TASK_CONSUMER_GROUP);
            streamPending.set(summary == null ? 0L : summary.getTotalPendingMessages());
            Long pending = outboxEventMapper.selectCount(new LambdaQueryWrapper<OutboxEvent>()
                    .in(OutboxEvent::getStatus, OutboxStatus.PENDING.name(), OutboxStatus.SENDING.name()));
            outboxPending.set(pending == null ? 0L : pending);
        } catch (Exception e) {
            // 依赖抖动时保留上一次采样值，不让监控链路影响主链路
            log.warn("刷新运行态指标失败，保留上次采样值", e);
        }
    }
}