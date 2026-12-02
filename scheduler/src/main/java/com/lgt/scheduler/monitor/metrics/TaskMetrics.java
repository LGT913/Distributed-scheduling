package com.lgt.scheduler.monitor.metrics;

import com.lgt.scheduler.config.CrawlThreadPoolExecutor;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 业务指标统一入口：所有 Counter/Timer 只在这里定义，禁止业务类各自注入 MeterRegistry。
 * 指标名使用点分隔，Micrometer 导出到 Prometheus 时自动转下划线并补 _total。
 * 禁止给 domain、URL 等无上限维度打标签，避免 Prometheus 基数爆炸。
 *
 * @author lgt
 */
@Component
public class TaskMetrics {

    private static final String TAG_RESULT = "result";
    private static final String RESULT_SUCCESS = "success";
    private static final String RESULT_FAILED = "failed";

    private final Counter taskSubmitted;
    private final Counter taskSuccess;
    private final Counter taskFailed;
    private final Counter taskRetry;
    private final Counter domainRateLimited;
    private final Counter outboxPublishFailed;
    private final Counter resultConsumeFailed;
    private final Timer successTimer;
    private final Timer failureTimer;

    public TaskMetrics(MeterRegistry registry, CrawlThreadPoolExecutor crawlExecutor) {
        this.taskSubmitted = Counter.builder("task.submitted")
                .description("提交后真正落库的任务数").register(registry);
        this.taskSuccess = Counter.builder("task.success")
                .description("抓取成功次数").register(registry);
        this.taskFailed = Counter.builder("task.failed")
                .description("抓取失败次数，含后续会重试的中间态").register(registry);
        this.taskRetry = Counter.builder("task.retry")
                .description("进入 RETRY_WAIT 的次数，不含限流重排").register(registry);
        this.domainRateLimited = Counter.builder("domain.rate.limited")
                .description("域名限流拒绝次数").register(registry);
        this.outboxPublishFailed = Counter.builder("outbox.publish.failed")
                .description("Outbox 事件发布失败次数").register(registry);
        this.resultConsumeFailed = Counter.builder("result.consume.failed")
                .description("结果事件消费失败次数").register(registry);
        this.successTimer = Timer.builder("task.duration")
                .tag(TAG_RESULT, RESULT_SUCCESS)
                .publishPercentileHistogram()
                .register(registry);
        this.failureTimer = Timer.builder("task.duration")
                .tag(TAG_RESULT, RESULT_FAILED)
                .publishPercentileHistogram()
                .register(registry);
        Gauge.builder("worker.active.threads", crawlExecutor, CrawlThreadPoolExecutor::getActiveCount)
                .description("抓取线程池活跃线程数").register(registry);
        Gauge.builder("worker.queue.depth", crawlExecutor, executor -> executor.getQueue().size())
                .description("抓取线程池排队任务数").register(registry);
    }

    public void taskSubmitted() {
        taskSubmitted.increment();
    }

    public void taskSuccess(long durationMs) {
        taskSuccess.increment();
        successTimer.record(Duration.ofMillis(durationMs));
    }

    public void taskFailed(long durationMs) {
        taskFailed.increment();
        failureTimer.record(Duration.ofMillis(durationMs));
    }

    public void taskRetry() {
        taskRetry.increment();
    }

    public void rateLimited() {
        domainRateLimited.increment();
    }

    public void outboxPublishFailed() {
        outboxPublishFailed.increment();
    }

    public void resultConsumeFailed() {
        resultConsumeFailed.increment();
    }

    public double domainRateLimitedCount() {
        return domainRateLimited.count();
    }
}