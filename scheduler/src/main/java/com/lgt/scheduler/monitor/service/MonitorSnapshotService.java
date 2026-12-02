package com.lgt.scheduler.monitor.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.lgt.scheduler.common.RedisKeys;
import com.lgt.scheduler.config.CrawlThreadPoolExecutor;
import com.lgt.scheduler.config.RejectedTaskHandler;
import com.lgt.scheduler.config.WorkerProperties;
import com.lgt.scheduler.messaging.outbox.OutboxStatus;
import com.lgt.scheduler.monitor.metrics.TaskMetrics;
import com.lgt.scheduler.monitor.websocket.MonitorWebSocketHandler;
import com.lgt.scheduler.task.domain.TaskStatus;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlTask;
import com.lgt.scheduler.task.infrastructure.persistence.entity.OutboxEvent;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.CrawlTaskMapper;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.OutboxEventMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.PendingMessagesSummary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MonitorSnapshotService
 *
 * @author lgt
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MonitorSnapshotService {

    private static final String STATUS_COLUMN = "status";
    private static final String COUNT_ALIAS = "cnt";

    private final CrawlTaskMapper crawlTaskMapper;
    private final OutboxEventMapper outboxEventMapper;
    private final CrawlThreadPoolExecutor crawlExecutor;
    private final RejectedTaskHandler rejectedTaskHandler;
    private final StringRedisTemplate stringRedisTemplate;
    private final WorkerProperties workerProperties;
    private final TaskMetrics taskMetrics;
    private final MonitorWebSocketHandler monitorWebSocketHandler;

    public Map<String, Object> snapshot() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("timestamp", System.currentTimeMillis());
        data.put("instanceId", workerProperties.consumerName());
        data.put("connections", monitorWebSocketHandler.connectionCount());
        data.put("executor", executorStats());
        data.put("taskStatus", taskStatusCounts());
        data.put("streamPending", streamPending());
        data.put("outboxPending", outboxPending());
        data.put("rateLimited", taskMetrics.domainRateLimitedCount());
        return data;
    }
    private Map<String, Object> executorStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("corePoolSize", crawlExecutor.getCorePoolSize());
        stats.put("maxPoolSize", crawlExecutor.getMaximumPoolSize());
        stats.put("poolSize", crawlExecutor.getPoolSize());
        stats.put("activeCount", crawlExecutor.getActiveCount());
        stats.put("queueSize", crawlExecutor.getQueue().size());
        stats.put("rejectedCount", rejectedTaskHandler.getRejectedCount());
        return stats;
    }

    private Map<String, Long> taskStatusCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (TaskStatus status : TaskStatus.values()) {
            counts.put(status.name(), 0L);
        }
        List<Map<String, Object>> rows = crawlTaskMapper.selectMaps(new QueryWrapper<CrawlTask>()
                .select(STATUS_COLUMN, "COUNT(*) AS " + COUNT_ALIAS)
                .groupBy(STATUS_COLUMN));
        for (Map<String, Object> row : rows) {
            Object status = row.get(STATUS_COLUMN);
            Object count = row.get(COUNT_ALIAS);
            if (status != null && count instanceof Number) {
                counts.put(status.toString(), ((Number) count).longValue());
            }
        }
        return counts;
    }

    private Long streamPending() {
        try {
            PendingMessagesSummary summary = stringRedisTemplate.opsForStream()
                    .pending(RedisKeys.TASK_STREAM, RedisKeys.TASK_CONSUMER_GROUP);
            return summary == null ? 0L : summary.getTotalPendingMessages();
        } catch (Exception e) {
            log.warn("读取 Stream Pending 失败", e);
            return null;
        }
    }

    private Long outboxPending() {
        try {
            return outboxEventMapper.selectCount(new LambdaQueryWrapper<OutboxEvent>()
                    .in(OutboxEvent::getStatus, OutboxStatus.PENDING.name(), OutboxStatus.SENDING.name()));
        } catch (Exception e) {
            log.warn("读取 Outbox 积压失败", e);
            return null;
        }
    }
}