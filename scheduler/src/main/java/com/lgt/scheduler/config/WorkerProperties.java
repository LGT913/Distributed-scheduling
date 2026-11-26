package com.lgt.scheduler.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

import java.net.InetAddress;
import java.util.UUID;

/**
 * Worker 身份、租约与 Stream 拉取参数。
 *
 * @author lgt
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "app.worker")
public class WorkerProperties {

    /** 为空表示自动生成 */
    private String id;

    @Min(10)
    private long leaseSeconds = 60;

    @Min(1000)
    private long claimIdleMillis = 120000;

    @Min(1)
    private long recoverScanInterval = 30;

    @Min(100)
    private long pollIntervalMs = 500;

    @Min(1)
    @Max(100)
    private int batchSize = 10;

    /** 进程内只解析一次，保证 Stream 消费组名与数据库 worker_id 一致 */
    private String cachedConsumerName;

    public String consumerName() {
        if (StringUtils.hasText(id)) {
            return id;
        }
        if (cachedConsumerName == null) {
            String host;
            try {
                host = InetAddress.getLocalHost().getHostName();
            } catch (Exception e) {
                host = "worker";
            }
            cachedConsumerName = host + "-" + UUID.randomUUID().toString().substring(0, 8);
        }
        return cachedConsumerName;
    }
}
