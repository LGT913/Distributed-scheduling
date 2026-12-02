package com.lgt.scheduler.limiter.domain;

/**
 * 域名级限流入口。
 * 只做「是否放行」判定，绝不阻塞线程；被拒后由调用方通过延迟队列重排。
 *
 * @author lgt
 */
public interface DomainRateLimiter {

    /**
     * 尝试为一次抓取获取许可。
     *
     * @param domain 规范化域名（crawl_task.domain），禁止传原始 URL
     * @return 放行，或拒绝并携带建议等待时长
     */
    RateLimitDecision tryAcquire(String domain);
}