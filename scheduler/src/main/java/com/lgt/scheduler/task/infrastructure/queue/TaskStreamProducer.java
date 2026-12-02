package com.lgt.scheduler.task.infrastructure.queue;

import com.lgt.scheduler.common.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 任务入队与消费组初始化，Stream 键与组名统一取自 RedisKeys。
 *
 * @author lgt
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TaskStreamProducer {

    /** Stream 字段名，生产端与消费端共用 */
    public static final String FIELD_TASK_ID = "taskId";
    public static final String FIELD_TRACE_ID = "traceId";

    private static final int BODY_CAPACITY = 4;
    private static final String ERROR_BUSYGROUP = "BUSYGROUP";

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 创建消费组；组已存在时 Redis 返回 BUSYGROUP，视为成功。
     */
    public void ensureGroup(String group) {
        try {
            stringRedisTemplate.opsForStream()
                    .createGroup(RedisKeys.TASK_STREAM, ReadOffset.from("0"), group);
            log.info("创建消费者组成功: {}", group);
        } catch (RedisSystemException e) {
            if (isBusyGroup(e)) {
                log.debug("消费者组已存在: {}", group);
            } else {
                throw e;
            }
        }
    }

    /**
     * BUSYGROUP 只出现在底层 Lettuce 异常的 cause 链中，不能只看最外层 message。
     */
    private boolean isBusyGroup(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.contains(ERROR_BUSYGROUP)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    public RecordId publishTask(Long taskId, String traceId) {
        Map<String, Object> body = new HashMap<>(BODY_CAPACITY);
        body.put(FIELD_TASK_ID, String.valueOf(taskId));
        body.put(FIELD_TRACE_ID, traceId);
        RecordId recordId = stringRedisTemplate.opsForStream()
                .add(StreamRecords.mapBacked(body).withStreamKey(RedisKeys.TASK_STREAM));
        log.debug("任务入队 taskId={}, traceId={}, recordId={}", taskId, traceId, recordId);
        return recordId;
    }
}