package com.lgt.scheduler.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Outbox Relay 参数，对应 application.yml 的 app.outbox。
 * 事件表是结果链路的唯一出口，参数非法必须在启动期失败。
 *
 * @author lgt
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "app.outbox")
public class OutboxProperties {

    /** Relay 扫描间隔，过小空转，过大拉长结果时效 */
    @Min(200)
    @Max(60000)
    private long relayIntervalMs = 1000L;

    /** 单轮最多拉取的事件数，逐条发布，不并发占用数据库连接 */
    @Min(1)
    @Max(500)
    private int batchSize = 50;

    /** 等待 broker confirm 的超时，必须明显小于 sendingTimeoutSeconds */
    @Min(1000)
    @Max(60000)
    private long confirmTimeoutMs = 5000L;

    /** 发布失败最大重试次数，超过后置 FAILED 等人工重放，禁止无限重试 */
    @Min(1)
    @Max(100)
    private int maxRetry = 10;

    /** 发布失败退避基数（秒） */
    @Min(1)
    private long baseBackoffSeconds = 5L;

    /** 发布失败退避上限（秒） */
    @Min(1)
    private long maxBackoffSeconds = 300L;

    /** SENDING 卡死回收阈值（秒），必须显著大于 confirm 超时，否则会回收正在发布的事件 */
    @Min(30)
    @Max(3600)
    private long sendingTimeoutSeconds = 120L;

    @AssertTrue(message = "app.outbox.max-backoff-seconds 必须大于等于 base-backoff-seconds")
    public boolean isBackoffRangeValid() {
        return maxBackoffSeconds >= baseBackoffSeconds;
    }

    @AssertTrue(message = "app.outbox.sending-timeout-seconds 必须大于 confirm-timeout-ms")
    public boolean isSendingTimeoutValid() {
        return sendingTimeoutSeconds * 1000L > confirmTimeoutMs;
    }
}