package com.lgt.scheduler.worker.execution;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.lgt.scheduler.common.SensitiveUrlMasker;
import com.lgt.scheduler.config.WorkerProperties;
import com.lgt.scheduler.crawler.CrawlException;
import com.lgt.scheduler.crawler.CrawledPage;
import com.lgt.scheduler.crawler.client.JsoupCrawler;
import com.lgt.scheduler.limiter.domain.DomainRateLimiter;
import com.lgt.scheduler.limiter.domain.RateLimitDecision;
import com.lgt.scheduler.messaging.outbox.OutboxEventWriter;
import com.lgt.scheduler.monitor.metrics.TaskMetrics;
import com.lgt.scheduler.task.domain.TaskStatus;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlTask;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.CrawlTaskMapper;
import com.lgt.scheduler.task.infrastructure.queue.DelayQueueProducer;
import com.lgt.scheduler.worker.retry.RetryPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 单任务执行器：条件更新抢占（QUEUED -> RUNNING）→ 域名限流 → 抓取 → 写结果 → 终态迁移。
 * 不加事务：抓取是网络 IO，不能长时间占用数据库连接；状态更新本身是单条原子 SQL。
 *
 * @author lgt
 */
@Slf4j
@Component
@RequiredArgsConstructor
@SuppressWarnings("PMD.AvoidCatchingGenericException")
public class CrawlTaskExecutor {

    private static final int DEFAULT_MAX_ATTEMPTS = 3;
    private static final int MAX_ERROR_LENGTH = 500;
    private static final int EXPECTED_UPDATE_ROWS = 1;

    /** 限流失败归因前缀，写入 crawl_task.last_error，便于按原因统计 */
    private static final String RATE_LIMITED_ERROR_TYPE = "RATE_LIMITED";

    /** 超过该等待时长不再免费重排，转为一次可重试失败，由指数退避与 maxAttempts 收口 */
    private static final long MAX_FREE_RETRY_AFTER_MILLIS = 30_000L;

    /** 限流重排抖动上限，打散同一时刻到期的任务，避免二次惊群 */
    private static final long RATE_LIMIT_JITTER_MILLIS = 500L;

    private final CrawlTaskMapper crawlTaskMapper;
    private final OutboxEventWriter outboxEventWriter;
    private final JsoupCrawler jsoupCrawler;
    private final WorkerProperties workerProperties;
    private final RetryPolicy retryPolicy;
    private final DelayQueueProducer delayQueueProducer;
    private final DomainRateLimiter domainRateLimiter;
    private final TaskMetrics taskMetrics;

    public void execute(Long taskId) {
        CrawlTask task = crawlTaskMapper.selectById(taskId);
        if (task == null) {
            log.warn("任务不存在，跳过 taskId={}", taskId);
            return;
        }
        if (!claim(taskId, task.getStatus())) {
            log.info("抢占失败（已执行/已取消/重复投递），跳过 taskId={}, status={}", taskId, task.getStatus());
            return;
        }

        if (!acquireDomainPermit(task)) {
            return;
        }

        long start = System.currentTimeMillis();
        try {
            CrawledPage page = jsoupCrawler.fetch(task.getCanonicalUrl());
            int durationMs = (int) (System.currentTimeMillis() - start);
            if (!outboxEventWriter.saveSuccess(task, page, durationMs)) {
                log.info("任务状态已变化，跳过结果事件 taskId={}", taskId);
                return;
            }
            taskMetrics.taskSuccess(durationMs);
            log.info("抓取成功，结果事件已写入 taskId={}, url={}, httpStatus={}, duration={}ms",
                    taskId, SensitiveUrlMasker.mask(task.getCanonicalUrl()), page.httpStatus(), durationMs);
        } catch (CrawlException e) {
            taskMetrics.taskFailed(System.currentTimeMillis() - start);
            log.warn("抓取失败 taskId={}, url={}, type={}, retryable={}, message={}",
                    taskId, SensitiveUrlMasker.mask(task.getCanonicalUrl()),
                    e.getErrorType(), e.isRetryable(), e.getMessage());
            handleFailure(task, e);
        } catch (Exception e) {
            taskMetrics.taskFailed(System.currentTimeMillis() - start);
            log.error("抓取未知异常 taskId={}, url={}", taskId,
                    SensitiveUrlMasker.mask(task.getCanonicalUrl()), e);
            handleFailure(task, new CrawlException(true, "UNEXPECTED", String.valueOf(e.getMessage())));
        }
    }

    /**
     * 条件更新抢占：只有 status 仍为 QUEUED 时才能更新成功，天然防并发重复执行。
     */
    private boolean claim(Long taskId, String currentStatus) {
        if (!TaskStatus.QUEUED.name().equals(currentStatus)) {
            return false;
        }
        int updated = crawlTaskMapper.update(null, new LambdaUpdateWrapper<CrawlTask>()
                .eq(CrawlTask::getId, taskId)
                .eq(CrawlTask::getStatus, TaskStatus.QUEUED.name())
                .set(CrawlTask::getStatus, TaskStatus.RUNNING.name())
                .set(CrawlTask::getWorkerId, workerProperties.consumerName())
                .set(CrawlTask::getNextRunAt, null)
                .set(CrawlTask::getLeaseUntil,
                        LocalDateTime.now().plusSeconds(workerProperties.getLeaseSeconds())));
        return updated == EXPECTED_UPDATE_ROWS;
    }

    /**
     * 限流前置判定：放行返回 true。
     * 命中限流时不发起请求，直接把 RUNNING 改回 RETRY_WAIT 并写入延迟队列，由 DelayTaskPump 到点重投。
     * 等待时长超过阈值则不再免费重排，转为一次可重试失败，避免任务长期滞留。
     */
    private boolean acquireDomainPermit(CrawlTask task) {
        RateLimitDecision decision = domainRateLimiter.tryAcquire(task.getDomain());
        if (decision.isAllowed()) {
            return true;
        }
        taskMetrics.rateLimited();
        if (decision.getRetryAfterMillis() > MAX_FREE_RETRY_AFTER_MILLIS) {
            log.warn("限流等待过长，转普通重试 taskId={}, domain={}, retryAfter={}ms",
                    task.getId(), task.getDomain(), decision.getRetryAfterMillis());
            handleFailure(task, new CrawlException(true, RATE_LIMITED_ERROR_TYPE,
                    "限流等待过长: " + task.getDomain()));
            return false;
        }
        deferForRateLimit(task, decision.getRetryAfterMillis());
        return false;
    }

    /**
     * 限流重排：不计 attemptCount（背压不是失败），加抖动后写 next_run_at 与延迟队列。
     * 条件更新失败说明状态已被并发修改（例如用户取消），此时不能写延迟队列，否则会复活已结束的任务。
     */
    private void deferForRateLimit(CrawlTask task, long retryAfterMillis) {
        LocalDateTime nextRunAt = LocalDateTime.now()
                .plus(Duration.ofMillis(retryAfterMillis + rateLimitJitterMillis()));
        int updated = crawlTaskMapper.update(null, new LambdaUpdateWrapper<CrawlTask>()
                .eq(CrawlTask::getId, task.getId())
                .eq(CrawlTask::getStatus, TaskStatus.RUNNING.name())
                .set(CrawlTask::getStatus, TaskStatus.RETRY_WAIT.name())
                .set(CrawlTask::getNextRunAt, nextRunAt)
                .set(CrawlTask::getWorkerId, null)
                .set(CrawlTask::getLeaseUntil, null)
                .set(CrawlTask::getLastError, RATE_LIMITED_ERROR_TYPE + ": " + task.getDomain()));
        if (updated == EXPECTED_UPDATE_ROWS) {
            delayQueueProducer.schedule(task.getId(), nextRunAt);
            log.info("限流重排 taskId={}, domain={}, retryAfter={}ms, attemptCount={}, nextRunAt={}",
                    task.getId(), task.getDomain(), retryAfterMillis, task.getAttemptCount(), nextRunAt);
        } else {
            log.info("限流重排跳过，状态已变化 taskId={}", task.getId());
        }
    }

    private long rateLimitJitterMillis() {
        return ThreadLocalRandom.current().nextLong(RATE_LIMIT_JITTER_MILLIS + 1);
    }

    /**
     * 失败处理：可重试且未达上限 -> RETRY_WAIT（写 next_run_at，Day2 由延迟扫描器重新入队）；
     * 否则 -> FAILED。两者都清空租约，避免任务卡在 RUNNING。
     */
    private void handleFailure(CrawlTask task, CrawlException e) {
        int attemptCount = task.getAttemptCount() == null ? 0 : task.getAttemptCount();
        int maxAttempts = task.getMaxAttempts() == null ? DEFAULT_MAX_ATTEMPTS : task.getMaxAttempts();
        int nextAttempt = attemptCount + 1;
        boolean retryable = e.isRetryable() && nextAttempt < maxAttempts;
        LocalDateTime nextRunAt = retryable
                ? LocalDateTime.now().plusSeconds(retryPolicy.delaySeconds(nextAttempt))
                : null;

        LambdaUpdateWrapper<CrawlTask> update = new LambdaUpdateWrapper<CrawlTask>()
                .eq(CrawlTask::getId, task.getId())
                .eq(CrawlTask::getStatus, TaskStatus.RUNNING.name())
                .set(CrawlTask::getAttemptCount, nextAttempt)
                .set(CrawlTask::getLastError,
                        truncate(e.getErrorType() + ": " + e.getMessage(), MAX_ERROR_LENGTH))
                .set(CrawlTask::getWorkerId, null)
                .set(CrawlTask::getLeaseUntil, null)
                .set(CrawlTask::getNextRunAt, nextRunAt)
                .set(CrawlTask::getStatus,
                        retryable ? TaskStatus.RETRY_WAIT.name() : TaskStatus.FAILED.name());

        int updated = crawlTaskMapper.update(null, update);
        if (updated == EXPECTED_UPDATE_ROWS && retryable) {
            delayQueueProducer.schedule(task.getId(), nextRunAt);
            taskMetrics.taskRetry();
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}