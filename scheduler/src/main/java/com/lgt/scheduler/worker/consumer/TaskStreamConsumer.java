package com.lgt.scheduler.worker.consumer;

import com.lgt.scheduler.common.RedisKeys;
import com.lgt.scheduler.config.CrawlThreadPoolExecutor;
import com.lgt.scheduler.config.WorkerProperties;
import com.lgt.scheduler.task.infrastructure.queue.TaskStreamProducer;
import com.lgt.scheduler.worker.execution.CrawlTaskExecutor;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

/**
 * Redis Streams 消费者：
 * 1) 调度线程只做「读一批 + 派发」，不做网络 IO；
 * 2) 抛给业务线程池执行，执行完成（无论成功失败）才 ACK；
 * 3) 线程池拒绝时不 ACK 并停止本轮拉取，形成背压，消息保留在 Pending。
 *
 * @author lgt
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
@SuppressWarnings("PMD.AvoidCatchingGenericException")
public class TaskStreamConsumer {

    private static final Duration READ_BLOCK = Duration.ofMillis(1000);
    private static final String MDC_TRACE_ID = "traceId";

    private final StringRedisTemplate stringRedisTemplate;
    private final TaskStreamProducer taskStreamProducer;
    private final CrawlTaskExecutor crawlTaskExecutor;
    private final WorkerProperties workerProperties;
    private final CrawlThreadPoolExecutor crawlExecutor;

    private volatile boolean groupReady;
    private String consumerName;

    @PostConstruct
    void init() {
        this.consumerName = workerProperties.consumerName();
        tryEnsureGroup();
        log.info("Stream 消费者启动: stream={}, group={}, consumer={}",
                RedisKeys.TASK_STREAM, RedisKeys.TASK_CONSUMER_GROUP, consumerName);
    }

    @Scheduled(fixedDelayString = "${app.worker.poll-interval-ms:500}")
    public void poll() {
        if (!groupReady && !tryEnsureGroup()) {
            return;
        }
        if (crawlExecutor.isShutdown()) {
            return;
        }

        List<MapRecord<String, Object, Object>> records;
        try {
            StreamOperations<String, Object, Object> streamOps = stringRedisTemplate.opsForStream();
            records = streamOps.read(
                    Consumer.from(RedisKeys.TASK_CONSUMER_GROUP, consumerName),
                    StreamReadOptions.empty()
                            .count(workerProperties.getBatchSize())
                            .block(READ_BLOCK),
                    StreamOffset.create(RedisKeys.TASK_STREAM, ReadOffset.lastConsumed()));
        } catch (Exception e) {
            log.warn("读取 Stream 失败，下一轮重试: {}", e.getMessage());
            return;
        }

        if (records == null || records.isEmpty()) {
            return;
        }
        for (MapRecord<String, Object, Object> record : records) {
            if (!dispatch(record)) {
                // 背压：本批剩余消息不 ACK，留在 Pending
                break;
            }
        }
    }

    /**
     * @return false 表示线程池饱和，调用方应停止本轮拉取
     */
    boolean dispatch(MapRecord<String, ? extends Object, Object> record) {
        Object rawTaskId = record.getValue().get(TaskStreamProducer.FIELD_TASK_ID);
        if (rawTaskId == null) {
            log.warn("消息缺少 taskId，直接 ACK: recordId={}", record.getId());
            ack(record.getId());
            return true;
        }

        Long taskId;
        try {
            taskId = Long.valueOf(String.valueOf(rawTaskId));
        } catch (NumberFormatException e) {
            log.warn("taskId 非法[{}]，直接 ACK: recordId={}", rawTaskId, record.getId());
            ack(record.getId());
            return true;
        }

        Object rawTraceId = record.getValue().get(TaskStreamProducer.FIELD_TRACE_ID);
        String traceId = rawTraceId == null || String.valueOf(rawTraceId).isBlank()
                ? record.getId().getValue()
                : String.valueOf(rawTraceId);

        try {
            crawlExecutor.execute(() -> runTask(taskId, record.getId(), traceId));
            return true;
        } catch (RejectedExecutionException e) {
            log.warn("线程池饱和，暂停拉取: taskId={}, traceId={}, recordId={}",
                    taskId, traceId, record.getId());
            return false;
        }
    }

    private void runTask(Long taskId, RecordId recordId, String traceId) {
        // MDC 必须在池线程内设置，ThreadPoolExecutor 不继承调度线程的 MDC
        MDC.put(MDC_TRACE_ID, traceId);
        try {
            crawlTaskExecutor.execute(taskId);
        } catch (Exception e) {
            log.error("任务执行出现未捕获异常 taskId={}", taskId, e);
        } finally {
            // 业务结果已落库（SUCCESS / RETRY_WAIT / FAILED），无论成败都 ACK，避免无限重投
            ack(recordId);
            MDC.remove(MDC_TRACE_ID);
        }
    }

    private void ack(RecordId recordId) {
        try {
            stringRedisTemplate.opsForStream()
                    .acknowledge(RedisKeys.TASK_STREAM, RedisKeys.TASK_CONSUMER_GROUP, recordId);
        } catch (Exception e) {
            log.warn("ACK 失败 recordId={}: {}", recordId, e.getMessage());
        }
    }

    private boolean tryEnsureGroup() {
        try {
            taskStreamProducer.ensureGroup(RedisKeys.TASK_CONSUMER_GROUP);
            groupReady = true;
        } catch (Exception e) {
            log.warn("消费者组初始化失败，后续轮询重试: {}", e.getMessage());
            groupReady = false;
        }
        return groupReady;
    }
}