package com.lgt.scheduler.worker.retry;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.lgt.scheduler.common.RedisKeys;
import com.lgt.scheduler.common.TraceIds;
import com.lgt.scheduler.task.domain.TaskStatus;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlTask;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.CrawlTaskMapper;
import com.lgt.scheduler.task.infrastructure.queue.TaskStreamProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 延迟任务泵：ZSET到期成员->数据库RETRY_WAIT转QUEUED->Stream。
 * 先改库再投递，保证消费端条件抢占时状态一定可执行。
 *
 * @author lgt
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
@SuppressWarnings({"unchecked", "PMD.AvoidCatchingGenericException"})
public class DelayTaskPump {

    private static final long PUMP_INTERVAL_MS = 1000L;
    private static final int PUMP_BATCH = 100;
    private static final int EXPECTED_UPDATE_ROWS = 1;

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<List> delayPopScript;
    private final CrawlTaskMapper crawlTaskMapper;
    private final TaskStreamProducer taskStreamProducer;

    @Scheduled(fixedDelay = PUMP_INTERVAL_MS)
    public void pump() {
        LocalDateTime now = LocalDateTime.now();
        List<String> dueIds = stringRedisTemplate.execute(delayPopScript,
                List.of(RedisKeys.DELAY_TASK_ZSET),
                String.valueOf(System.currentTimeMillis()), String.valueOf(PUMP_BATCH));
        if (dueIds == null || dueIds.isEmpty()) {
            return;
        }
        for (String rawTaskId : dueIds) {
            publishIfDue(rawTaskId, now);
        }
    }

    private void publishIfDue(String rawTaskId, LocalDateTime now) {
        long taskId;
        try {
            taskId = Long.parseLong(rawTaskId);
        } catch (NumberFormatException e) {
            log.warn("延迟队列成员非法，忽略: {}", rawTaskId);
            return;
        }
        int updated = crawlTaskMapper.update(null, new LambdaUpdateWrapper<CrawlTask>()
                .eq(CrawlTask::getId, taskId)
                .eq(CrawlTask::getStatus, TaskStatus.RETRY_WAIT.name())
                .le(CrawlTask::getNextRunAt, now)
                .set(CrawlTask::getStatus, TaskStatus.QUEUED.name()));
        if (updated != EXPECTED_UPDATE_ROWS) {
            // 已取消、已被恢复扫描处理，或库中时间尚未到期
            return;
        }
        try {
            taskStreamProducer.publishTask(taskId, TraceIds.next());
            log.info("延迟任务到点重新入队 taskId={}", taskId);
        } catch (Exception e) {
            log.error("延迟任务入队失败，等待滞留补偿 taskId={}", taskId, e);
        }
    }
}