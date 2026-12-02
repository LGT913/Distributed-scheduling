package com.lgt.scheduler.worker.consumer;

import com.lgt.scheduler.common.RedisKeys;
import com.lgt.scheduler.config.WorkerProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Pending 消息认领：扫描空闲超过阈值的消息并用 XCLAIM 认领后重新派发。
 * Spring Data Redis 3.2 未暴露 XAUTOCLAIM，此处用 XPENDING + XCLAIM 实现等价语义。
 * 阈值必须大于单次抓取最长耗时，避免抢占正常执行中的消息。
 *
 * @author lgt
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
@SuppressWarnings("PMD.AvoidCatchingGenericException")
public class StreamPendingReclaimer {

    private static final long PENDING_SCAN_COUNT = 200L;

    private final StringRedisTemplate stringRedisTemplate;
    private final WorkerProperties workerProperties;
    private final TaskStreamConsumer taskStreamConsumer;

    @Scheduled(fixedDelayString = "#{${app.worker.recover-scan-interval:30} * 1000}")
    public void reclaim() {
        try {
            List<RecordId> staleIds = findStaleRecordIds();
            if (staleIds.isEmpty()) {
                return;
            }
            List<MapRecord<String, Object, Object>> claimed = claim(staleIds);
            int dispatched = 0;
            for (MapRecord<String, Object, Object> record : claimed) {
                if (!taskStreamConsumer.dispatch(record)) {
                    break;
                }
                dispatched++;
            }
            if (dispatched > 0) {
                log.info("认领并重新派发 Pending 消息 {} 条", dispatched);
            }
        } catch (Exception e) {
            log.warn("Pending 消息认领失败，下一轮重试: {}", e.getMessage(), e);
        }
    }

    private List<RecordId> findStaleRecordIds() {
        StreamOperations<String, Object, Object> streamOps = stringRedisTemplate.opsForStream();
        PendingMessages pending = streamOps.pending(RedisKeys.TASK_STREAM,
                RedisKeys.TASK_CONSUMER_GROUP, Range.unbounded(), PENDING_SCAN_COUNT);
        List<RecordId> staleIds = new ArrayList<>();
        if (pending == null) {
            return staleIds;
        }
        for (PendingMessage message : pending) {
            if (message.getElapsedTimeSinceLastDelivery().toMillis() >= workerProperties.getClaimIdleMillis()) {
                staleIds.add(message.getId());
                if (staleIds.size() >= workerProperties.getBatchSize()) {
                    break;
                }
            }
        }
        return staleIds;
    }

    private List<MapRecord<String, Object, Object>> claim(List<RecordId> staleIds) {
        return stringRedisTemplate.opsForStream().claim(RedisKeys.TASK_STREAM,
                RedisKeys.TASK_CONSUMER_GROUP,
                workerProperties.consumerName(),
                Duration.ofMillis(workerProperties.getClaimIdleMillis()),
                staleIds.toArray(new RecordId[0]));
    }
}
