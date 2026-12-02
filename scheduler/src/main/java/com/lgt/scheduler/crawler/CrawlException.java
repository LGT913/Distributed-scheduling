package com.lgt.scheduler.crawler;

import lombok.Getter;

/**
 * 抓取异常：携带「是否可重试」与「错误类型」，供执行器做状态迁移与失败归因。
 *
 * @author lgt
 */
@Getter
public class CrawlException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** 是否允许进入 RETRY_WAIT，false 直接落 FAILED */
    private final boolean retryable;

    /** 失败归因，写入 crawl_task.last_error */
    private final String errorType;

    public CrawlException(boolean retryable, String errorType, String message) {
        super(message);
        this.retryable = retryable;
        this.errorType = errorType;
    }
}