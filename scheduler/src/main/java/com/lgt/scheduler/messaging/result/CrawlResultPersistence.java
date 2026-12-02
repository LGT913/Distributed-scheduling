package com.lgt.scheduler.messaging.result;

import com.lgt.scheduler.messaging.event.CrawlResultReadyEvent;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlResult;
import com.lgt.scheduler.task.infrastructure.persistence.mapper.CrawlResultMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 结果落库：唯一键 uk_task_id 承担幂等，重复消息不视为失败。
 *
 * @author lgt
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CrawlResultPersistence {

    private final CrawlResultMapper crawlResultMapper;

    @Transactional(rollbackFor = Exception.class)
    public void save(CrawlResultReadyEvent event) {
        CrawlResult result = new CrawlResult();
        result.setTaskId(event.taskId());
        result.setTitle(event.title());
        result.setContentText(event.contentText());
        result.setHttpStatus(event.httpStatus());
        result.setContentType(event.contentType());
        result.setDurationMs(event.durationMs());
        result.setFetchedAt(event.fetchedAt());
        try {
            crawlResultMapper.insert(result);
        } catch (DuplicateKeyException e) {
            log.info("结果已存在，幂等忽略 taskId={}", event.taskId());
        }
    }
}