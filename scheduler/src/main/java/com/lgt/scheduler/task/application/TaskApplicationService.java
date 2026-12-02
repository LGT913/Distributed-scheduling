package com.lgt.scheduler.task.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lgt.scheduler.common.BizException;
import com.lgt.scheduler.common.ErrorCode;
import com.lgt.scheduler.common.SensitiveUrlMasker;
import com.lgt.scheduler.common.TraceIds;
import com.lgt.scheduler.config.RetryProperties;
import com.lgt.scheduler.monitor.metrics.TaskMetrics;
import com.lgt.scheduler.task.api.dto.TaskSubmitRequest;
import com.lgt.scheduler.task.api.dto.TaskSubmitResponse;
import com.lgt.scheduler.task.domain.TaskStatus;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlTask;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.CrawlTaskMapper;
import com.lgt.scheduler.task.infrastructure.queue.TaskStreamProducer;
import com.lgt.scheduler.dedup.infrastructure.BloomUrlDedupFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.internal.util.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.*;


/**
 * 任务用例：提交、查询、分页、取消。
 *
 * @author lgt
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaskApplicationService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MIN_PAGE = 1;
    private static final int EXPECTED_UPDATE_ROWS = 1;

    private final CrawlTaskMapper crawlTaskMapper;
    private final UrlCanonicalizer urlCanonicalizer;
    private final TaskStreamProducer taskStreamProducer;
    private final BloomUrlDedupFilter bloomUrlDedupFilter;
    private final RetryProperties retryProperties;
    private final TaskMetrics taskMetrics;

    /**
     * 提交任务：规范化 → 查重 → 落库；入队统一放到事务提交之后。
     * <p>事务内投递会被消费者在提交前读到，出现「任务不存在」并误 ACK，属于必现竞态。
     * Day3 引入 Outbox 后，改为「同事务写事件表 + Relay 投递」彻底解决补偿问题。
     */
    @Transactional(rollbackFor = Exception.class)
    public TaskSubmitResponse submit(TaskSubmitRequest request) {
        List<TaskSubmitResponse.Item> items = new ArrayList<>(request.getUrls().size());
        Map<Long, String> pendingPublishes = new LinkedHashMap<>(request.getUrls().size());
        for (String rawUrl : request.getUrls()) {
            items.add(submitOne(rawUrl, pendingPublishes));
        }
        if (!pendingPublishes.isEmpty()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    pendingPublishes.forEach(TaskApplicationService.this::publishQuietly);
                }
            });
        }
        return new TaskSubmitResponse(items);
    }

    public CrawlTask getById(Long id) {
        CrawlTask task = crawlTaskMapper.selectById(id);
        if (task == null) {
            throw new BizException(ErrorCode.TASK_NOT_FOUND);
        }
        return task;
    }

    public Page<CrawlTask> page(int pageNum, int pageSize, String status, String domain) {
        int safePageNum = Math.max(pageNum, MIN_PAGE);
        int safePageSize = Math.min(Math.max(pageSize, MIN_PAGE), MAX_PAGE_SIZE);
        String normalizedStatus = normalizeStatus(status);
        String normalizedDomain = StringUtils.hasText(domain) ? domain.trim().toLowerCase(Locale.ROOT) : null;
        return crawlTaskMapper.selectPage(new Page<>(safePageNum, safePageSize),
                new LambdaQueryWrapper<CrawlTask>()
                        .eq(normalizedStatus != null, CrawlTask::getStatus, normalizedStatus)
                        .eq(normalizedDomain != null, CrawlTask::getDomain, normalizedDomain)
                        .orderByDesc(CrawlTask::getCreatedAt));
    }

    private String normalizeStatus(String status) {
        if (!StringUtils.hasText(status)) {
            return null;
        }
        try {
            return TaskStatus.valueOf(status.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.INVALID_PARAM, "status 不合法: " + status);
        }
    }

    /**
     * 取消任务：仅 QUEUED / RETRY_WAIT 允许取消。
     * RUNNING 不强行中断抓取线程，由状态机与 Day2 租约兜底。
     */
    public CrawlTask cancel(Long id) {
        CrawlTask task = getById(id);
        if (!TaskStatus.QUEUED.name().equals(task.getStatus())
                && !TaskStatus.RETRY_WAIT.name().equals(task.getStatus())) {
            throw new BizException(ErrorCode.TASK_NOT_CANCELLABLE, "当前状态不可取消: " + task.getStatus());
        }
        int updated = crawlTaskMapper.update(null, new LambdaUpdateWrapper<CrawlTask>()
                .eq(CrawlTask::getId, id)
                .in(CrawlTask::getStatus, TaskStatus.QUEUED.name(), TaskStatus.RETRY_WAIT.name())
                .set(CrawlTask::getStatus, TaskStatus.CANCELLED.name())
                .set(CrawlTask::getWorkerId, null)
                .set(CrawlTask::getLeaseUntil, null));
        if (updated < EXPECTED_UPDATE_ROWS) {
            throw new BizException(ErrorCode.TASK_NOT_CANCELLABLE, "任务状态已被其他请求变更，取消失败");
        }
        log.info("任务已取消 taskId={}", id);
        return getById(id);
    }

    private TaskSubmitResponse.Item submitOne(String rawUrl, Map<Long, String> pendingPublishes) {
        String canonicalUrl;
        try {
            canonicalUrl = urlCanonicalizer.canonicalize(rawUrl);
        } catch (BizException e) {
            return TaskSubmitResponse.Item.failed(rawUrl, e.getMessage());
        }

        String urlHash = urlCanonicalizer.sha256(canonicalUrl);

        // Bloom 只会误判「存在」，不会误判「不存在」：命中才需要回库确认
        if (!bloomUrlDedupFilter.isEnabled() || bloomUrlDedupFilter.mightContain(urlHash)) {
            CrawlTask existing = findByHash(urlHash);
            if (existing != null) {
                bloomUrlDedupFilter.add(urlHash);
                log.info("URL 已存在，跳过 traceId={}, taskId={}, url={}",
                        TraceIds.next(), existing.getId(), SensitiveUrlMasker.mask(canonicalUrl));
                return TaskSubmitResponse.Item.skipped(existing.getId(), canonicalUrl);
            }
            log.debug("Bloom 误判，继续走插入流程 url={}", SensitiveUrlMasker.mask(canonicalUrl));
        }

        CrawlTask task = new CrawlTask();
        task.setCanonicalUrl(canonicalUrl);
        task.setUrlHash(urlHash);
        task.setDomain(urlCanonicalizer.domainOf(canonicalUrl));
        task.setStatus(TaskStatus.QUEUED.name());
        task.setAttemptCount(0);
        task.setMaxAttempts(retryProperties.getMaxAttempts());
        task.setVersion(0);

        try {
            crawlTaskMapper.insert(task);
        } catch (DuplicateKeyException e) {
            // 并发提交或 Bloom 误判，唯一索引兜底
            bloomUrlDedupFilter.add(urlHash);
            CrawlTask duplicated = findByHash(urlHash);
            Long taskId = duplicated == null ? null : duplicated.getId();
            return TaskSubmitResponse.Item.skipped(taskId, canonicalUrl);
        }

        bloomUrlDedupFilter.add(urlHash);
        taskMetrics.taskSubmitted();
        String traceId = TraceIds.next();
        pendingPublishes.put(task.getId(), traceId);
        log.info("任务提交 traceId={}, taskId={}, url={}",
                traceId, task.getId(), SensitiveUrlMasker.mask(canonicalUrl));
        return TaskSubmitResponse.Item.accepted(task.getId(), canonicalUrl);
    }

    /**
     * 事务提交后投递。失败只记录，任务保持 QUEUED，由 Day2 的滞留扫描重新投递。
     */
    private void publishQuietly(Long taskId, String traceId) {
        try {
            taskStreamProducer.publishTask(taskId, traceId);
            log.info("任务入队 traceId={}, taskId={}", traceId, taskId);
        } catch (Exception e) {
            log.error("任务入队失败，任务保持 QUEUED 等待补偿 taskId={}, traceId={}", taskId, traceId, e);
        }
    }

    private CrawlTask findByHash(String urlHash) {
        return crawlTaskMapper.selectOne(new LambdaQueryWrapper<CrawlTask>()
                .eq(CrawlTask::getUrlHash, urlHash)
                .last("LIMIT 1"));
    }
}