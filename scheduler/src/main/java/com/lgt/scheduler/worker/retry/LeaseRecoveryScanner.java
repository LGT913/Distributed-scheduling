package com.lgt.scheduler.worker.retry;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.lgt.scheduler.config.RetryProperties;
import com.lgt.scheduler.task.domain.TaskStatus;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlTask;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.CrawlTaskMapper;
import com.lgt.scheduler.task.infrastructure.queue.DelayQueueProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 租约过期恢复：RUNNING 且租约超时的任务改回 RETRY_WAIT 或 FAILED。
 * 多个实例同时扫描安全，条件更新只会有一个成功。
 *
 * @author lgt
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class LeaseRecoveryScanner {

    private static final int SCAN_LIMIT = 50;
    private static final int EXPECTED_UPDATE_ROWS = 1;
    private static final String SQL_LIMIT_PREFIX = "LIMIT ";
    private static final String ERROR_LEASE_EXPIRED = "LEASE_EXPIRED: 租约到期未完成";

    private final CrawlTaskMapper crawlTaskMapper;
    private final RetryPolicy retryPolicy;
    private final RetryProperties retryProperties;
    private final DelayQueueProducer delayQueueProducer;

    @Scheduled(fixedDelayString = "#{${app.worker.recover-scan-interval:30} * 1000}")
    public void recover() {
        LocalDateTime now = LocalDateTime.now();
        List<CrawlTask> expired = crawlTaskMapper.selectList(new LambdaQueryWrapper<CrawlTask>()
                .eq(CrawlTask::getStatus, TaskStatus.RUNNING.name())
                .lt(CrawlTask::getLeaseUntil, now)
                .last(SQL_LIMIT_PREFIX + SCAN_LIMIT));
        for (CrawlTask task : expired) {
            recoverOne(task, now);
        }
    }

    private void recoverOne(CrawlTask task, LocalDateTime now) {
        int nextAttempt = (task.getAttemptCount() == null ? 0 : task.getAttemptCount()) + 1;
        int maxAttempts = task.getMaxAttempts() == null
                ? retryProperties.getMaxAttempts() : task.getMaxAttempts();
        boolean exhausted = nextAttempt >= maxAttempts;
        LocalDateTime nextRunAt = exhausted
                ? null : now.plusSeconds(retryPolicy.delaySeconds(nextAttempt));

        LambdaUpdateWrapper<CrawlTask> update = new LambdaUpdateWrapper<CrawlTask>()
                .eq(CrawlTask::getId, task.getId())
                .eq(CrawlTask::getStatus, TaskStatus.RUNNING.name())
                .lt(CrawlTask::getLeaseUntil, now)
                .set(CrawlTask::getAttemptCount, nextAttempt)
                .set(CrawlTask::getWorkerId, null)
                .set(CrawlTask::getLeaseUntil, null)
                .set(CrawlTask::getNextRunAt, nextRunAt)
                .set(CrawlTask::getLastError, ERROR_LEASE_EXPIRED)
                .set(CrawlTask::getStatus,
                        exhausted ? TaskStatus.FAILED.name() : TaskStatus.RETRY_WAIT.name());

        int updated = crawlTaskMapper.update(null, update);
        if (updated != EXPECTED_UPDATE_ROWS) {
            return;
        }
        if (exhausted) {
            log.error("租约过期且重试耗尽 taskId={}", task.getId());
        } else {
            delayQueueProducer.schedule(task.getId(), nextRunAt);
            log.warn("租约过期任务重新排队 taskId={}, attempt={}", task.getId(), nextAttempt);
        }
    }
}