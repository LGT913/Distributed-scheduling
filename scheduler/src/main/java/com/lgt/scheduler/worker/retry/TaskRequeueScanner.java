package com.lgt.scheduler.worker.retry;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lgt.scheduler.common.TraceIds;
import com.lgt.scheduler.task.domain.TaskStatus;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlTask;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.CrawlTaskMapper;
import com.lgt.scheduler.task.infrastructure.queue.DelayQueueProducer;
import com.lgt.scheduler.task.infrastructure.queue.TaskStreamProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 滞留任务补偿：
 * 1) QUEUED 过久（入队失败）重新投递 Stream；
 * 2) 已到期但 ZSET 缺失的 RETRY_WAIT 重新写入延迟队列。
 * 重复投递由状态条件抢占兜底，不会重复执行。
 *
 * @author lgt
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
@SuppressWarnings("PMD.AvoidCatchingGenericException")
public class TaskRequeueScanner {

    private static final int SCAN_LIMIT = 50;
    private static final long QUEUED_STUCK_SECONDS = 60L;
    private static final String SQL_LIMIT_PREFIX = "LIMIT ";

    private final CrawlTaskMapper crawlTaskMapper;
    private final TaskStreamProducer taskStreamProducer;
    private final DelayQueueProducer delayQueueProducer;

    @Scheduled(fixedDelayString = "#{${app.worker.recover-scan-interval:30} * 1000}")
    public void requeue() {
        republishStuckQueued();
        rearmRetryWait();
    }

    private void republishStuckQueued() {
        LocalDateTime threshold = LocalDateTime.now().minusSeconds(QUEUED_STUCK_SECONDS);
        List<CrawlTask> stuck = crawlTaskMapper.selectList(new LambdaQueryWrapper<CrawlTask>()
                .eq(CrawlTask::getStatus, TaskStatus.QUEUED.name())
                .lt(CrawlTask::getCreatedAt, threshold)
                .last(SQL_LIMIT_PREFIX + SCAN_LIMIT));
        for (CrawlTask task : stuck) {
            try {
                taskStreamProducer.publishTask(task.getId(), TraceIds.next());
                log.info("滞留 QUEUED 任务补偿入队 taskId={}", task.getId());
            } catch (Exception e) {
                log.error("滞留任务补偿入队失败 taskId={}", task.getId(), e);
            }
        }
    }

    private void rearmRetryWait() {
        List<CrawlTask> due = crawlTaskMapper.selectList(new LambdaQueryWrapper<CrawlTask>()
                .eq(CrawlTask::getStatus, TaskStatus.RETRY_WAIT.name())
                .le(CrawlTask::getNextRunAt, LocalDateTime.now())
                .last(SQL_LIMIT_PREFIX + SCAN_LIMIT));
        for (CrawlTask task : due) {
            delayQueueProducer.schedule(task.getId(), task.getNextRunAt());
        }
    }
}